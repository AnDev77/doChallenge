-- Independent of V8 frozen daily captures and the SEC publication/index tables.
CREATE TABLE news_provider_budget (
 provider VARCHAR(24) PRIMARY KEY, fence BIGINT NOT NULL DEFAULT 0,
 lease_token VARCHAR(64), lease_until DATETIME(6), next_allowed_at DATETIME(6)
) ENGINE=InnoDB;
CREATE TABLE news_collection_checkpoint (
 provider VARCHAR(24) NOT NULL, scope_key VARCHAR(80) NOT NULL, symbol VARCHAR(12) NOT NULL,
 upper_bound DATETIME(6) NOT NULL, revision BIGINT NOT NULL DEFAULT 0,
 fence BIGINT NOT NULL DEFAULT 0, lease_token VARCHAR(64), lease_until DATETIME(6),
 last_success_at DATETIME(6), last_error VARCHAR(64), PRIMARY KEY(provider,scope_key)
) ENGINE=InnoDB;
CREATE TABLE news_ingest_page (
 id CHAR(64) PRIMARY KEY, provider VARCHAR(24) NOT NULL, scope_key VARCHAR(80) NOT NULL,
 range_from DATETIME(6) NOT NULL, range_to DATETIME(6) NOT NULL,
 raw_sha256 CHAR(64) NOT NULL, raw_body LONGBLOB NOT NULL, observed_at DATETIME(6) NOT NULL
) ENGINE=InnoDB;
CREATE TABLE news_article (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, provider VARCHAR(24) NOT NULL,
 external_id VARCHAR(30) NOT NULL, source_status VARCHAR(16) NOT NULL,
 rights_reference VARCHAR(200) NOT NULL, UNIQUE(provider,external_id)
) ENGINE=InnoDB;
CREATE TABLE news_article_version (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, article_id BIGINT NOT NULL,
 content_sha256 CHAR(64) NOT NULL, source_payload LONGTEXT NOT NULL,
 page_id CHAR(64) NOT NULL, published_at DATETIME(6) NOT NULL,
 provider_updated_at DATETIME(6) NOT NULL, first_observed_at DATETIME(6) NOT NULL,
 UNIQUE(article_id,content_sha256),
 INDEX idx_news_version_time(article_id,provider_updated_at,first_observed_at),
 FOREIGN KEY(article_id) REFERENCES news_article(id), FOREIGN KEY(page_id) REFERENCES news_ingest_page(id)
) ENGINE=InnoDB;
CREATE TABLE news_article_symbol (
 article_id BIGINT NOT NULL, symbol VARCHAR(12) NOT NULL, first_observed_at DATETIME(6) NOT NULL,
 PRIMARY KEY(article_id,symbol), INDEX idx_news_symbol(symbol,article_id),
 FOREIGN KEY(article_id) REFERENCES news_article(id)
) ENGINE=InnoDB;
CREATE TABLE news_index_job (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, version_id BIGINT NOT NULL, contract_sha256 CHAR(64) NOT NULL,
 state VARCHAR(16) NOT NULL, attempt INT NOT NULL DEFAULT 0, write_fence BIGINT NOT NULL DEFAULT 0, next_attempt_at DATETIME(6) NOT NULL,
 lease_token VARCHAR(64), lease_until DATETIME(6), last_error VARCHAR(64),
 embedding_calls INT NOT NULL DEFAULT 0, completed_fence BIGINT,
 created_at DATETIME(6) NOT NULL, completed_at DATETIME(6),
 UNIQUE(version_id,contract_sha256), INDEX idx_news_job_claim(state,next_attempt_at,lease_until),
 FOREIGN KEY(version_id) REFERENCES news_article_version(id)
) ENGINE=InnoDB;
CREATE TABLE news_index_chunk (
 job_id BIGINT NOT NULL, ordinal_no INT NOT NULL, text_body TEXT NOT NULL,
 text_sha256 CHAR(64) NOT NULL, vector_payload LONGTEXT NOT NULL,
 vector_sha256 CHAR(64) NOT NULL, PRIMARY KEY(job_id,ordinal_no),
 FOREIGN KEY(job_id) REFERENCES news_index_job(id)
) ENGINE=InnoDB;
CREATE TABLE news_embedding_budget (
 day_utc DATE NOT NULL, contract_sha256 CHAR(64) NOT NULL, calls INT NOT NULL DEFAULT 0,
 PRIMARY KEY(day_utc,contract_sha256)
) ENGINE=InnoDB;
