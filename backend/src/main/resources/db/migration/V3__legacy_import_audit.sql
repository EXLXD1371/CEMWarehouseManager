-- Source metadata and non-login snapshots accompany a reviewed offline import.
-- Old plaintext passwords must never be copied into these tables.
CREATE TABLE legacy_import_batch (
    id VARCHAR(36) PRIMARY KEY,
    source VARCHAR(120) NOT NULL UNIQUE,
    source_sha256 CHAR(64) NOT NULL,
    policies_json LONGTEXT NOT NULL,
    manifest_json LONGTEXT NOT NULL,
    imported_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE legacy_entity (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    source VARCHAR(120) NOT NULL,
    source_table VARCHAR(32) NOT NULL,
    source_id VARCHAR(64) NOT NULL,
    mapped_id VARCHAR(64),
    batch_id VARCHAR(36) NOT NULL,
    raw_json LONGTEXT NOT NULL,
    UNIQUE KEY uq_legacy_entity (source, source_table, source_id),
    KEY idx_legacy_entity_batch (batch_id),
    FOREIGN KEY (batch_id) REFERENCES legacy_import_batch(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
