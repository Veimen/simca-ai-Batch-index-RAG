package com.simca.ai.batchrag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class ParametrosCorridaTest {

	@Test
	void sinArgumentosTomaLosValoresPorDefecto() {
		ParametrosCorrida p = ParametrosCorrida.de(new DefaultApplicationArguments(), new BatchPropiedades(25));
		assertFalse(p.dryRun());
		assertFalse(p.reindexar());
		assertNull(p.desde());
		assertEquals(25, p.limite());
		assertNull(p.idReferido());
	}

	@Test
	void leeTodosLosArgumentos() {
		ParametrosCorrida p = ParametrosCorrida.de(new DefaultApplicationArguments("--dry-run", "--reindexar",
				"--desde=2026-01-15", "--limite=100", "--referido=123456"), new BatchPropiedades(0));
		assertTrue(p.dryRun());
		assertTrue(p.reindexar());
		assertEquals(LocalDate.of(2026, 1, 15), p.desde());
		assertEquals(100, p.limite());
		assertEquals(123456L, p.idReferido());
	}

	@Test
	void reporteCuentaPorResultadoYMarcaErrores() {
		ReporteCorrida r = new ReporteCorrida();
		r.anotar(1, new ProcesadorReferido.Desenlace(Resultado.INDEXADO, null));
		r.anotar(2, new ProcesadorReferido.Desenlace(Resultado.FALTANTE, null));
		assertFalse(r.huboErrores());
		r.anotar(3, new ProcesadorReferido.Desenlace(Resultado.ERROR, "Qdrant no responde"));
		assertTrue(r.huboErrores());
		String texto = r.texto(new ParametrosCorrida(true, false, null, 0, null));
		assertTrue(texto.contains("referido 3: Qdrant no responde"));
		assertTrue(texto.contains("Por indexar (dry-run): [2]"));
	}
}
