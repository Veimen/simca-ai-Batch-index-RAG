package com.simca.ai.batchrag;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Totales de la corrida, como el reporte de control al final de un batch. */
public class ReporteCorrida {

	private final Map<Resultado, Integer> totales = new EnumMap<>(Resultado.class);
	private final List<String> errores = new ArrayList<>();
	private final List<Long> faltantes = new ArrayList<>();
	private final Instant inicio = Instant.now();
	private int revisados;

	public void anotar(long idReferido, ProcesadorReferido.Desenlace d) {
		revisados++;
		totales.merge(d.resultado(), 1, Integer::sum);
		if (d.resultado() == Resultado.ERROR) {
			errores.add("referido " + idReferido + ": " + d.mensaje());
		}
		if (d.resultado() == Resultado.FALTANTE || d.resultado() == Resultado.DESACTUALIZADO) {
			faltantes.add(idReferido);
		}
	}

	public boolean huboErrores() {
		return totales.getOrDefault(Resultado.ERROR, 0) > 0;
	}

	public String texto(ParametrosCorrida p) {
		StringBuilder sb = new StringBuilder();
		sb.append("\n================ simca-ai-Batch-index-RAG ================\n");
		sb.append("Parámetros : ").append(p).append('\n');
		sb.append("Revisados  : ").append(revisados).append('\n');
		for (Resultado r : Resultado.values()) {
			sb.append(String.format("  %-20s %6d%n", r, totales.getOrDefault(r, 0)));
		}
		if (!faltantes.isEmpty()) {
			sb.append("Por indexar (dry-run): ").append(faltantes.size() <= 50 ? faltantes
					: faltantes.subList(0, 50) + " … y " + (faltantes.size() - 50) + " más").append('\n');
		}
		for (String e : errores) {
			sb.append("  ERROR ").append(e).append('\n');
		}
		sb.append("Duración   : ").append(Duration.between(inicio, Instant.now()).toSeconds()).append(" s\n");
		sb.append("==========================================================");
		return sb.toString();
	}
}
