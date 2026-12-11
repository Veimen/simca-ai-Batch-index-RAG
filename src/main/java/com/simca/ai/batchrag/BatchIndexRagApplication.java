package com.simca.ai.batchrag;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;

import com.simca.ai.callcenter.config.BasesDeDatosConfig;
import com.simca.ai.callcenter.config.CallcenterPropiedades;
import com.simca.ai.callcenter.datos.DecisionSupervisorRepository;
import com.simca.ai.callcenter.datos.ReferidoRepository;
import com.simca.ai.callcenter.datos.SolicitudAgenteRepository;
import com.simca.ai.callcenter.datos.SolicitudRepository;
import com.simca.ai.callcenter.precedente.ConstructorTextoCaso;
import com.simca.ai.callcenter.precedente.EjecutorPrecedente;
import com.simca.ai.callcenter.precedente.PrecedentesPropiedades;
import com.simca.ai.callcenter.precedente.QdrantPrecedenteIndice;
import com.simca.ai.callcenter.precedente.VectorizadorOnnx;
import com.simca.ai.callcenter.privacidad.Seudonimizador;

/**
 * Batch que indexa en Qdrant los análisis del call center que todavía no tienen precedente (vector).
 * <p>
 * Es un programa main (como un JCL de un solo job): arranca, recorre los referidos, indexa los que faltan, imprime el
 * reporte y termina con código de salida (0 bien, 1 si hubo errores). No levanta servidor web ni puerto.
 * <p>
 * Reutiliza por inyección las clases de simca-ai-callcenter-assistant: Spring arma su propio contexto dentro de esta
 * JVM con SOLO las clases listadas en {@code @Import} (como link-editar subprogramas de una librería). El servicio del
 * call center no tiene que estar en ejecución; sí la BD de SIMCA, la BD SIMCA-AI y el servidor Qdrant.
 * <p>
 * No se escanea el paquete del servicio a propósito: así no se cargan el worker de la cola, los controllers ni el
 * cliente de Claude.
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan("com.simca.ai.batchrag")
@Import({
		BasesDeDatosConfig.class,
		SolicitudRepository.class, SolicitudAgenteRepository.class, ReferidoRepository.class,
		DecisionSupervisorRepository.class,
		Seudonimizador.class, ConstructorTextoCaso.class,
		VectorizadorOnnx.class, QdrantPrecedenteIndice.class,
		EjecutorPrecedente.class })
@EnableConfigurationProperties({ PrecedentesPropiedades.class, CallcenterPropiedades.class, BatchPropiedades.class })
public class BatchIndexRagApplication {

	public static void main(String[] args) {
		ConfigurableApplicationContext contexto = new SpringApplicationBuilder(BatchIndexRagApplication.class)
				.web(WebApplicationType.NONE)
				// Archivo propio (batch-index-rag.yml): el jar del servicio también trae un application.yml en el classpath.
				.properties("spring.config.name=batch-index-rag")
				.run(args);
		System.exit(org.springframework.boot.SpringApplication.exit(contexto));
	}
}
