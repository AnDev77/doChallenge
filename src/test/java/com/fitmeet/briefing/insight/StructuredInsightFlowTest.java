package com.fitmeet.briefing.insight;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.briefing.generation.BriefingModel;
import com.fitmeet.briefing.ingestion.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class StructuredInsightFlowTest {
    @TempDir Path directory;
    private JdbcTemplate database() {
        var source = new DriverManagerDataSource("jdbc:h2:mem:insight-"+UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V3__rag_source_documents.sql"),
            new ClassPathResource("db/migration/V5__structured_insights.sql")).execute(source);
        return new JdbcTemplate(source);
    }
    private long seed(JdbcTemplate jdbc, String symbol) throws Exception {
        String cik = symbol.equals("CAMT") ? "0001109138" : "0001181412";
        String html = symbol.equals("CAMT") ? "<p>Revenues for the third quarter of 2026 were $161.3 million. This compares to third quarter 2025 revenues of $126.0 million.</p>"
            : FinancialFactExtractorTest.tagged("14,575", "6", "1181412");
        var raw = new RawFilingStore().save(directory, html.getBytes(StandardCharsets.UTF_8));
        var issuer = new SecIssuer(symbol,cik,Set.of("10-Q"));
        new FilingDocumentRepository(jdbc).save(new SecFiling(issuer,"0001181412-26-000001","10-Q",Instant.parse("2026-11-01T00:00:00Z"),"report.htm"),
            Instant.parse("2026-12-03T00:00:00Z"),raw,List.of("source evidence"));
        return jdbc.queryForObject("SELECT MAX(id) FROM rag_document", Long.class);
    }
    private String output(String factId) {
        return """
            {"title":"실적 변화와 다음 확인점","sections":[
            {"id":"highlights","title":"주요 변화","claims":[{"id":"c1","text":"보고 기간 매출을 원문과 함께 확인할 수 있습니다.","kind":"FACT","factIds":["%s"],"evidenceIds":["e1"]}]},
            {"id":"guidance","title":"회사 전망","claims":[{"id":"c2","text":"제공 자료에서는 수치 전망을 확인하지 못했습니다.","kind":"UNKNOWN","factIds":[],"evidenceIds":[]}]},
            {"id":"risks","title":"확인할 부분","claims":[{"id":"c3","text":"추가적인 위험 검토가 필요합니다.","kind":"UNKNOWN","factIds":[],"evidenceIds":[]}]}]}
            """.formatted(factId);
    }
    @Test void bothIssuersGenerateReviewApproveAndRemainPublicBeyondThirtyDays() throws Exception {
        var jdbc = database();
        for (String symbol : List.of("CAMT", "SPCX")) {
            var calls = new AtomicInteger();
            var service = new StructuredInsightService(jdbc, (instruction,input) -> { calls.incrementAndGet(); return output("f1"); }, new ObjectMapper(),directory.toString());
            var mvc = MockMvcBuilders.standaloneSetup(new StructuredInsightController(service)).build();
            var draft = service.generate(seed(jdbc,symbol));
            String id = draft.path("publicationId").asText(), hash = draft.path("contentSha256").asText();
            mvc.perform(get("/api/v2/insights/"+id)).andExpect(status().isNotFound());
            mvc.perform(get("/api/v2/insights/absent")).andExpect(status().isNotFound());
            assertThatThrownBy(() -> service.approve(id,"0".repeat(64),"reviewer")).hasMessageContaining("changed");
            service.approve(id,hash,"test-reviewer");
            mvc.perform(get("/api/v2/insights/"+id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.fixture").value(false))
                .andExpect(jsonPath("$.provenance").doesNotExist())
                .andExpect(jsonPath("$.facts[0].unit").value("USD"));
            mvc.perform(get("/api/v2/instruments/"+symbol+"/insights")).andExpect(status().isOk()).andExpect(jsonPath("$[0].symbol").value(symbol));
            assertThat(calls).hasValue(1); // Reads and approval never call the model.
            assertThatThrownBy(() -> service.approve(id,hash,"test-reviewer")).hasMessageContaining("changed");
            jdbc.update("UPDATE structured_insight SET payload=REPLACE(payload,'실적 변화','변조된 내용') WHERE id=?", id);
            assertThatThrownBy(() -> service.published(id)).hasMessageContaining("snapshot changed");
        }
    }
    @Test void unknownFactsAndInventedNumbersDoNotPersist() throws Exception {
        var jdbc = database(); long document = seed(jdbc,"CAMT");
        for (String response : List.of(output("missing"), output("f1").replace("보고 기간", "2027년"), output("f1")+" {}")) {
            var service = new StructuredInsightService(jdbc,(a,b)->response,new ObjectMapper(),directory.toString());
            assertThatThrownBy(() -> service.generate(document)).isInstanceOf(IllegalStateException.class);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM structured_insight",Integer.class)).isZero();
    }
    @Test void rawTamperingBlocksApprovalAndGeneration() throws Exception {
        var jdbc = database(); long document = seed(jdbc,"CAMT");
        var service = new StructuredInsightService(jdbc,(a,b)->output("f1"),new ObjectMapper(),directory.toString());
        var draft = service.generate(document);
        String key = jdbc.queryForObject("SELECT raw_storage_key FROM rag_document WHERE id=?",String.class,document);
        java.nio.file.Files.writeString(directory.resolve(key),"corrupt");
        assertThatThrownBy(() -> service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test-reviewer")).hasMessageContaining("hash mismatch");
        assertThatThrownBy(() -> service.generate(document)).hasMessageContaining("hash mismatch");
    }
}
