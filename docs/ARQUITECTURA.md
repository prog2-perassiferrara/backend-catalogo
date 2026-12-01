# Arquitectura y modelo de datos vigentes

Vista de la implementación actual. Responde al apartado 12 del enunciado y al anexo de integración de la cátedra.

## Sistema y propiedad de datos

```mermaid
flowchart LR
    A[Aplicación KMP Android] -->|JWT de usuario| T[Backend Turnos]
    A -->|JWT de usuario| C[Backend Catálogo]
    T -->|SQL exclusivo| DT[(MySQL Turnos)]
    C -->|SQL exclusivo| DC[(MySQL Catálogo)]
    T -->|JWT de servicio: token técnico, agenda y estado| C
    C -->|Login técnico, integración y snapshot| R[REST de cátedra]
    C -->|Lectura de metadata, cambios y entidades| RD[(Redis de cátedra)]
    K[Kafka de cátedra] -->|CatalogUpdated| C
    T -->|Ocupaciones, holds, confirmación y cancelación REST| R
    K -->|Solicitud telefónica y resultados| T
    T -->|AdditionalInformationSubmitted| K
```

| Propietario | Datos y responsabilidades |
| --- | --- |
| Catálogo | Única réplica local de categorías, profesionales y agendas; versión, control de sincronización y recibos Kafka. Resuelve búsquedas locales y entrega agendas vigentes. |
| Turnos | Usuarios finales, autenticación, disponibilidad y progreso de reservas asociado al propietario. Consulta Catálogo; no mantiene otra réplica para nuevas reservas. Puede conservar descripciones históricas. |
| Cátedra | Catálogo original, historial incremental y autoridad de holds/reservas. Provee REST, Redis y Kafka externos. |
| KMP Android | Consumidor de ambos backends con JWT de usuario. Su implementación y despliegue se mantienen en un repositorio independiente. |

No hay acceso cruzado a tablas, usuarios SQL ni volúmenes. Cada Compose despliega
su backend y MySQL en una red privada propia. Solo los backends comparten la red
externa `prog2-services`; Turnos utiliza `http://catalog:8080`. Los puertos locales
predeterminados son 8080 para Catálogo y 8081 para Turnos. Cátedra no se despliega
en estos Compose. Preparación y secretos: [README](../README.md#configuración-local).

## Hexagonal de Catálogo

```mermaid
flowchart TD
    IN[Controllers HTTP, listener Kafka y tarea periódica] --> UC[application: casos de uso]
    UC --> MODEL[domain: modelos y contratos]
    UC --> PORT[domain: puertos de salida]
    AD[infrastructure: adaptadores] -. implementan .-> PORT
    AD --> HTTP[REST de cátedra]
    AD --> REMOTE[Redis y Kafka]
    AD --> JPA[Entidades y repositorios JPA]
    JPA --> DB[(MySQL Catálogo)]
```

| Componentes bajo `com.prog2.catalog` | Responsabilidad |
| --- | --- |
| `integration` | Login técnico y sesión en memoria. Expone puertos para obtener e invalidar el JWT. No crea tablas. |
| `synchronization/application/usecases` | Sincronización, avisos y consultas por puertos. |
| `synchronization/infrastructure` | Clientes REST y Redis, listener Kafka, tarea periódica, persistencia y API HTTP con DTO y mappers separados. |
| `infrastructure/config` y `infrastructure/security` | Configuración compartida y validación JWT. `@Bean` se usa para objetos de librerías y propiedades. Las clases propias llevan `@Component`. |

Dominio no depende de JPA, HTTP, Kafka o Spring. Aplicación consume puertos. Las escrituras
y las lecturas usan `@Transactional` en los adaptadores JPA. HTTP y Redis ocurren fuera de
la transacción. MySQL usa `REPEATABLE READ`: una consulta no mezcla datos de dos versiones.

## Modelo de datos

Fuente: [V2](../src/main/resources/db/migration/V2__catalog_snapshot.sql),
[V3](../src/main/resources/db/migration/V3__catalog_updates.sql) y
[V4](../src/main/resources/db/migration/V4__simplify_synchronization.sql). Las tablas usan InnoDB. Los IDs de catálogo proceden de cátedra,
no se autogeneran. `DATETIME` tiene precisión 6; los instantes se manejan en UTC.
`TIME` representa la hora local de atención, sin convertirla en instante UTC.
En el diagrama solo las columnas marcadas `NULL` son anulables.

```mermaid
erDiagram
    professional_category ||--o{ professional : clasifica
    professional ||--o{ weekly_schedule : tiene
    professional_category {
        BIGINT id PK
        LONGTEXT name
        LONGTEXT description "NULL"
        BOOLEAN enabled
        DATETIME created_at
        DATETIME updated_at
    }
    professional {
        BIGINT id PK
        BIGINT category_id FK
        LONGTEXT first_name
        LONGTEXT last_name
        BOOLEAN enabled
        DATETIME created_at
        DATETIME updated_at
    }
    weekly_schedule {
        BIGINT id PK
        BIGINT professional_id FK
        VARCHAR day_of_week "9 caracteres"
        TIME start_time
        TIME end_time
        INT slot_duration_minutes
        BOOLEAN enabled
        DATETIME created_at
        DATETIME updated_at
    }
    catalog_sync_state {
        BIGINT id PK
        BIGINT applied_version "NULL"
        BIGINT observed_version "NULL"
        DATETIME last_checked_at "NULL"
        VARCHAR last_error "100 caracteres, NULL"
    }
    processed_event {
        VARCHAR event_id PK "255 caracteres"
        BIGINT new_version
        DATETIME processed_at
    }
```

Las dos relaciones dibujadas son las únicas FK. `catalog_sync_state` tiene una sola fila.
`applied_version=NULL` significa que no hay copia, distinto de un catálogo vacío aplicado.
`observed_version` y `last_checked_at` registran la última comprobación correcta y
`last_error` el último fallo. `event_id` distingue mayúsculas.

V4 conserva las columnas y tablas anteriores, que dejaron de usarse: `catalog_processed_event`,
`catalog_rejected_record` y las de ejecución de `catalog_sync_state`.

Flyway administra además su tabla técnica de historial, no incluida en este
modelo de negocio/control. `V1__setup_probe.sql` pertenece solo a tests. La sesión
técnica y sus secretos permanecen en memoria/configuración externa, no en estas tablas.

## Sincronización, idempotencia y recuperación

```mermaid
flowchart TD
    T[Al arrancar y cada 30 s] --> S
    K[Kafka CatalogUpdated] --> D{¿eventId procesado?}
    D -->|sí| F[No hacer nada]
    D -->|no| S[SynchronizeCatalogUseCase]
    S --> C{¿Hay copia?}
    C -->|no| SN[Snapshot REST]
    C -->|sí| W{¿La versión local está en la ventana de Redis?}
    W -->|no| SN
    W -->|sí| V[Aplicar cada versión que falta, en orden]
    V -->|falta una versión o un dato no es válido| SN
    V --> OK[Registrar la comprobación]
    SN --> OK
```

- **Datos y versión juntos.** Cada snapshot o versión se guarda en una transacción. Si se
  corta, queda el estado anterior y la próxima vez se sigue desde la versión guardada.
- **Repetir no altera el resultado.** Los incrementos insertan o actualizan por ID. Redis
  entrega el estado vigente de cada entidad: si ya es posterior a la versión que se está
  aplicando, la versión siguiente la vuelve a escribir igual.
- **Avisos.** El `eventId` se guarda después de sincronizar y el offset se confirma al final.
  Si el servicio cae en el medio, Kafka entrega otra vez y no se repite ningún efecto.
- **De a una.** El caso de uso es `synchronized`: la tarea y el listener no se superponen.
  Vale para una sola instancia del servicio, que es como se despliega.

| Situación | Resultado |
| --- | --- |
| Se pierde un aviso | Lo detecta la comprobación periódica. |
| Aviso repetido | Se reconoce por `eventId`. |
| Mensaje que no cumple el contrato | Se descarta con un log y se confirma su offset. |
| No se puede procesar un aviso | Tres reintentos. Después se detiene el listener sin confirmar el offset y la tarea periódica lo inicia otra vez. |
| La versión local quedó fuera de la ventana, falta una versión o hay datos inválidos | Snapshot. |
| El snapshot es anterior a lo publicado en Redis | Se guarda, pero queda `STALE` hasta alcanzar esa versión. |
| Redis no responde | `FAILED`, sin snapshot. Se reintenta en la próxima comprobación. |
| Falla el snapshot | `FAILED`. Se conserva la copia anterior. |
| Cátedra rechaza el JWT técnico | Se descarta y el próximo intento inicia otra sesión. |
| Se reinicia el servicio | Con copia, continúa con incrementos desde la versión guardada. |

`CURRENT` exige copia, versión local igual a la publicada, comprobación de hasta 60 s y
último intento correcto. Android puede buscar en una copia no vigente, con aviso. Turnos
recibe 503 si la agenda no está vigente. Health `UP` no certifica esas condiciones.

Contratos y seguridad: [CONTRATOS](CONTRATOS.md). Ejecución y pruebas:
[README](../README.md#compilar-y-verificar). Los documentos de `features/` conservan
las decisiones y evidencias históricas; esta vista describe la composición vigente.
