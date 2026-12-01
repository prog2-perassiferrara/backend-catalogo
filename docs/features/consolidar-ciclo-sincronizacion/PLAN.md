# PLAN · Ciclo de sincronización compartido

- **RF-01.** El runner prepara la sesión y activa el monitor. Monitor y listener delegan en el coordinador incremental, que decide en un solo lugar si continuar o pedir un snapshot. Después de un fallo temporal, comparte una única fecha de reintento entre entradas.
- **RF-02.** Un adaptador implementa los dos puertos de persistencia. Un writer aplica ambas clases de lote y traduce el límite de commit a través del adaptador. Se mantiene el borrado transaccional del snapshot y la comprobación de referencias del incremento.
- **RF-03.** Mantener el guard y la comprobación de vigencia por ejecución. Validar el arranque y ejecutar las pruebas de snapshot, incremental, Kafka y consulta.
- **RF-04.** Compartir métodos con `@Transactional` entre los adaptadores JPA y agrupar lecturas Redis acotadas. Verificar commits ambiguos, discontinuidades, límites de lectura y arranque con copia previa.
