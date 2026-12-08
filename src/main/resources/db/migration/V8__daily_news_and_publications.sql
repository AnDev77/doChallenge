-- Additive source snapshots; no changes to existing SEC publication tables.
CREATE TABLE daily_input_snapshot (
    input_sha256 CHAR(64) PRIMARY KEY,
    symbol VARCHAR(12) NOT NULL,
    session_date DATE NOT NULL,
    manifest_sha256 CHAR(64) NOT NULL,
    manifest_payload LONGTEXT NOT NULL,
    fixture BOOLEAN NOT NULL,
    as_of DATETIME(6) NOT NULL,
    imported_at DATETIME(6) NOT NULL,
    INDEX idx_daily_input_symbol(symbol,session_date,imported_at)
) ENGINE=InnoDB;
CREATE TABLE daily_capture_observation (
    manifest_sha256 CHAR(64) PRIMARY KEY,
    input_sha256 CHAR(64) NOT NULL,
    checked_at DATETIME(6) NOT NULL,
    FOREIGN KEY(input_sha256) REFERENCES daily_input_snapshot(input_sha256)
) ENGINE=InnoDB;
CREATE TABLE market_bar (
    input_sha256 CHAR(64) NOT NULL,
    session_date DATE NOT NULL,
    asset_id VARCHAR(128) NOT NULL,
    feed VARCHAR(8) NOT NULL,
    adjustment VARCHAR(8) NOT NULL,
    close_value DECIMAL(38,15) NOT NULL,
    volume_value DECIMAL(38,15) NOT NULL,
    raw_sha256 CHAR(64) NOT NULL,
    fetched_at DATETIME(6) NOT NULL,
    PRIMARY KEY(input_sha256,session_date),
    FOREIGN KEY(input_sha256) REFERENCES daily_input_snapshot(input_sha256)
) ENGINE=InnoDB;
CREATE TABLE news_document (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    provider VARCHAR(24) NOT NULL,
    source_id VARCHAR(30) NOT NULL,
    content_sha256 CHAR(64) NOT NULL,
    publisher VARCHAR(120) NOT NULL,
    canonical_url VARCHAR(4000) NOT NULL,
    headline VARCHAR(2000) NOT NULL,
    source_payload LONGTEXT NOT NULL,
    published_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    UNIQUE(provider,source_id,content_sha256)
) ENGINE=InnoDB;
CREATE TABLE daily_snapshot_news (
    input_sha256 CHAR(64) NOT NULL,
    document_id BIGINT NOT NULL,
    raw_sha256 CHAR(64) NOT NULL,
    fetched_at DATETIME(6) NOT NULL,
    PRIMARY KEY(input_sha256,document_id),
    FOREIGN KEY(input_sha256) REFERENCES daily_input_snapshot(input_sha256),
    FOREIGN KEY(document_id) REFERENCES news_document(id)
) ENGINE=InnoDB;
CREATE TABLE news_chunk (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    document_id BIGINT NOT NULL,
    ordinal_no INT NOT NULL,
    section_text TEXT NOT NULL,
    text_sha256 CHAR(64) NOT NULL,
    UNIQUE(document_id,ordinal_no),
    FOREIGN KEY(document_id) REFERENCES news_document(id)
) ENGINE=InnoDB;
CREATE TABLE daily_search_snapshot (
    input_sha256 CHAR(64) PRIMARY KEY,
    index_name VARCHAR(128) NOT NULL UNIQUE,
    manifest_sha256 CHAR(64) NOT NULL,
    FOREIGN KEY(input_sha256) REFERENCES daily_input_snapshot(input_sha256)
) ENGINE=InnoDB;
CREATE TABLE daily_briefing (
    id VARCHAR(64) PRIMARY KEY,
    input_sha256 CHAR(64) NOT NULL,
    generation_sha256 CHAR(64) NOT NULL UNIQUE,
    revision INT NOT NULL,
    payload LONGTEXT NOT NULL,
    content_sha256 CHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    approved_at DATETIME(6),
    reviewer VARCHAR(100),
    withdrawn_at DATETIME(6),
    withdrawal_reason VARCHAR(500),
    FOREIGN KEY(input_sha256) REFERENCES daily_input_snapshot(input_sha256)
) ENGINE=InnoDB;
CREATE TABLE daily_generation_run (
    generation_sha256 CHAR(64) PRIMARY KEY,
    input_sha256 CHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    stage VARCHAR(32) NOT NULL,
    owner VARCHAR(64) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6),
    publication_id VARCHAR(64),
    FOREIGN KEY(input_sha256) REFERENCES daily_input_snapshot(input_sha256)
) ENGINE=InnoDB;
CREATE TABLE daily_generation_lock (
    id INT PRIMARY KEY,
    owner VARCHAR(64),
    leased_until DATETIME(6)
) ENGINE=InnoDB;
INSERT INTO daily_generation_lock(id) VALUES(1);
