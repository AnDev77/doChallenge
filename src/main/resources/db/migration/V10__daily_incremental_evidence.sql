-- Immutable selected evidence: mutable search results never share a generation identity.
CREATE TABLE daily_news_evidence_snapshot (
    manifest_sha256 CHAR(64) PRIMARY KEY,
    input_sha256 CHAR(64) NOT NULL,
    scope_sha256 CHAR(64) NOT NULL,
    source_policy_reference VARCHAR(255) NOT NULL,
    payload LONGTEXT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY daily_news_scope (input_sha256, scope_sha256)
);
