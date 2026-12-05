package com.fitmeet.briefing.insight;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.briefing.ingestion.*;
import com.fitmeet.briefing.retrieval.KeywordReadinessService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.env.MockEnvironment;

class InsightResultSelectionTest {
    @TempDir Path directory;
    JdbcTemplate jdbc;
    StructuredInsightService service;
    InsightRefreshRunner runner;

    @BeforeEach void setup() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:selection-"+UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V3__rag_source_documents.sql")).execute(source);
        jdbc = new JdbcTemplate(source);
        service = new StructuredInsightService(jdbc, (instruction,input)->{
            throw new AssertionError("Selection must not call the model");
        }, new ObjectMapper(), directory.toString(), id->{
            throw new AssertionError("Selection must not call paid retrieval");
        });
        runner = new InsightRefreshRunner(mock(FilingIngestionService.class), new IngestionProperties(),
                new KeywordReadinessService(jdbc), service, mock(InsightSearchSnapshots.class), jdbc,
                new MockEnvironment(), new ObjectMapper());
    }

    long seed(String symbol, String html) throws Exception {
        String cik = symbol.equals("CAMT") ? "0001109138" : "0001181412";
        var issuer = new SecIssuer(symbol, cik, Set.of("6-K"));
        byte[] bytes = html.replace("<body>", "<body><p>Source document for the reporting period.</p>").getBytes(StandardCharsets.UTF_8);
        var raw = new RawFilingStore().save(directory, bytes);
        new FilingDocumentRepository(jdbc).save(new SecFiling(issuer, "0001181412-26-000001", "6-K",
                Instant.parse("2026-11-01T00:00:00Z"), "report.htm"), Instant.parse("2026-12-03T00:00:00Z"), raw,
                FilingChunker.chunks(bytes));
        new KeywordReadinessService(jdbc).markPendingReady(100);
        return jdbc.queryForObject("SELECT MAX(id) FROM rag_document", Long.class);
    }

    @ParameterizedTest @ValueSource(strings={"CAMT","SPCX"})
    void latestOrdinaryFilingIsSkippedAndOlderQuarterlyResultsAreSelected(String symbol) throws Exception {
        long results = seed(symbol, symbol.equals("CAMT") ? InsightTestFilings.camt() : InsightTestFilings.spcx());
        long ordinary = seed(symbol, "<p>The board appointed a new independent director at its November meeting.</p>");
        assertThat(service.hasQuarterlyResults(ordinary)).isFalse();
        assertThat(runner.latestResults(symbol)).isEqualTo(results);
    }

    @Test void nonResultsSourceStillCannotBeGenerated() throws Exception {
        long id = seed("CAMT", "<p>The board appointed a new independent director.</p>");
        assertThatThrownBy(()->service.generate(id)).hasMessageContaining("No supported");
    }

    @Test void corruptOrdinaryRawCannotBeSkippedToOlderResults() throws Exception {
        seed("CAMT", InsightTestFilings.camt());
        long latest = seed("CAMT", "<p>The board appointed a new independent director.</p>");
        String key = jdbc.queryForObject("SELECT raw_storage_key FROM rag_document WHERE id=?", String.class, latest);
        Files.writeString(directory.resolve(key), "changed");
        assertThatThrownBy(()->runner.latestResults("CAMT")).hasMessageContaining("hash mismatch");
    }

    @Test void corruptOrdinaryChunksCannotBeSkippedToOlderResults() throws Exception {
        seed("CAMT", InsightTestFilings.camt());
        long latest = seed("CAMT", "<p>The board appointed a new independent director.</p>");
        jdbc.update("UPDATE rag_chunk SET text_sha256=? WHERE document_id=?", "0".repeat(64), latest);
        assertThatThrownBy(()->runner.latestResults("CAMT")).hasMessageContaining("Parsed source hash mismatch");
    }

    @Test void unsupportedFinancialFormatCannotBeSkippedToOlderResults() throws Exception {
        seed("SPCX", InsightTestFilings.spcx());
        seed("SPCX", FinancialFactExtractorTest.tagged("14,575", "6", "1181412").replace("num-dot-decimal", "num-comma-decimal"));
        assertThatThrownBy(()->runner.latestResults("SPCX")).hasMessageContaining("No supported");
    }

    @Test void unrecognizedFinancialNarrativeCannotBeSkippedToOlderResults() throws Exception {
        seed("CAMT", InsightTestFilings.camt());
        seed("CAMT", "<p>Quarterly financial results: revenues are reported in an unsupported presentation.</p>");
        assertThatThrownBy(()->runner.latestResults("CAMT")).hasMessageContaining("No supported");
    }

    @Test void issuerMismatchCannotBeSkippedToOlderResults() throws Exception {
        seed("SPCX", InsightTestFilings.spcx());
        seed("SPCX", FinancialFactExtractorTest.tagged("14,575", "6", "999"));
        assertThatThrownBy(()->runner.latestResults("SPCX")).hasMessageContaining("issuer mismatch");
    }
}
