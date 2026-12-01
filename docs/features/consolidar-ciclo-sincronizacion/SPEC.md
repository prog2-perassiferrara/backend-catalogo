# SPEC · Ciclo de sincronización compartido

Los CU-01 a CU-03 comparten la decisión de sincronización. Sin copia confirmada se descarga un snapshot. Con copia se comprueba la publicación y se continúa por incremental o se reconstruye si hay discontinuidad.

- **RF-01 / CA-01.** Tras obtener acceso técnico se programa una comprobación inmediata. Una copia confirmada, incluso vacía, sirve de base. Ante un fallo temporal sin copia, el monitor puede volver a solicitar un snapshot. Cada disparo incremental hace un intento. La reentrega o el monitor reanudan tras la pausa configurada.
- **RF-02 / CA-02.** Conservar reemplazo del snapshot, incremental por lote, atomicidad de datos y versión, deduplicación y confirmación de offsets solo con constancia durable.
- **RF-03 / CA-03.** Conservar búsqueda y agenda, sus contratos HTTP y el control de vigencia.
- **RF-04 / CA-04.** Reducir los pasos internos de persistencia y lectura Redis conservando la atomicidad, los límites de tiempo y las comprobaciones de continuidad y vigencia.
