# simca-ai-Batch-index-RAG

Batch (programa main, sin servidor web) que busca los referidos con **análisis del call center completado** que
**no tienen registro en Qdrant**. Para cada uno genera el embedding y crea el registro (precedente). Así quedan
factores de comparación para las pruebas y los demos: casos parecidos y lo que decidió el supervisor.

No usa Claude ni ningún LLM: el vector lo calcula el modelo ONNX local (`multilingual-e5-base`) dentro de la JVM.

## Cómo reutiliza el servicio del call center

Por **inyección**, no por llamadas REST. Spring arma el contexto del batch dentro de su propia JVM con las clases de
`simca-ai-callcenter-assistant` (dependencia Maven): `EjecutorPrecedente`, `ConstructorTextoCaso`, `Seudonimizador`,
`VectorizadorOnnx`, `QdrantPrecedenteIndice` y los repositorios. Es como hacer un `CALL` estático a un subprograma
link-editado desde una librería. Por eso el batch indexa con el mismo texto, la misma seudonimización, el mismo
modelo y el mismo id de punto que el servicio en vivo.

**El servicio no tiene que estar en ejecución.** Tienen que estar arriba:
- SQL Server: BD de SIMCA (solo lectura) y BD SIMCA-AI
- El servidor Qdrant (`simca-qdrant`)
- El modelo ONNX: se descarga la primera vez a `~/.simca-ai/modelos`, la misma caché del servicio

Solo se importan las clases necesarias, sin escanear el paquete del servicio. Así no arrancan el worker de la cola,
los controllers ni el cliente de Claude.

## El job

```
STEP010  CANDIDATOS  IA_SOLICITUD: ronda vigente de ANALISIS_LLAMADA en estado COMPLETADA
STEP020  POR CADA    ¿Menores · Familiar?  ¿decisión firme en ACCESS_REPORT (CD_SPVR_STAT 1, 2, 5)?
                     ¿ya tiene punto en Qdrant (UUID de "precedente:referido:<id>")?
STEP030  INDEXAR     si falta: IA_SOLICITUD INDEXAR_PRECEDENTE (origen AUTOMATICO) + EjecutorPrecedente
                     → texto del caso → seudonimizar → barrido de privacidad → embedding → upsert
STEP040  REPORTE     totales por resultado; exit code 0 (bien) o 1 (hubo errores)
```

Cada indexación queda registrada en `IA_SOLICITUD` (con el payload en `TX_ENTRADA`), igual que las del servicio. Los
puntos creados por el batch quedan con `origen = HISTORICO` y los del servicio con `VIVO`.

Si el servicio también está corriendo, no se pisan:
- el upsert es por referido;
- el índice único `UX_IA_SOLICITUD_ACTIVA` impide dos tareas activas del mismo referido;
- el batch crea sus tareas ya `EN_PROCESO`, así el worker del servicio no las toma.

### Resultados del reporte

| Resultado | Significado |
|---|---|
| `INDEXADO` | Se creó o actualizó su punto en Qdrant |
| `YA_INDEXADO` | Ya tenía punto (sin `--reindexar`, o con `--reindexar` pero nada cambió) |
| `FALTANTE` | `--dry-run`: no tiene punto y se indexaría |
| `DESACTUALIZADO` | `--dry-run --reindexar`: tiene punto, pero la decisión o el modelo cambiaron |
| `SIN_DECISION` | El supervisor no ha completado la llamada: no hay precedente que guardar todavía |
| `NO_APLICA` | No es un Referido de Menores · Familiar |
| `EN_PROCESO_POR_OTRO` | El worker del servicio lo está procesando en este momento |
| `ERROR` | No se pudo indexar (el mensaje va en el reporte y en `IA_SOLICITUD.TX_MENSAJE_ERROR`) |

## Preparar (una vez y cada vez que cambie el servicio)

En `simca-ai-callcenter-assistant` (su `pom.xml` usa `classifier exec`, así el jar normal queda como librería):

```
mvnw.cmd install -DskipTests
```

## Ejecutar

Mismas variables de entorno que el servicio: `SIMCA_DB_*`, `SIMCA_AI_DB_*`, `QDRANT_HOST`, `QDRANT_PORT`,
`SIMCA_PRECEDENTES_MODELO_URI`, etc. (ver `src/main/resources/batch-index-rag.yml`). Requiere JDK 17.

```
mvnw.cmd package
java -jar target\simca-ai-Batch-index-RAG-0.0.1-SNAPSHOT.jar --dry-run              (solo reporta qué falta)
java -jar target\simca-ai-Batch-index-RAG-0.0.1-SNAPSHOT.jar --referido=123456      (probar con uno)
java -jar target\simca-ai-Batch-index-RAG-0.0.1-SNAPSHOT.jar                        (indexa todo lo que falta)
java -jar target\simca-ai-Batch-index-RAG-0.0.1-SNAPSHOT.jar --desde=2026-11-01 --limite=200
java -jar target\simca-ai-Batch-index-RAG-0.0.1-SNAPSHOT.jar --reindexar            (también los desactualizados)
```

En STS: **File → Import → Maven → Existing Maven Projects**, y Run As → Spring Boot App con los argumentos en
*Program arguments*.
