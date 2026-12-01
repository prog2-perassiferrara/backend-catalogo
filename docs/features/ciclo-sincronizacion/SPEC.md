# SPEC: Ciclo de sincronización del catálogo

**Estado:** Aprobada
**Revisión:** 2026-12-01.
**Referencias:** issue [#26](https://github.com/prog2-perassiferrara/backend-catalogo/issues/26), [CU-01](../../use-cases/CU-01-inicializar-o-reconstruir.md), [CU-02](../../use-cases/CU-02-incorporar-cambios.md), [CU-03](../../use-cases/CU-03-resolver-discontinuidad.md), [CU-05](../../use-cases/CU-05-consultar-agenda-vigente.md), [CU-06](../../use-cases/CU-06-estado-de-sincronizacion.md).
**Reemplaza, en lo que difiera:** [integracion-tecnica](../integracion-tecnica/SPEC.md), [snapshot-catalogo](../snapshot-catalogo/SPEC.md), [sincronizacion-incremental](../sincronizacion-incremental/SPEC.md), [parametrizacion-operativa](../parametrizacion-operativa/SPEC.md), [consolidar-ciclo-sincronizacion](../consolidar-ciclo-sincronizacion/SPEC.md), [simplificacion-configuracion](../simplificacion-configuracion/SPEC.md).

## Qué construimos y para quién

Catálogo mantiene una copia local coherente de categorías, profesionales y horarios, al día con cátedra. La usan los usuarios que buscan profesionales y Turnos, que necesita agendas vigentes. Se reducen los ciclos, estados y bloqueos de la sincronización.

## Situación actual

- Carga inicial, incrementos, recuperación y avisos se coordinan con ciclos, estados de ejecución y bloqueos persistidos que se superponen.
- Se conservan las rutas y los cuerpos HTTP, la copia única y las consultas resueltas localmente.

## Dentro del alcance

- **RF-01:** Descargar el snapshot si no hay copia confirmada. Las tres colecciones y su versión se reemplazan juntas o no cambia nada. Una copia vacía confirmada es una copia.
- **RF-02:** Aplicar en orden las versiones posteriores a la local, cada una guardada junto con sus cambios. Repetirla no altera el resultado.
- **RF-03:** Reconstruir con snapshot si la versión local queda fuera de la ventana de Redis, falta una versión o sus datos no son válidos.
- **RF-04:** No repetir un `eventId` procesado. Registrarlo y confirmar el offset después de sincronizar. Recuperar con una comprobación periódica los avisos perdidos.
- **RF-05:** Si Redis o cátedra no responden, conservar la copia y su versión, informar el error y reintentar en la próxima comprobación. Una caída de Redis no se interpreta como «al día».
- **RF-06:** Informar `CURRENT` solo con copia, versión local igual a la publicada, comprobación de hasta 60 s y último intento correcto. La búsqueda admite una copia no vigente con aviso y la agenda para Turnos responde 503.
- **RF-07:** Iniciar sesión en cátedra y comprobar grupo y aprovisionamiento. Si no se consigue, volver a intentarlo cuando se necesite, sin reiniciar.

## Fuera de alcance

- Criterios de búsqueda y seguridad JWT.
- La forma en que Turnos obtiene y conserva el acceso técnico.
- Ejecución con varias instancias del servicio.

## Flujo del caso de uso

1. El servicio arranca, pasa el intervalo de comprobación o llega un aviso de versión nueva.
2. Si el aviso ya se procesó, no se hace nada.
3. Sin copia, Catálogo descarga el snapshot y lo aplica.
4. Con copia, lee de Redis las versiones publicadas y aplica en orden las que faltan.
5. Si no puede continuar desde su versión, reconstruye con snapshot.
6. Registra la comprobación y, si hubo un aviso, su `eventId`.

## Datos y reglas de negocio

- El snapshot y el incremento traen categorías, profesionales y horarios semanales.
- Redis informa los IDs afectados por versión y el estado vigente de cada entidad.
- Se puede continuar si la versión local es al menos la más antigua disponible y no supera la publicada.
- La versión local avanza únicamente con los datos que le corresponden.
- Cátedra es la fuente autoritativa: se acepta un snapshot con versión menor a la local.

## Comportamiento del backend y casos alternativos

| Situación | Comportamiento esperado |
| --- | --- |
| Sincronización en curso | La siguiente espera su turno. Las consultas leen la última copia confirmada. |
| Sin copia | `NO_COPY`. Las consultas informan que no hay datos. |
| Sin versiones nuevas | Se registra la comprobación, sin cambios en la copia. |
| Aviso repetido | Sin efecto. |
| Aviso que no cumple el contrato | Se descarta con un log, sin bloquear los siguientes. |
| Aviso perdido | Lo detecta la comprobación periódica. |
| Versión fuera de la ventana, ausente o inválida | Snapshot. |
| Redis no disponible | `FAILED`, sin snapshot. Se conserva la copia. |
| Snapshot fallido o inválido | `FAILED`. Se conserva la copia. |
| Cátedra rechaza el JWT técnico | Se descarta y el próximo intento inicia otra sesión. |
| Reinicio | Con copia, continúa desde la versión guardada. |

## Restricciones del pedido

- No cambiar rutas ni cuerpos HTTP.
- No consultar a cátedra por cada búsqueda.
- Confirmar el offset después de persistir, según el anexo de integración, sección 16.
- No borrar datos existentes.

## Criterios de aceptación

- **CA-01 · RF-01:** Dado que no hay copia, cuando se sincroniza, entonces datos y versión quedan guardados juntos. Si falla, no cambia nada.
- **CA-02 · RF-02:** Dada una copia atrasada, cuando hay incrementos, entonces se aplican en orden y repetirlos no altera el resultado.
- **CA-03 · RF-03:** Dada una discontinuidad o datos inválidos, cuando se sincroniza, entonces la copia se reconstruye sin quedar aplicada a medias.
- **CA-04 · RF-04:** Dado un aviso, cuando se repite, se pierde o no se puede procesar, entonces no repite efectos, se recupera en la comprobación o se entrega otra vez.
- **CA-05 · RF-05:** Dada una caída de Redis o de cátedra, cuando se sincroniza, entonces la copia se conserva, se informa el error y se recupera sola.
- **CA-06 · RF-06:** Dado un estado de la copia, cuando se consulta, entonces `CURRENT` aparece solo con todas sus condiciones y la agenda no vigente responde 503.
- **CA-07 · RF-07:** Dado un fallo de acceso técnico, cuando cátedra vuelve a responder, entonces se obtiene la sesión sin reiniciar. Otro grupo o una cuenta no aprovisionada se rechazan.

## Cómo se comprueba el comportamiento

| Criterio | Condiciones y pasos | Resultado esperado |
| --- | --- | --- |
| CA-01 | Arrancar sin copia. Repetir con snapshot vacío, rechazado e inválido. | Copia completa, vacía válida, o la anterior intacta. |
| CA-02 | Publicar varias versiones y sincronizar dos veces. | Orden correcto y mismo resultado. |
| CA-03 | Salir de la ventana, quitar una versión, una entidad o la metadata, y romper una referencia. | Reconstrucción completa. |
| CA-04 | Repetir un aviso, no enviarlo, enviarlo inválido e impedir procesarlo. | Un efecto, recuperación, descarte y nueva entrega. |
| CA-05 | Detener Redis y hacer fallar el snapshot. | Copia conservada, `FAILED` y recuperación. |
| CA-06 | Variar versión, antigüedad y último error. | Estado correcto y 503 en la agenda no vigente. |
| CA-07 | Fallos, sesión vencida, otro grupo y estados no aprovisionados. | Recuperación o rechazo. |

## Decisiones pendientes

Ninguna.
