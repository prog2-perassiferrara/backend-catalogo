-- Las columnas y tablas anteriores se conservan, solo dejan de usarse.
ALTER TABLE catalog_sync_state ADD COLUMN last_error VARCHAR(100) NULL;

CREATE TABLE processed_event (
    event_id VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL PRIMARY KEY,
    new_version BIGINT NOT NULL,
    processed_at DATETIME(6) NOT NULL
) ENGINE=InnoDB;

INSERT INTO processed_event (event_id, new_version, processed_at)
SELECT event_id, new_version, processed_at FROM catalog_processed_event WHERE CHAR_LENGTH(event_id) <= 255;
