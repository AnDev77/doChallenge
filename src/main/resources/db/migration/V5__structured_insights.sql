-- Structured review snapshots are separate from the legacy v1 briefing contract.
CREATE TABLE structured_insight (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    symbol VARCHAR(12) NOT NULL,
    document_id BIGINT NOT NULL,
    payload LONGTEXT NOT NULL,
    content_sha256 CHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    approved_at DATETIME(6),
    reviewer VARCHAR(100),
    CONSTRAINT fk_insight_document FOREIGN KEY (document_id) REFERENCES rag_document(id),
    INDEX idx_insight_public (symbol, status, approved_at)
) ENGINE=InnoDB;
