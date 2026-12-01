# PLAN: Ciclo de sincronización del catálogo

**SPEC de referencia:** [SPEC.md](SPEC.md)
**Versión de la spec revisada:** 2026-12-01.
**Estado:** Aprobado

## Contexto técnico verificado

| Componente existente | Ruta bajo `com.prog2.catalog` | Responsabilidad y uso previsto |
| --- | --- | --- |
| Puertos y modelos de sincronización | `synchronization/domain` | Se conservan los necesarios y se simplifica el estado. |
| Persistencia JPA | `synchronization/infrastructure/persistence` | Copia local, versión y avisos procesados. |
| Cliente de snapshot y lectura de Redis | `synchronization/infrastructure/client` y `redis` | Datos de cátedra. |
| Listener Kafka | `synchronization/infrastructure/messaging` | Avisos de versión nueva. |
| Acceso técnico | `integration` | Login y sesión en memoria. |
| Consultas y API HTTP | `synchronization` | Búsqueda, agenda y estado. Sin cambios de contrato. |

**Convenciones y patrón de referencia:** arquitectura hexagonal por slices, con dominio sin framework y dependencias por constructor. Patrones usados: Repository para la copia y su estado, Adapter para REST, Redis y Kafka, y Specification para los filtros de búsqueda.

## Solución propuesta

```mermaid
sequenceDiagram
    participant T as Tarea periódica o listener
    participant S as SynchronizeCatalogUseCaseImpl
    participant R as CatalogChangesGateway (Redis)
    participant A as CatalogSnapshotGateway (REST)
    participant D as CatalogSynchronizationRepository
    T->>S: synchronize()
    S->>D: findState()
    alt con copia y continuidad
        S->>R: findVersions()
        loop por cada versión que falta
            S->>R: findChanges(versión)
            S->>D: apply(cambios y versión)
        end
    else sin copia o con discontinuidad
        S->>A: fetch(JWT técnico)
        S->>D: replace(snapshot y versión)
    end
    S->>D: markChecked(versión publicada)
```

La tarea periódica y el listener llaman al mismo caso de uso. El método es `synchronized` porque el servicio corre en una sola instancia. HTTP y Redis quedan fuera de las transacciones.

`CatalogDiscontinuityException` distingue «no se puede seguir» de «no responde»: solo la primera lleva a snapshot.

## Módulos y componentes afectados

Un único módulo Maven. La tabla de módulos no aplica.

| Componente o ruta | Acción | Cambio y responsabilidad | Requisito relacionado |
| --- | --- | --- | --- |
| `synchronization/application/usecases/SynchronizeCatalogUseCaseImpl` | Modificar | Decidir entre incrementos y snapshot. | RF-01 a RF-03, RF-05 |
| `synchronization/application/usecases/HandleCatalogUpdatedUseCaseImpl` | Crear | Deduplicar, sincronizar y registrar el aviso. | RF-04 |
| `synchronization/domain/model/CatalogState` | Modificar | Calcular la vigencia. | RF-06 |
| `JpaCatalogSynchronizationAdapter` | Modificar | Guardar datos y versión en una transacción. | RF-01, RF-02 |
| `RedisCatalogChangesAdapter` | Modificar | Leer versiones y cambios, y clasificar sus fallos. | RF-02, RF-03, RF-05 |
| `CatalogUpdatedListener` | Modificar | Recibir avisos y confirmar después de procesar. | RF-04 |
| `CatalogSynchronizationScheduler` | Crear | Comprobar al arrancar y cada 30 s, y reiniciar el listener detenido. | RF-04, RF-05 |
| `integration/application/usecases` | Modificar | Obtener e invalidar la sesión bajo demanda. | RF-07 |
| `V4__simplify_synchronization.sql` | Crear | Último error y avisos procesados. | RF-04, RF-05 |
| Ciclos, estados de ejecución, ejecutores propios y bloqueos persistidos | Retirar | Reemplazados por lo anterior. | RF-01 a RF-05 |

## Datos y contratos

- **Modelos y contratos de entrada y salida:** sin cambios de rutas ni de campos HTTP.
- **Identificadores, relaciones y restricciones:** IDs de cátedra como claves, con claves foráneas entre horarios, profesionales y categorías.
- **Origen de los datos consultados y transformaciones:** snapshot REST y hashes de Redis comparten DTO y mapper, porque publican el mismo formato.
- **Persistencia, consultas y actualizaciones:** el snapshot reemplaza todo. El incremento inserta o actualiza por ID, por lo que repetirlo no cambia el resultado. Las consultas leen estado y datos en la misma transacción.
- **Convivencia entre datos locales y remotos:** Redis entrega el estado vigente de cada ID. Si ya es posterior a la versión aplicada, la versión siguiente lo vuelve a escribir igual.
- **Compatibilidad y migraciones de datos existentes:** V4 agrega `last_error` y `processed_event`, y copia los recibos existentes. No borra columnas ni tablas.

## Estado, operaciones y errores

- **Estado del servicio y de las operaciones:** `NO_COPY`, `FAILED`, `STALE` y `CURRENT`, calculados en `CatalogState`.
- **Conservación y restauración del estado:** si se corta, la próxima sincronización sigue desde la última versión guardada.
- **Ejecución, concurrencia y cancelación de operaciones:** una sincronización a la vez. Con `REPEATABLE READ`, una consulta no mezcla dos versiones.
- **Errores, reintentos y prevención de duplicados:** un aviso que no se puede procesar se reintenta tres veces y después se detiene el listener sin confirmar el offset. La tarea periódica lo inicia otra vez y Kafka repite la entrega.
- **Observabilidad y diagnósticos seguros:** log de cada comprobación y versión aplicada, y código del último error. Sin cuerpos ni JWT.

## Dependencias y configuración

- Sin dependencias nuevas.
- Variables operativas: `CATALOG_HTTP_TIMEOUT` (`10s`) y `CATALOG_SYNC_INTERVAL` (`30s`). Se retiran las demás.
- Las clases propias usan `@Component`. `@Bean` queda para objetos de librerías, propiedades, OpenAPI y la validación temprana de la base.

## Estrategia de validación

| Criterio | Método y test | Entorno y datos necesarios | Evidencia prevista |
| --- | --- | --- | --- |
| CA-01 | `SynchronizeCatalogUseCaseTests`, `CatalogSynchronizationIntegrationTests` | MySQL descartable y cátedra ficticia. | Filas y versión. |
| CA-02 | `SynchronizeCatalogUseCaseTests`, `CatalogSynchronizationIntegrationTests` | Redis descartable con varias versiones. | Orden y resultado. |
| CA-03 | `SynchronizeCatalogUseCaseTests`, `CatalogSynchronizationIntegrationTests` | Historial incompleto o inválido. | Copia reconstruida. |
| CA-04 | `CatalogSynchronizationIntegrationTests` | Kafka descartable. | Avisos registrados y nueva entrega. |
| CA-05 | `SynchronizeCatalogUseCaseTests`, `CatalogSynchronizationIntegrationTests` | Redis detenido y snapshot fallido. | Copia conservada y recuperación. |
| CA-06 | `CatalogStateTests`, `CatalogQueryHttpTests`, `CatalogSearchHttpTests` | Reloj controlado. | Estado y códigos HTTP. |
| CA-07 | `TechnicalAccessTests` | Servidor ficticio de cátedra. | Sesión o rechazo. |

**Comprobaciones de regresión:** migración V3 a V4, búsqueda, seguridad y OpenAPI.

**Comandos verificados para compilar y ejecutar tests:** `./mvnw -o clean verify`.

**Pruebas operativas del backend:** Compose contra cátedra: copia inicial, incrementos, fuera de ventana, aviso real y reserva completa con Turnos.

**Limitaciones del entorno:** no se puede provocar una caída real de Redis ni de cátedra.

## Orden de implementación

1. Dominio, casos de uso y persistencia.
2. Redis, Kafka y tarea periódica.
3. Acceso técnico y configuración.
4. Pruebas, ensayo real y documentación.

## Riesgos y decisiones pendientes

- **Riesgos y medidas acordadas:** `synchronized` vale para una sola instancia, que es como se despliega. Una falla puntual de Redis deja `FAILED` hasta la próxima comprobación, y en ese lapso Turnos recibe 503. Un aviso anterior a la publicación de su versión en Redis se registra igual, y la comprobación periódica toma la versión.
- **Decisiones pendientes:** ninguna.
