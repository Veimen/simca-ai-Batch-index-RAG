package com.simca.ai.batchrag;

import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import com.simca.ai.callcenter.config.CallcenterPropiedades;
import com.simca.ai.callcenter.datos.DecisionSupervisorRepository;
import com.simca.ai.callcenter.datos.DecisionSupervisorRepository.DecisionGuardada;
import com.simca.ai.callcenter.datos.ReferidoRegistro;
import com.simca.ai.callcenter.datos.ReferidoRepository;
import com.simca.ai.callcenter.datos.SolicitudRegistro;
import com.simca.ai.callcenter.datos.SolicitudRepository;
import com.simca.ai.callcenter.modelo.EstadoSolicitud;
import com.simca.ai.callcenter.modelo.TipoSolicitud;
import com.simca.ai.callcenter.precedente.EjecutorPrecedente;
import com.simca.ai.callcenter.precedente.HashDecision;
import com.simca.ai.callcenter.precedente.PrecedenteIndice;
import com.simca.ai.callcenter.precedente.PrecedenteIndice.PrecedenteEncontrado;
import com.simca.ai.callcenter.precedente.PrecedentesPropiedades;

/**
 * Un referido de principio a fin: ¿aplica?, ¿tiene decisión firme?, ¿ya está en Qdrant? y, si falta, lo indexa con el
 * mismo EjecutorPrecedente que usa el servicio (mismo texto, misma seudonimización, mismo modelo, mismo id de punto).
 * <p>
 * Cada indexación queda registrada en IA_SOLICITUD (INDEXAR_PRECEDENTE, origen AUTOMATICO), igual que las del servicio
 * en vivo: es la trazabilidad de qué se indexó, cuándo y con qué payload (TX_ENTRADA).
 */
@Component
public class ProcesadorReferido {

	private static final Logger log = LoggerFactory.getLogger(ProcesadorReferido.class);

	private final ReferidoRepository referidos;
	private final DecisionSupervisorRepository decisiones;
	private final PrecedenteIndice indice;
	private final SolicitudRepository solicitudes;
	private final CandidatoRepository candidatos;
	private final EjecutorPrecedente ejecutor;
	private final PrecedentesPropiedades precedentes;
	private final CallcenterPropiedades callcenter;

	public ProcesadorReferido(ReferidoRepository referidos, DecisionSupervisorRepository decisiones,
			PrecedenteIndice indice, SolicitudRepository solicitudes, CandidatoRepository candidatos,
			EjecutorPrecedente ejecutor, PrecedentesPropiedades precedentes, CallcenterPropiedades callcenter) {
		this.referidos = referidos;
		this.decisiones = decisiones;
		this.indice = indice;
		this.solicitudes = solicitudes;
		this.candidatos = candidatos;
		this.ejecutor = ejecutor;
		this.precedentes = precedentes;
		this.callcenter = callcenter;
	}

	/** @return el resultado y, si hubo error, el mensaje */
	public Desenlace procesar(long idReferido, ParametrosCorrida p) {
		Optional<ReferidoRegistro> referido = referidos.buscar(idReferido);
		if (referido.isEmpty() || !referido.get().esMenoresFamiliar()) {
			return new Desenlace(Resultado.NO_APLICA, null);
		}
		Optional<DecisionGuardada> decision = decisiones.buscar(idReferido);
		if (decision.isEmpty()) {
			return new Desenlace(Resultado.SIN_DECISION, null);
		}
		Optional<PrecedenteEncontrado> punto = indice.obtener(idReferido);
		if (punto.isPresent() && !hayQueReindexar(punto.get().payload(), decision.get(), p)) {
			return new Desenlace(Resultado.YA_INDEXADO, null);
		}
		if (p.dryRun()) {
			return new Desenlace(punto.isPresent() ? Resultado.DESACTUALIZADO : Resultado.FALTANTE, null);
		}
		return indexar(idReferido);
	}

	/**
	 * Con --reindexar: el punto existe pero su decisión, su vigencia o su modelo ya no coinciden con lo actual. El texto
	 * del caso lo compara EjecutorPrecedente (hash_texto): si no cambió, reutiliza el mismo vector.
	 */
	boolean hayQueReindexar(Map<String, Object> payload, DecisionGuardada decision, ParametrosCorrida p) {
		if (!p.reindexar()) {
			return false;
		}
		return !HashDecision.deDecision(decision).equals(payload.get("hash_decision"))
				|| !Boolean.TRUE.equals(payload.get("vigente"))
				|| !indice.modeloEmbedding().equals(payload.get("modelo_embedding"));
	}

	private Desenlace indexar(long idReferido) {
		PrecedentesPropiedades.UsuarioServicio usuario = precedentes.usuarioServicio();
		long idSolicitud;
		try {
			idSolicitud = candidatos.crearIndexacionEnProceso(idReferido, usuario.idPersona(), usuario.login(),
					usuario.email());
		}
		catch (DuplicateKeyException e) {
			// Ya hay una activa: si quedó PENDIENTE (por ejemplo, de una corrida anterior) el batch la toma.
			Optional<SolicitudRegistro> activa = solicitudes.activa(idReferido, TipoSolicitud.INDEXAR_PRECEDENTE);
			if (activa.isEmpty() || !candidatos.tomar(activa.get().idSolicitud())) {
				return new Desenlace(Resultado.EN_PROCESO_POR_OTRO, null);
			}
			idSolicitud = activa.get().idSolicitud();
		}
		return ejecutarConReintentos(idSolicitud, idReferido);
	}

	/**
	 * EjecutorPrecedente devuelve la tarea a PENDIENTE cuando falla y le quedan intentos (lo normal para el worker).
	 * Como el batch no espera al worker, reintenta aquí mismo hasta simca.callcenter.max-intentos.
	 */
	private Desenlace ejecutarConReintentos(long idSolicitud, long idReferido) {
		while (true) {
			SolicitudRegistro solicitud = solicitudes.buscar(idSolicitud).orElseThrow();
			ejecutor.ejecutar(solicitud);
			SolicitudRegistro despues = solicitudes.buscar(idSolicitud).orElseThrow();
			if (despues.estado() == EstadoSolicitud.COMPLETADA) {
				log.info("Referido {}: indexado (solicitud {}, {})", idReferido, idSolicitud, despues.comentarioFinal());
				return new Desenlace(Resultado.INDEXADO, null);
			}
			if (despues.estado() == EstadoSolicitud.PENDIENTE && despues.intentos() < callcenter.maxIntentos()) {
				if (!candidatos.tomar(idSolicitud)) {
					return new Desenlace(Resultado.EN_PROCESO_POR_OTRO, null); // la tomó el worker del servicio
				}
				log.warn("Referido {}: reintento {} ({})", idReferido, despues.intentos() + 1, despues.mensajeError());
				continue;
			}
			return new Desenlace(Resultado.ERROR, despues.mensajeError());
		}
	}

	/** @param mensaje solo con ERROR */
	public record Desenlace(Resultado resultado, String mensaje) {
	}
}
