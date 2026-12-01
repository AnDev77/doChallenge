package com.fitmeet.briefing.retrieval.opensearch;

import static org.assertj.core.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.briefing.ingestion.*;
import com.fitmeet.briefing.retrieval.*;
import com.fitmeet.briefing.publication.BriefingDraftService;
import com.fitmeet.briefing.generation.BriefingGenerationService;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/** Real engine/HTTP/DB. Synthetic vectors test wiring only, not semantic quality. */
@Tag("opensearch")
class OpenSearchIntegrationTest {
    @TempDir Path directory;
    private static final Instant AS_OF = Instant.parse("2026-11-18T12:00:00Z");
    private JdbcTemplate jdbc;
    private FilingDocumentRepository documents;
    private OpenSearchHttp http;
    private String index;
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicInteger embeddings = new AtomicInteger();
    private final QueryEmbedding synthetic = new QueryEmbedding() {
        public String model() { return "synthetic-test-only"; }
        public int dimensions() { return 3; }
        public float[] embed(String text, boolean document) {
            embeddings.incrementAndGet();
            return text.contains("revenue") || text.contains("매출") ? new float[]{1, 0, 0} : new float[]{0, 1, 0};
        }
    };

    @BeforeEach void setup() {
        String endpoint = System.getenv("OPENSEARCH_TEST_URL");
        assertThat(endpoint).as("Real engine is required, not skipped").isNotBlank();
        http = new OpenSearchHttp(endpoint, "", "", mapper);
        index = "sg-briefing-test-" + UUID.randomUUID();
        var ds = new DriverManagerDataSource("jdbc:h2:mem:search-" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V3__rag_source_documents.sql"),
                new ClassPathResource("db/migration/V4__briefing_draft_review.sql")).execute(ds);
        jdbc = new JdbcTemplate(ds);
        documents = new FilingDocumentRepository(jdbc);
    }

    @Test void bm25FindsEvidenceOutsideLegacy512AndFreezesTheScope() throws Exception {
        save("CAMT", "0001109138-26-000001", "2026-11-16T12:00:00Z", List.of("revenue proprietary technology"));
        long target = jdbc.queryForObject("SELECT id FROM rag_chunk", Long.class);
        save("CAMT", "0001109138-26-000002", "2026-11-17T12:00:00Z",
                IntStream.range(0, 513).mapToObj(i -> "revenue ordinary discussion " + i).toList());
        save("OTHER", "0001109138-26-000003", "2026-11-17T12:00:00Z", List.of("revenue proprietary technology"));
        save("CAMT", "0001109138-26-000004", "2026-11-19T12:00:00Z", List.of("future revenue proprietary"));
        new KeywordReadinessService(jdbc).markPendingReady(10);
        assertThat(new EvidenceRetriever(jdbc).search("CAMT", "revenue proprietary", AS_OF, 7, 8))
                .extracting(EvidenceRetriever.Evidence::chunkId).doesNotContain(target);
        var search = search("bm25");
        assertThat(search.build("CAMT", AS_OF, 7)).isEqualTo(514);
        assertThat(search.search("CAMT", "revenue proprietary", AS_OF, 7, 8).getFirst().chunkId()).isEqualTo(target);
        assertThatThrownBy(() -> search.search("CAMT", "revenue", AS_OF.plusSeconds(1), 7, 8))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("scope");
        assertThatThrownBy(() -> http.request("PUT", "/" + index + "/_doc/99999", java.util.Map.of("text", "mutation")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(embeddings).hasValue(0);
    }

    @Test void hybridUsesDbEvidenceAndGeneratesWithoutSearchingInsideTheTransaction() throws Exception {
        save("CAMT", "0001109138-26-000005", "2026-11-17T12:00:00Z",
                List.of("revenue increased with sustained demand", "governance and director appointments"));
        new KeywordReadinessService(jdbc).markPendingReady(10);
        var search = search("hybrid");
        assertThat(search.build("CAMT", AS_OF, 7)).isEqualTo(2);
        var found = search.search("CAMT", "매출", AS_OF, 7, 8);
        assertThat(found.getFirst().text()).contains("revenue");
        int beforeGeneration = embeddings.get();
        var drafts = new BriefingDraftService(jdbc, search);
        var generation = new BriefingGenerationService(search, drafts, (system, input) -> {
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return "{\"summary\":\"매출이 증가했다는 내용입니다\",\"citation_ids\":[" + found.getFirst().chunkId() + "]}";
        }, mapper);
        var draft = generation.generate("CAMT", "매출", AS_OF, 7);
        assertThat(embeddings.get() - beforeGeneration).as("Query embedding is not repeated during draft persistence").isEqualTo(1);
        assertThat(draft.status()).isEqualTo("DRAFT");
        assertThat(drafts.latestApproved("CAMT")).isEmpty();
        jdbc.update("UPDATE rag_chunk SET section_text='tampered evidence' WHERE id=?", found.getFirst().chunkId());
        assertThatThrownBy(() -> search.search("CAMT", "매출", AS_OF, 7, 8))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("hash");
    }

    @Test void pendingRevisionInvalidatesFrozenSearchEvidence() throws Exception {
        String accession = "0001109138-26-000006";
        save("CAMT", accession, "2026-11-17T12:00:00Z", List.of("revenue before correction"));
        new KeywordReadinessService(jdbc).markPendingReady(10);
        var search = search("bm25");
        search.build("CAMT", AS_OF, 7);
        var issuer = new SecIssuer("CAMT", "0001109138", Set.of("6-K"));
        var filing = new SecFiling(issuer, accession, "6-K", Instant.parse("2026-11-17T12:00:00Z"), "report.htm");
        var raw = new RawFilingStore().save(directory, "correction".getBytes(StandardCharsets.UTF_8));
        documents.save(filing, Instant.parse("2026-11-18T11:00:00Z"), raw, List.of("revenue corrected"));
        assertThatThrownBy(() -> search.search("CAMT", "revenue", AS_OF, 7, 8))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("stale");
    }

    private OpenSearchEvidenceSearch search(String mode) {
        return new OpenSearchEvidenceSearch(http, new EligibleEvidenceStore(jdbc), synthetic, index, mode, 50);
    }
    private void save(String symbol, String accession, String accepted, List<String> text) throws Exception {
        var issuer = new SecIssuer(symbol, "0001109138", Set.of("6-K"));
        var filing = new SecFiling(issuer, accession, "6-K", Instant.parse(accepted), "report.htm");
        var raw = new RawFilingStore().save(directory, String.join("\n", text).getBytes(StandardCharsets.UTF_8));
        documents.save(filing, Instant.parse(accepted).plusSeconds(1), raw, text);
    }
}
