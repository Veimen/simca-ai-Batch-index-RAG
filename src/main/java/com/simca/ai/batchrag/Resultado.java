package com.simca.ai.batchrag;

/** Lo que pasó con un referido en la corrida (una línea del reporte). */
public enum Resultado {
	/** Se creó (o actualizó) su punto en Qdrant. */
	INDEXADO,
	/** Ya tenía punto en Qdrant (y sin --reindexar, o con --reindexar pero nada cambió). */
	YA_INDEXADO,
	/** --dry-run: no tiene punto en Qdrant y se indexaría. */
	FALTANTE,
	/** --dry-run --reindexar: tiene punto, pero la decisión cambió y se reindexaría. */
	DESACTUALIZADO,
	/** El supervisor no ha completado la llamada (CD_SPVR_STAT no es 1, 2 ni 5): sin precedente que guardar. */
	SIN_DECISION,
	/** No es un Referido de Menores · Familiar (o ya no existe en SIMCA). */
	NO_APLICA,
	/** El worker del servicio la está procesando en este momento. */
	EN_PROCESO_POR_OTRO,
	/** No se pudo indexar (EjecutorPrecedente la dejó en ERROR, o agotó los intentos). */
	ERROR
}
