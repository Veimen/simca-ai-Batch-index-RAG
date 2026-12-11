package com.simca.ai.batchrag;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Valores por defecto del batch (prefijo simca.batch). Cada corrida puede cambiarlos con argumentos:
 * {@code --dry-run --reindexar --desde=2026-01-01 --limite=100 --referido=12345}.
 *
 * @param limite máximo de referidos por corrida (0 = sin límite)
 */
@ConfigurationProperties(prefix = "simca.batch")
public record BatchPropiedades(@DefaultValue("0") int limite) {
}
