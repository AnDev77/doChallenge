-- Additive: old API images can continue reading their existing structured_insight rows.
CREATE TABLE insight_search_snapshot (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    document_id BIGINT NOT NULL,
    symbol VARCHAR(12) NOT NULL,
    index_name VARCHAR(128) NOT NULL UNIQUE,
    as_of DATETIME(6) NOT NULL,
    days INT NOT NULL,
    manifest_sha256 CHAR(64) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_insight_snapshot_document FOREIGN KEY(document_id) REFERENCES rag_document(id)
) ENGINE=InnoDB;
CREATE TABLE insight_generation_run (
    input_sha256 CHAR(64) NOT NULL PRIMARY KEY,
    document_id BIGINT NOT NULL,
    snapshot_id VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    stage VARCHAR(32) NOT NULL,
    attempts INT NOT NULL,
    publication_id VARCHAR(64),
    started_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6),
    CONSTRAINT fk_insight_run_document FOREIGN KEY(document_id) REFERENCES rag_document(id),
    CONSTRAINT fk_insight_run_snapshot FOREIGN KEY(snapshot_id) REFERENCES insight_search_snapshot(id)
) ENGINE=InnoDB;
CREATE TABLE insight_generation_lock (
    id INT NOT NULL PRIMARY KEY,
    owner VARCHAR(64),
    leased_until DATETIME(6)
) ENGINE=InnoDB;
INSERT INTO insight_generation_lock(id) VALUES(1);
ALTER TABLE structured_insight ADD COLUMN withdrawn_at DATETIME(6);
ALTER TABLE structured_insight ADD COLUMN withdrawal_reason VARCHAR(500);
