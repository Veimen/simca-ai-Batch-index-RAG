package com.simca.ai.batchrag;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.simca.ai.callcenter.datos.SolicitudRepository;
import com.simca.ai.callcenter.modelo.TipoSolicitud;

/**
 * SQL propio del batch sobre la BD SIMCA-AI (dbo.IA_SOLICITUD). Lo demás (leer el análisis, la decisión, indexar) lo
 * hacen las clases del servicio.
 */
@Repository
public class CandidatoRepository {

	private final JdbcTemplate jdbcTemplate;

	/** El JdbcTemplate principal de BasesDeDatosConfig: la BD SIMCA-AI. */
	public CandidatoRepository(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	/**
	 * Referidos cuya ronda vigente del análisis de la llamada (la última por NU_ENVIO, ID_SOLICITUD, igual que
	 * SolicitudRepository.rondas) está COMPLETADA, del más antiguo al más reciente.
	 */
	public List<Long> conAnalisisCompletado(ParametrosCorrida p) {
		List<Object> parametros = new ArrayList<>(List.of(SolicitudRepository.MICROSERVICIO,
				SolicitudRepository.TIPO_REFERIDO, TipoSolicitud.ANALISIS_LLAMADA.name()));
		StringBuilder sql = new StringBuilder("SELECT ");
		if (p.limite() > 0) {
			sql.append("TOP (").append(p.limite()).append(") ");
		}
		sql.append("""
				ID_ENTIDAD
				FROM (SELECT ID_ENTIDAD, CD_ESTADO, DT_FIN,
				             ROW_NUMBER() OVER (PARTITION BY ID_ENTIDAD ORDER BY NU_ENVIO DESC, ID_SOLICITUD DESC) AS RN
				      FROM dbo.IA_SOLICITUD
				      WHERE CD_MICROSERVICIO = ? AND CD_TIPO_ENTIDAD = ? AND CD_TIPO_SOLICITUD = ?) R
				WHERE R.RN = 1 AND R.CD_ESTADO = 'COMPLETADA'""");
		if (p.desde() != null) {
			sql.append(" AND R.DT_FIN >= ?");
			parametros.add(Timestamp.valueOf(p.desde().atStartOfDay()));
		}
		if (p.idReferido() != null) {
			sql.append(" AND R.ID_ENTIDAD = ?");
			parametros.add(p.idReferido());
		}
		sql.append(" ORDER BY ID_ENTIDAD");
		return jdbcTemplate.queryForList(sql.toString(), Long.class, parametros.toArray());
	}

	/**
	 * Registra la tarea INDEXAR_PRECEDENTE ya EN_PROCESO (intento 1), firmada por la identidad de servicio y con origen
	 * AUTOMATICO. Se crea EN_PROCESO, no PENDIENTE, para que el worker del servicio (si está corriendo) no la tome a la
	 * vez. Lanza DuplicateKeyException si ya hay una activa para el referido (UX_IA_SOLICITUD_ACTIVA).
	 *
	 * @return el ID_SOLICITUD
	 */
	public long crearIndexacionEnProceso(long idReferido, long idPersona, String login, String email) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO dbo.IA_SOLICITUD (CD_MICROSERVICIO, CD_TIPO_ENTIDAD, ID_ENTIDAD, CD_TIPO_SOLICITUD, CD_ORIGEN,
				                              ID_PRSN_SOLICITANTE, ID_LOGIN_SOLICITANTE, TX_EMAIL_SOLICITANTE,
				                              CD_ESTADO, NU_INTENTOS, DT_INICIO)
				OUTPUT inserted.ID_SOLICITUD
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'EN_PROCESO', 1, GETDATE())""",
				Long.class, SolicitudRepository.MICROSERVICIO, SolicitudRepository.TIPO_REFERIDO, idReferido,
				TipoSolicitud.INDEXAR_PRECEDENTE.name(), SolicitudRepository.ORIGEN_AUTOMATICO, idPersona, login, email);
	}

	/**
	 * Pasa una tarea PENDIENTE a EN_PROCESO (otro intento), solo si sigue PENDIENTE: si el worker del servicio la tomó
	 * primero, devuelve false y el batch no la toca.
	 */
	public boolean tomar(long idSolicitud) {
		return jdbcTemplate.update("""
				UPDATE dbo.IA_SOLICITUD
				SET CD_ESTADO = 'EN_PROCESO', DT_INICIO = GETDATE(), NU_INTENTOS = NU_INTENTOS + 1
				WHERE ID_SOLICITUD = ? AND CD_MICROSERVICIO = ? AND CD_ESTADO = 'PENDIENTE'""",
				idSolicitud, SolicitudRepository.MICROSERVICIO) == 1;
	}
}
