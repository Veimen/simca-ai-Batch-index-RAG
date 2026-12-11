package com.simca.ai.batchrag;

import java.time.LocalDate;
import java.util.List;

import org.springframework.boot.ApplicationArguments;

/**
 * Los parámetros de una corrida (como el PARM= de un EXEC en JCL).
 *
 * @param dryRun     true: solo reporta qué falta; no escribe en SQL ni en Qdrant
 * @param reindexar  true: también vuelve a indexar los que ya están en Qdrant si la decisión, el texto o el modelo
 *                   cambiaron (si no cambió nada, EjecutorPrecedente deja el mismo vector)
 * @param desde      solo análisis terminados desde esta fecha (null = todos)
 * @param limite     máximo de referidos a revisar (0 = sin límite)
 * @param idReferido un solo referido (para probar); null = todos los candidatos
 */
public record ParametrosCorrida(boolean dryRun, boolean reindexar, LocalDate desde, int limite, Long idReferido) {

	static ParametrosCorrida de(ApplicationArguments args, BatchPropiedades propiedades) {
		return new ParametrosCorrida(
				args.containsOption("dry-run"),
				args.containsOption("reindexar"),
				valor(args, "desde") == null ? null : LocalDate.parse(valor(args, "desde")),
				valor(args, "limite") == null ? propiedades.limite() : Integer.parseInt(valor(args, "limite")),
				valor(args, "referido") == null ? null : Long.valueOf(valor(args, "referido")));
	}

	private static String valor(ApplicationArguments args, String nombre) {
		List<String> valores = args.getOptionValues(nombre);
		return valores == null || valores.isEmpty() || valores.get(0).isBlank() ? null : valores.get(0).trim();
	}

	@Override
	public String toString() {
		return "dry-run=" + dryRun + ", reindexar=" + reindexar + ", desde=" + (desde == null ? "todos" : desde)
				+ ", limite=" + (limite <= 0 ? "sin límite" : limite)
				+ (idReferido == null ? "" : ", referido=" + idReferido);
	}
}
