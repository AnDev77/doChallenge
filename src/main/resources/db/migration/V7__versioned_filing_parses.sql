-- Preserve old raw/chunk versions when the parser changes without changing the SEC source bytes.
ALTER TABLE rag_document DROP INDEX uk_rag_document_version;
ALTER TABLE rag_document ADD CONSTRAINT uk_rag_document_version UNIQUE
    (symbol,accession,document_name,raw_sha256,parser_version,chunk_version);
