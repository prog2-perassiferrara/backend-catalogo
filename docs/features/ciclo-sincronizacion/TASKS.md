# TASKS: Ciclo de sincronización del catálogo

**Referencias:** [SPEC](SPEC.md), [PLAN](PLAN.md).
**Estado:** Completada y verificada localmente, 2026-12-01. CI y Sonar remotos pendientes de publicación.

## Chequeo previo

Siete RF cubiertos por siete CA, con validación en el PLAN y tareas asociadas. Dependencias sin ciclos, sin alcance adicional ni decisiones bloqueantes.

## Tareas

- [x] **T-01 · Dominio, casos de uso y persistencia**
  - **Objetivo:** un solo recorrido que guarda datos y versión juntos.
  - **Alcance:** estado, puertos, casos de uso, adaptador JPA y V4.
  - **Dependencias:** ninguna.
  - **Referencias:** RF-01 a RF-03, RF-06; CA-01 a CA-03, CA-06.
  - **Validación:** `SynchronizeCatalogUseCaseTests`, `CatalogStateTests` y `CatalogMigrationTests`.
- [x] **T-02 · Redis, Kafka y tarea periódica**
  - **Objetivo:** distinguir discontinuidad de indisponibilidad y recuperar avisos.
  - **Alcance:** adaptador de Redis, listener, manejo de errores y scheduler.
  - **Dependencias:** T-01.
  - **Referencias:** RF-02 a RF-05; CA-02 a CA-05.
  - **Validación:** `CatalogSynchronizationIntegrationTests`.
- [x] **T-03 · Acceso técnico y configuración**
  - **Objetivo:** iniciar sesión bajo demanda, sin estados ni reinicios.
  - **Alcance:** slice `integration`, `CatalogConfiguration` y variables.
  - **Dependencias:** T-01.
  - **Referencias:** RF-07; CA-07.
  - **Validación:** `TechnicalAccessTests` e `IntegrationPropertiesTests`.
- [x] **T-04 · Pruebas de integración y regresión**
  - **Objetivo:** acreditar los criterios con infraestructura real descartable.
  - **Alcance:** MySQL, Redis y Kafka, y los contratos HTTP existentes.
  - **Dependencias:** T-02, T-03.
  - **Referencias:** CA-01 a CA-07.
  - **Validación:** `./mvnw -o clean verify`.
- [x] **T-05 · Ensayo con Turnos y cierre**
  - **Objetivo:** comprobar el recorrido con cátedra.
  - **Alcance:** ensayo real y documentación.
  - **Dependencias:** T-04.
  - **Referencias:** CA-01 a CA-06.
  - **Validación:** recorrido registrado en el cierre.

## Cierre

| CA | Estado | Evidencia |
| --- | --- | --- |
| CA-01 | Verificado | `theStartupLoadsTheSnapshotWithTheTechnicalToken`, `theSnapshotReplacesTheWholeCopyAndAnEmptyOneIsValid` y ensayo real. |
| CA-02 | Verificado | `appliesTheMissingVersionsInOrder`, `appliesTheIncrementsPublishedInRedis` y ensayo real. |
| CA-03 | Verificado | `aVersionOlderThanTheWindowIsRebuilt`, `aMissingChangeIsRebuilt`, `aReferenceToAMissingRowIsRebuiltAndNothingIsHalfApplied` y ensayo real. |
| CA-04 | Verificado | `aNotificationSynchronizesAndItsRepetitionHasNoEffect`, `aLostNotificationIsRecoveredByTheScheduledCheck` y `aNotificationThatCannotBeProcessedIsDeliveredAgain`. Aviso real aplicado. |
| CA-05 | Verificado con fallas simuladas | `redisUnavailableIsInformedAndRecoversAlone` y `aRejectedSnapshotKeepsThePreviousCopy`. |
| CA-06 | Verificado | `CatalogStateTests`, `CatalogQueryHttpTests`, `CatalogSearchHttpTests` y `CatalogSearchPersistenceTests`. |
| CA-07 | Verificado con un servidor ficticio | `TechnicalAccessTests`. |

**Datos existentes:** `CatalogMigrationTests` verifica V3 a V4.

**Ensayo real, 2026-12-01:** V4 se aplicó sobre la base existente. Con la versión local retrocedida se aplicaron los incrementos 652 a 654, fuera de ventana se reconstruyó con snapshot y sin copia se descargó la inicial. El aviso Kafka de la versión 655 se aplicó al recibirlo. Se comprobaron búsqueda, categorías, estado y una reserva completa con Turnos. No se provocó una caída real de Redis ni de cátedra.

**Regresión:** `./mvnw -o clean verify`, 210 pruebas, cero fallos y omitidas, 2026-12-01.

**Desviaciones del PLAN:** `state` ya no informa `SYNCHRONIZING`, `RECOVERING` ni `UNVERIFIABLE`. La vigencia no depende de la sesión técnica ni de haber comprobado en la ejecución actual. Los mensajes incompatibles se registran en el log y no en una tabla. El incremental se aplica versión por versión y no como un lote.
