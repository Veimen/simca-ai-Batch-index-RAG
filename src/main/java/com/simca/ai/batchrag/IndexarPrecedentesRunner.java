package com.simca.ai.batchrag;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.stereotype.Component;

import com.simca.ai.callcenter.precedente.PrecedentesPropiedades;

/**
 * El job (los pasos del JCL):
 * <pre>
 * STEP010  CANDIDATOS  referidos con análisis de la llamada COMPLETADO (IA_SOLICITUD, ronda vigente)
 * STEP020  POR CADA    ¿Menores · Familiar? ¿decisión firme del supervisor (ACCESS_REPORT)? ¿ya está en Qdrant?
 * STEP030  INDEXAR     si falta: EjecutorPrecedente (texto del caso, seudonimizar, embedding ONNX, upsert)
 * STEP040  REPORTE     totales por resultado; código de salida 0 (bien) o 1 (hubo errores)
 * </pre>
 * Un error en un referido no detiene la corrida: se anota y se sigue con el siguiente.
 */
@Component
public class IndexarPrecedentesRunner implements ApplicationRunner, ExitCodeGenerator {

	private static final Logger log = LoggerFactory.getLogger(IndexarPrecedentesRunner.class);

	private final CandidatoRepository candidatos;
	private final ProcesadorReferido procesador;
	private final PrecedentesPropiedades precedentes;
	private final BatchPropiedades propiedades;
	private int codigoSalida;

	public IndexarPrecedentesRunner(CandidatoRepository candidatos, ProcesadorReferido procesador,
			PrecedentesPropiedades precedentes, BatchPropiedades propiedades) {
		this.candidatos = candidatos;
		this.procesador = procesador;
		this.precedentes = precedentes;
		this.propiedades = propiedades;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (!precedentes.habilitado()) {
			// Sin esto no se cargan el modelo ni el índice de Qdrant (las clases del servicio son condicionales).
			throw new IllegalStateException("simca.callcenter.precedentes.habilitado debe ser true para el batch");
		}
		ParametrosCorrida p = ParametrosCorrida.de(args, propiedades);
		log.info("Inicio: {}", p);
		ReporteCorrida reporte = new ReporteCorrida();

		List<Long> ids = candidatos.conAnalisisCompletado(p);
		log.info("STEP010: {} referidos con análisis de la llamada completado", ids.size());

		for (long id : ids) {
			try {
				reporte.anotar(id, procesador.procesar(id, p));
			}
			catch (RuntimeException e) {
				// Por ejemplo, Qdrant no responde: se anota y se sigue.
				log.error("Referido {}: {}", id, e.toString());
				reporte.anotar(id, new ProcesadorReferido.Desenlace(Resultado.ERROR, e.getMessage()));
			}
		}
		log.info(reporte.texto(p));
		codigoSalida = reporte.huboErrores() ? 1 : 0;
	}

	@Override
	public int getExitCode() {
		return codigoSalida;
	}
}
