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
            new ClassPathResource("db/migration/V5__structured_insights.sql"),new ClassPathResource("db/migration/V6__insight_generation_snapshots.sql")).execute(source);
        return new JdbcTemplate(source);
    }
    private long seed(JdbcTemplate jdbc, String symbol) throws Exception {
        String cik = symbol.equals("CAMT") ? "0001109138" : "0001181412";
        String html = symbol.equals("CAMT") ? InsightTestFilings.camt() : InsightTestFilings.spcx();
        var raw = new RawFilingStore().save(directory, html.getBytes(StandardCharsets.UTF_8));
        var issuer = new SecIssuer(symbol,cik,Set.of("10-Q"));
        new FilingDocumentRepository(jdbc).save(new SecFiling(issuer,"0001181412-26-000001","10-Q",Instant.parse("2026-11-01T00:00:00Z"),"report.htm"),
            Instant.parse("2026-12-03T00:00:00Z"),raw,FilingChunker.chunks(html.getBytes(StandardCharsets.UTF_8)));
        long id=jdbc.queryForObject("SELECT MAX(id) FROM rag_document", Long.class);
        new com.fitmeet.briefing.retrieval.KeywordReadinessService(jdbc).markPendingReady(100);
        jdbc.update("INSERT INTO insight_search_snapshot(id,document_id,symbol,index_name,as_of,days,manifest_sha256,created_at) VALUES(?,?,?,?,?,365,?,?)",
            "snapshot-"+id,id,symbol,"sg-briefing-test-"+id,java.time.LocalDateTime.parse("2026-12-04T00:00:00"),"0".repeat(64),java.time.LocalDateTime.parse("2026-12-04T00:00:00"));
        return id;
    }
    private InsightEvidenceSource evidence(JdbcTemplate jdbc) {
        return id->{String symbol=jdbc.queryForObject("SELECT symbol FROM rag_document WHERE id=?",String.class,id);
            var rows=new com.fitmeet.briefing.retrieval.EligibleEvidenceStore(jdbc).load(symbol,Instant.parse("2026-12-04T00:00:00Z"),365,null,20001)
                .stream().filter(e->e.documentId()==id&&e.text().toLowerCase().contains("risk")).limit(1).toList();
            return new InsightEvidenceSource.Snapshot("snapshot-"+id,"sg-briefing-test-"+id,"0".repeat(64),Instant.parse("2026-12-04T00:00:00Z"),rows);};
    }
    private String completeOutput(String input) {
        try {
            var mapper=new ObjectMapper();var data=mapper.readTree(input);var result=(com.fasterxml.jackson.databind.node.ObjectNode)mapper.readTree(output("f1"));
            var actual=(com.fasterxml.jackson.databind.node.ObjectNode)result.path("sections").get(0).path("claims").get(0);
            var ids=actual.putArray("factIds");var text=new StringBuilder("보고 기간 주요 실적: ");
            for(var f:data.path("facts")) if(f.path("kind").asText().equals("ACTUAL")) {
                ids.add(f.path("id").asText());
                if(f.path("periodEnd").asText().equals("2026-09-30")) text.append(f.path("metric").asText()).append(" {{value:").append(f.path("id").asText()).append("}}, ");
            }
            actual.put("text",text.toString());
            var guidance=(com.fasterxml.jackson.databind.node.ObjectNode)result.path("sections").get(1).path("claims").get(0);
            var refs=guidance.putArray("factIds");var outlook=new StringBuilder("회사의 전망: ");
            for(var f:data.path("facts")) if(f.path("kind").asText().equals("GUIDANCE")) {refs.add(f.path("id").asText());outlook.append("{{period:").append(f.path("id").asText()).append("}} {{value:").append(f.path("id").asText()).append("}}, ");}
            if(!refs.isEmpty()){guidance.put("kind","MANAGEMENT_GUIDANCE").put("text",outlook.toString());guidance.putArray("evidenceIds").add("e1");}
            var risk=(com.fasterxml.jackson.databind.node.ObjectNode)result.path("sections").get(2).path("claims").get(0);
            risk.put("kind","FACT").put("text","원문은 공급망 또는 사업 통합 위험을 설명합니다.");risk.putArray("evidenceIds").add("e1");
            return result.toString();
        }catch(Exception error){throw new IllegalStateException(error);}
    }
    private String output(String factId) {
        return """
            {"title":"실적 변화와 다음 확인점","sections":[
            {"id":"highlights","title":"주요 변화","claims":[{"id":"c1","text":"보고 기간 매출은 {{value:%s}}입니다.","kind":"FACT","factIds":["%s"],"evidenceIds":["e1"]}]},
            {"id":"guidance","title":"회사 전망","claims":[{"id":"c2","text":"제공 자료에서는 수치 전망을 확인하지 못했습니다.","kind":"UNKNOWN","factIds":[],"evidenceIds":[]}]},
            {"id":"risks","title":"확인할 부분","claims":[{"id":"c3","text":"추가적인 위험 검토가 필요합니다.","kind":"UNKNOWN","factIds":[],"evidenceIds":[]}]}]}
            """.formatted(factId, factId);
    }
    @Test void bothIssuersGenerateReviewApproveAndRemainPublicBeyondThirtyDays() throws Exception {
        var jdbc = database();
        for (String symbol : List.of("CAMT", "SPCX")) {
            var calls = new AtomicInteger();
            var service = new StructuredInsightService(jdbc, (instruction,input) -> { calls.incrementAndGet(); return completeOutput(input); }, new ObjectMapper(),directory.toString(),evidence(jdbc));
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
    @Test void selectionSkipsNonResultsButCannotHideAnUnsupportedFinancialFiling() throws Exception {
        var jdbc=database();
        for(String text:List.of("<h1>Change in directors</h1><p>The board appointed a new independent director.</p>","<h1>Quarterly results</h1><p>Quarterly financial results use a new unsupported presentation.</p>")) {
            var raw=new RawFilingStore().save(directory,text.getBytes(StandardCharsets.UTF_8));
            new FilingDocumentRepository(jdbc).save(new SecFiling(new SecIssuer("SPCX","0001181412",Set.of("8-K")),
                "0001181412-26-000002","8-K",Instant.parse("2026-11-04T00:00:00Z"),"report.htm"),Instant.parse("2026-12-03T00:00:00Z"),raw,FilingChunker.chunks(text.getBytes(StandardCharsets.UTF_8)));
            long id=jdbc.queryForObject("SELECT MAX(id) FROM rag_document",Long.class);
            var service=new StructuredInsightService(jdbc,(a,b)->{throw new AssertionError("Preflight must not call model");},new ObjectMapper(),directory.toString(),evidence(jdbc));
            if(text.contains("Quarterly results"))assertThatThrownBy(()->service.hasQuarterlyResults(id)).hasMessageContaining("No supported");
            else assertThat(service.hasQuarterlyResults(id)).isFalse();
        }
    }
    @Test void canonicalNumberTokensSupplyMissingDuplicateMetadataWithoutChangingTheirValues() throws Exception {
        var jdbc=database();long document=seed(jdbc,"CAMT");
        var mapper=new ObjectMapper();
        var service=new StructuredInsightService(jdbc,(instruction,input)->{
            try {
                var output=mapper.readTree(completeOutput(input));
                for(var section:output.path("sections")) for(var claim:section.path("claims"))
                    ((com.fasterxml.jackson.databind.node.ObjectNode)claim).putArray("factIds");
                return output.toString();
            }catch(Exception e){throw new IllegalStateException(e);}
        },mapper,directory.toString(),evidence(jdbc));
        var draft=service.generate(document);
        var claim=draft.path("sections").get(0).path("claims").get(0);
        assertThat(claim.path("factIds")).isNotEmpty();
        assertThat(claim.path("evidenceIds").findValuesAsText("missing")).isEmpty();
        assertThat(claim.path("text").asText()).contains("1억 6,130만 달러").doesNotContain("{{");
        assertThat(draft.path("reviewFindings")).isEmpty();
        var published=service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test");
        assertThat(published.path("status").asText()).isEqualTo("PUBLISHED");
    }
    @Test void unknownFactsAndInventedNumbersDoNotPersist() throws Exception {
        var jdbc = database(); long document = seed(jdbc,"CAMT");
        for (String response : List.of(output("missing"), output("f1").replace("보고 기간", "2027년"), output("f1")+" {}")) {
            var service = new StructuredInsightService(jdbc,(a,b)->response,new ObjectMapper(),directory.toString(),evidence(jdbc));
            assertThatThrownBy(() -> service.generate(document)).isInstanceOf(IllegalStateException.class);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM structured_insight",Integer.class)).isZero();
    }
    @Test void rawTamperingBlocksApprovalAndGeneration() throws Exception {
        var jdbc = database(); long document = seed(jdbc,"CAMT");
        var service = new StructuredInsightService(jdbc,(a,b)->completeOutput(b),new ObjectMapper(),directory.toString(),evidence(jdbc));
        var draft = service.generate(document);
        String key = jdbc.queryForObject("SELECT raw_storage_key FROM rag_document WHERE id=?",String.class,document);
        java.nio.file.Files.writeString(directory.resolve(key),"corrupt");
        assertThatThrownBy(() -> service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test-reviewer")).hasMessageContaining("hash mismatch");
        assertThatThrownBy(() -> service.generate(document)).hasMessageContaining("hash mismatch");
    }
    @Test void normalizedGuidanceRetainsItsSourceQualifierThroughApproval() throws Exception {
        var jdbc=database();long document=seed(jdbc,"CAMT");var mapper=new ObjectMapper();
        var service=new StructuredInsightService(jdbc,(instruction,input)->{
            try {
                var data=mapper.readTree(input);var answer=mapper.readTree(completeOutput(input));
                String id=java.util.stream.StreamSupport.stream(data.path("facts").spliterator(),false)
                    .filter(f->f.path("qualifier").asText().equals("GREATER_THAN")).findFirst().orElseThrow().path("id").asText();
                var claim=(com.fasterxml.jackson.databind.node.ObjectNode)answer.path("sections").get(1).path("claims").get(0);
                claim.put("text",claim.path("text").asText()+" {{period:"+id+"}} 연간 매출이 {{value:"+id+"}}을 초과할 전망입니다.");
                return answer.toString();
            } catch(Exception error){throw new IllegalStateException(error);}
        },mapper,directory.toString(),evidence(jdbc));
        var draft=service.generate(document);
        assertThat(draft.path("sections").toString()).contains("8억 달러를 초과").doesNotContain("연간 연간","초과을 초과");
        assertThat(draft.path("facts").toString()).contains("GREATER_THAN","800000000");
        assertThat(service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"reviewer").path("status").asText()).isEqualTo("PUBLISHED");
    }
    @Test void completeJsonWithMissingCoverageGetsOneTargetedRepair() throws Exception {
        var jdbc=database();long document=seed(jdbc,"CAMT");var calls=new AtomicInteger();
        var service=new StructuredInsightService(jdbc,(instruction,input)->{
            if(calls.incrementAndGet()==1) return output("f1");
            assertThat(instruction).contains("Publication coverage incomplete","UNDISCUSSED_CORE_FACT","SOURCE_SPECIFIC_RISK_MISSING");
            assertThat(read(input).path("requiredFactIds")).isNotEmpty();
            return completeOutput(input);
        },new ObjectMapper(),directory.toString(),evidence(jdbc));
        var draft=service.generate(document);
        assertThat(calls).hasValue(2);assertThat(draft.path("reviewFindings")).isEmpty();
        assertThat(service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test-reviewer").path("status").asText()).isEqualTo("PUBLISHED");
    }
    @Test void evidenceReferenceRepairReportsTheReasonWithoutEchoingRejectedContent() throws Exception {
        var jdbc=database();long document=seed(jdbc,"SPCX");var calls=new AtomicInteger();
        var service=new StructuredInsightService(jdbc,(instruction,input)->{
            if(calls.incrementAndGet()==1) return completeOutput(input).replace("\"e1\"","\"untrusted-evidence-id\"");
            assertThat(instruction).contains("evidence IDs must come from supplied evidence catalog").doesNotContain("untrusted-evidence-id");
            return completeOutput(input);
        },new ObjectMapper(),directory.toString(),evidence(jdbc));
        assertThat(service.generate(document).path("reviewFindings")).isEmpty();assertThat(calls).hasValue(2);
    }
    @Test void incompleteCoverageNeverCreatesAThirdModelCallOrBecomesPublic() throws Exception {
        var jdbc=database();long document=seed(jdbc,"CAMT");var calls=new AtomicInteger();
        var service=new StructuredInsightService(jdbc,(instruction,input)->{calls.incrementAndGet();return output("f1");},new ObjectMapper(),directory.toString(),evidence(jdbc));
        var draft=service.generate(document);assertThat(calls).hasValue(2);assertThat(draft.path("reviewFindings")).isNotEmpty();
        assertThatThrownBy(()->service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"reviewer")).hasMessageContaining("coverage incomplete");
        assertThat(service.generate(document).path("publicationId")).isEqualTo(draft.path("publicationId"));assertThat(calls).hasValue(2);
    }
    @Test void oneInvalidAnswerMayBeRepairedButOnlyValidatedContentIsStored() throws Exception {
        var jdbc = database(); long document = seed(jdbc,"CAMT");
        var calls = new AtomicInteger();
        var service = new StructuredInsightService(jdbc,(instruction,input) -> {
            if (calls.incrementAndGet() == 1) return output("f1").replace("보고 기간", "2027년");
            assertThat(instruction).contains("Number not grounded", "Keep useful numbers").doesNotContain("no numeric characters");
            return output("f1");
        },new ObjectMapper(),directory.toString(),evidence(jdbc));
        var draft = service.generate(document);
        assertThat(calls).hasValue(2);
        assertThat(draft.path("sections").toString()).doesNotContain("2027년");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM structured_insight",Integer.class)).isEqualTo(1);
        assertThat(service.published(draft.path("publicationId").asText())).isEmpty();
    }
    @Test void persistentInvalidOutputStopsAfterTwoCallsAndProviderErrorsAreNotRetried() throws Exception {
        var jdbc = database(); long document = seed(jdbc,"CAMT");
        var calls = new AtomicInteger();
        var invalid = new StructuredInsightService(jdbc,(a,b) -> { calls.incrementAndGet(); return output("missing"); },new ObjectMapper(),directory.toString(),evidence(jdbc));
        assertThatThrownBy(() -> invalid.generate(document)).hasMessageContaining("fact reference");
        assertThat(calls).hasValue(2);
        calls.set(0);
        var failing = new StructuredInsightService(jdbc,(a,b) -> { calls.incrementAndGet(); throw new IllegalStateException("provider unavailable"); },new ObjectMapper(),directory.toString(),evidence(jdbc));
        assertThatThrownBy(() -> failing.generate(document,true)).hasMessageContaining("provider unavailable");
        assertThat(calls).hasValue(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM structured_insight",Integer.class)).isZero();
    }

    @Test void amountsAndCalculatedGrowthAreRenderedInStoredAndPublicProse() throws Exception {
        var jdbc = database(); long document = seed(jdbc,"CAMT");
        var mapper = new ObjectMapper();
        var answer = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(output("f1"));
        answer.put("title", "{{period:f1}} 매출 변화");
        var claim = (com.fasterxml.jackson.databind.node.ObjectNode) answer.path("sections").get(0).path("claims").get(0);
        claim.put("id","numeric-growth");
        claim.put("text", "매출은 {{value:f1}}로 전년 동기 {{value:f2}} 대비 약 {{yoy:f1:f2}} 증가했습니다.");
        claim.putArray("factIds").add("f1").add("f2");
        var service = new StructuredInsightService(jdbc,(instruction,input) -> {
            assertThat(instruction).contains("numbers INLINE").doesNotContain("Do not put numeric literals");
            assertThat(instruction).contains("EVERY numeric expression","Never type digits outside catalog tokens",
                "do not omit any required numeric facts");
            assertThat(input).contains("{{yoy:f1:f2}}", "28.0%", "numberCatalog");
            var full=(com.fasterxml.jackson.databind.node.ObjectNode) mapper.valueToTree(read(completeOutput(input)));
            full.put("title",answer.path("title").asText());
            ((com.fasterxml.jackson.databind.node.ObjectNode)full.path("sections").get(0)).withArray("claims").insert(0,claim);
            return full.toString();
        },mapper,directory.toString(),evidence(jdbc));
        var draft = service.generate(document);
        assertThat(draft.path("title").asText()).isEqualTo("2026년 3분기 매출 변화");
        String expected = "매출은 1억 6,130만 달러로 전년 동기 1억 2,600만 달러 대비 약 28.0% 증가했습니다.";
        assertThat(draft.path("sections").get(0).path("claims").get(0).path("text").asText()).isEqualTo(expected);
        assertThat(draft.path("provenance").path("numberCatalog").toString()).contains("HALF_UP 1 decimal");
        var published = service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test-reviewer");
        assertThat(published.path("sections").get(0).path("claims").get(0).path("text").asText()).isEqualTo(expected);
        assertThat(published.toString()).doesNotContain("{{");
    }
    @Test void boundFormMetadataCanAppearInTitlesAndUnknownClaimsWithoutInventingFinancialFacts() throws Exception {
        var jdbc=database();long document=seed(jdbc,"SPCX");var mapper=new ObjectMapper();
        var service=new StructuredInsightService(jdbc,(instruction,input)->{
            var response=(com.fasterxml.jackson.databind.node.ObjectNode)read(completeOutput(input));
            response.put("title","{{source-form}} 실적 검토");
            ((com.fasterxml.jackson.databind.node.ObjectNode)response.path("sections").get(1).path("claims").get(0))
                .put("text","10-Q에서 명시적 수치 전망을 확인하지 못했습니다.");
            return response.toString();
        },mapper,directory.toString(),evidence(jdbc));
        var draft=service.generate(document);
        assertThat(draft.path("title").asText()).isEqualTo("10-Q 실적 검토");
        assertThat(draft.path("reviewFindings")).isEmpty();
        var published=service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test-reviewer");
        assertThat(published.path("title").asText()).isEqualTo("10-Q 실적 검토");
    }
    @Test void numericRepairGetsBoundedFieldAndNumbersWithoutCopyingRejectedSentence() throws Exception {
        var jdbc=database();long document=seed(jdbc,"CAMT");var mapper=new ObjectMapper();var calls=new AtomicInteger();
        var service=new StructuredInsightService(jdbc,(instruction,input)->{
            var result=(com.fasterxml.jackson.databind.node.ObjectNode)read(completeOutput(input));
            if(calls.incrementAndGet()==1) result.put("title","REJECTED_PRIVATE_SENTENCE 9999");
            else assertThat(instruction).contains("Unverified numeric tokens in TITLE: [9999]")
                .doesNotContain("REJECTED_PRIVATE_SENTENCE");
            return result.toString();
        },mapper,directory.toString(),evidence(jdbc));
        var draft=service.generate(document);
        assertThat(calls).hasValue(2);assertThat(draft.path("reviewFindings")).isEmpty();
        assertThat(draft.path("title").asText()).doesNotContain("REJECTED_PRIVATE_SENTENCE","9999");
    }
    @Test void mandatoryCoveragePairsEveryRequiredFactWithItsOwnPeriodAndValueTokens() throws Exception {
        var jdbc=database();long document=seed(jdbc,"SPCX");var mapper=new ObjectMapper();
        var service=new StructuredInsightService(jdbc,(instruction,input)->{
            var data=read(input);var required=new java.util.HashSet<String>();
            data.path("requiredFactIds").forEach(id->required.add(id.asText()));
            var covered=new java.util.HashSet<String>();
            for(var entry:data.path("requiredCoverage")) {
                var fact=java.util.stream.StreamSupport.stream(data.path("facts").spliterator(),false)
                    .filter(f->f.path("id").asText().equals(entry.path("factId").asText())).findFirst().orElseThrow();
                String id=fact.path("id").asText();covered.add(id);
                assertThat(entry.path("value").asText()).isEqualTo(fact.path("display").asText());
                assertThat(entry.path("periodToken").asText()).isEqualTo("{{period:"+id+"}}");
                assertThat(entry.path("valueToken").asText()).isEqualTo("{{value:"+id+"}}");
                if(fact.path("metric").asText().equals("operating_cash_flow"))
                    assertThat(entry.path("period").asText()).contains("누적");
            }
            assertThat(covered).isEqualTo(required);
            assertThat(instruction).contains("quarter AND year-to-date","not a cash-flow measure");
            return completeOutput(input);
        },mapper,directory.toString(),evidence(jdbc));
        assertThat(service.generate(document).path("reviewFindings")).isEmpty();
    }
    @Test void eightHighlightsPreserveCoreNumbersAndNinthClaimIsRejected() throws Exception {
        for(int count:List.of(8,9)) {
            var jdbc=database();long document=seed(jdbc,"CAMT");var mapper=new ObjectMapper();
            var service=new StructuredInsightService(jdbc,(instruction,input)->{
                var value=(com.fasterxml.jackson.databind.node.ObjectNode)read(completeOutput(input));
                var claims=(com.fasterxml.jackson.databind.node.ArrayNode)value.path("sections").get(0).path("claims");
                var original=claims.get(0).deepCopy();
                for(int n=1;n<count;n++)claims.add(((com.fasterxml.jackson.databind.node.ObjectNode)original.deepCopy()).put("id","extra"+n));
                return value.toString();
            },mapper,directory.toString(),evidence(jdbc));
            if(count==8) {
                var draft=service.generate(document);assertThat(draft.path("sections").get(0).path("claims")).hasSize(8);
                assertThat(draft.path("reviewFindings")).isEmpty();
                assertThat(service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test-reviewer").path("status").asText()).isEqualTo("PUBLISHED");
            } else assertThatThrownBy(()->service.generate(document)).hasMessageContaining("Invalid model section");
        }
    }

    @Test void summaryWithoutRevenueAmountIsRejectedDespiteValidFactReference() throws Exception {
        var jdbc = database(); long document = seed(jdbc,"CAMT");
        var answer = output("f1").replace("보고 기간 매출은 {{value:f1}}입니다.", "매출을 확인할 수 있습니다.");
        var service = new StructuredInsightService(jdbc,(a,b)->answer,new ObjectMapper(),directory.toString(),evidence(jdbc));
        assertThatThrownBy(() -> service.generate(document)).hasMessageContaining("revenue amount missing");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM structured_insight",Integer.class)).isZero();
    }
    private com.fasterxml.jackson.databind.JsonNode read(String value){try{return new ObjectMapper().readTree(value);}catch(Exception e){throw new IllegalStateException(e);}}

    @Test void repeatedInputReusesOneDraftAndWithdrawalHidesBodyWithoutModelCalls() throws Exception {
        var jdbc=database();long document=seed(jdbc,"CAMT");var calls=new AtomicInteger();
        var service=new StructuredInsightService(jdbc,(a,b)->{calls.incrementAndGet();return completeOutput(b);},new ObjectMapper(),directory.toString(),evidence(jdbc));
        var first=service.generate(document);var second=service.generate(document);
        String id=first.path("publicationId").asText(),hash=first.path("contentSha256").asText();
        assertThat(second.path("publicationId").asText()).isEqualTo(id);assertThat(calls).hasValue(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM structured_insight",Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM insight_generation_run",String.class)).isEqualTo("SUCCEEDED");
        assertThat(service.approve(id,hash,"test-reviewer").path("publishedAt").asText()).isNotBlank();
        var withdrawn=service.withdraw(id,hash,"비교 범위 재검토");
        assertThat(withdrawn.path("status").asText()).isEqualTo("WITHDRAWN");assertThat(withdrawn.path("sections")).isEmpty();
        assertThat(service.list("CAMT")).isEmpty();assertThat(calls).hasValue(1);
    }
    @Test void sourceAndSearchFailuresDoNotCallModelAndIncompleteContentCannotBeApproved() throws Exception {
        var jdbc=database();long document=seed(jdbc,"CAMT");var calls=new AtomicInteger();
        var unavailable=new StructuredInsightService(jdbc,(a,b)->{calls.incrementAndGet();return output("f1");},new ObjectMapper(),directory.toString(),id->{throw new IllegalStateException("OpenSearch unavailable");});
        assertThatThrownBy(()->unavailable.generate(document)).hasMessageContaining("OpenSearch unavailable");assertThat(calls).hasValue(0);
        var service=new StructuredInsightService(jdbc,(a,b)->output("f1"),new ObjectMapper(),directory.toString(),evidence(jdbc));
        var draft=service.generate(document);assertThat(draft.path("reviewFindings")).isNotEmpty();
        assertThatThrownBy(()->service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test-reviewer")).hasMessageContaining("coverage incomplete");
    }
    @Test void aSecondOperatorCannotGenerateWhileTheWriterLeaseIsHeld() throws Exception {
        var jdbc=database();long document=seed(jdbc,"CAMT");var runs=new InsightGenerationRuns(jdbc);
        var lease=runs.start("a".repeat(64),document,"snapshot-"+document,false);
        try {var service=new StructuredInsightService(jdbc,(a,b)->{throw new AssertionError("must not call model");},new ObjectMapper(),directory.toString(),evidence(jdbc));
            assertThatThrownBy(()->service.generate(document)).hasMessageContaining("Another insight generation");
        } finally {runs.failed(lease);runs.release(lease);}
    }
    @org.junit.jupiter.api.TestFactory java.util.stream.Stream<org.junit.jupiter.api.DynamicTest> fixedContentEvidenceAndFailureCases() throws Exception {
        var cases=new ObjectMapper().readTree(new ClassPathResource("insight-quality-cases.json").getInputStream());
        Path root=directory;
        return java.util.stream.StreamSupport.stream(cases.spliterator(),false).filter(c->!c.path("category").asText().equals("numeric"))
            .map(c->org.junit.jupiter.api.DynamicTest.dynamicTest("case-"+c.path("id").asInt()+"-"+c.path("split").asText(),()->{
                directory=java.nio.file.Files.createTempDirectory(root,"case-");
                try {runFixedCase(c.path("scenario").asText());} finally {directory=root;}
            }));
    }
    private void runFixedCase(String scenario) throws Exception {
        var mapper=new ObjectMapper();var facts=new FinancialFactExtractor().extract(InsightTestFilings.camt().getBytes(StandardCharsets.UTF_8),"CAMT","0001109138");
        var numbers=new InsightNumberRenderer(facts);var all=facts.stream().map(FinancialFact::id).collect(java.util.stream.Collectors.toSet());
        if(scenario.equals("yoy")){assertThat(numbers.render("{{yoy:f1:f2}}",all)).isEqualTo("28.0%");return;}
        if(scenario.equals("percentage_points")){
            var current=facts.stream().filter(f->f.metric().equals("gross_margin")&&f.basis().equals("NON_GAAP")&&f.end().getYear()==2026).findFirst().orElseThrow();
            var previous=facts.stream().filter(f->f.metric().equals("gross_margin")&&f.basis().equals("NON_GAAP")&&f.end().getYear()==2025).findFirst().orElseThrow();
            assertThat(numbers.render("{{pp:"+current.id()+":"+previous.id()+"}}",all)).isEqualTo("-0.4%p");return;
        }
        if(scenario.equals("loss_to_profit")){
            var current=facts.stream().filter(f->f.metric().equals("net_income")&&f.basis().equals("GAAP")&&f.end().getYear()==2026).findFirst().orElseThrow();
            var previous=facts.stream().filter(f->f.metric().equals("net_income")&&f.basis().equals("GAAP")&&f.end().getYear()==2025).findFirst().orElseThrow();
            assertThat(numbers.render("{{transition:"+current.id()+":"+previous.id()+"}}",all)).isEqualTo("흑자 전환");
            assertThatThrownBy(()->numbers.render("{{yoy:"+current.id()+":"+previous.id()+"}}",all)).isInstanceOf(IllegalStateException.class);return;
        }
        var jdbc=database();long document=seed(jdbc,"CAMT");var calls=new AtomicInteger();
        InsightEvidenceSource source=evidence(jdbc);
        if(scenario.equals("future_actual"))jdbc.update("UPDATE rag_document SET accepted_at=? WHERE id=?",java.time.LocalDateTime.parse("2026-09-01T00:00:00"),document);
        if(scenario.equals("wrong_issuer"))jdbc.update("UPDATE rag_document SET issuer_cik='0000000999' WHERE id=?",document);
        if(scenario.equals("wrong_url"))jdbc.update("UPDATE rag_document SET source_url='https://www.sec.gov/Archives/edgar/data/999/report.htm' WHERE id=?",document);
        if(scenario.equals("raw_tampering"))java.nio.file.Files.writeString(directory.resolve(jdbc.queryForObject("SELECT raw_storage_key FROM rag_document WHERE id=?",String.class,document)),"corrupt");
        if(scenario.equals("chunk_tampering"))jdbc.update("UPDATE rag_chunk SET section_text='corrupt' WHERE document_id=?",document);
        if(scenario.equals("search_failure"))source=id->{throw new IllegalStateException("Search unavailable");};
        if(scenario.equals("wrong_document")){
            var selected=evidence(jdbc).select(document);var e=selected.evidence().getFirst();
            source=id->new InsightEvidenceSource.Snapshot(selected.id(),selected.index(),selected.manifestSha256(),selected.asOf(),List.of(new com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence(e.chunkId(),e.documentId()+99,e.ordinal(),e.text(),e.textSha256(),e.symbol(),e.accession(),e.sourceUrl(),e.rawSha256(),e.acceptedAt(),e.fetchedAt())));
        }
        var service=new StructuredInsightService(jdbc,(instruction,input)->{
            calls.incrementAndGet();
            if(scenario.equals("provider_failure"))throw new IllegalStateException("Provider unavailable");
            String answer=completeOutput(input);
            switch(scenario){
                case "guidance_as_actual" -> answer=answer.replace("MANAGEMENT_GUIDANCE","FACT");
                case "guidance_qualifier_omitted" -> {
                    var value=(com.fasterxml.jackson.databind.node.ObjectNode)read(answer);
                    ((com.fasterxml.jackson.databind.node.ObjectNode)value.path("sections").get(1).path("claims").get(0)).put("text","회사는 연간 매출 8억 달러를 제시했습니다.");answer=value.toString();
                }
                case "revenue_omitted" -> answer=answer.replace("{{value:f1}}","");
                case "incomplete_publication" -> answer=output("f1");
                case "unknown_with_fact" -> answer=output("f1").replace("\"kind\":\"FACT\"","\"kind\":\"UNKNOWN\"");
                case "unknown_fact" -> answer=output("missing");
                case "unknown_evidence" -> answer=answer.replace("\"e1\"","\"missing\"");
                case "invalid_json" -> answer="{broken";
                case "duplicate_json_property" -> answer="{\"title\":\"duplicate\","+answer.substring(1);
                case "trailing_json" -> answer+=" {}";
                case "oversized_answer" -> answer="x".repeat(24001);
                case "pipeline_translation" -> answer=output("f1").replace("보고 기간","판매망");
            }
            return answer;
        },mapper,directory.toString(),source);
        if(scenario.equals("duplicate_generation")){
            assertThat(service.generate(document).path("publicationId")).isEqualTo(service.generate(document).path("publicationId"));assertThat(calls).hasValue(1);return;
        }
        if(scenario.equals("incomplete_publication")){
            var draft=service.generate(document);assertThatThrownBy(()->service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"test-reviewer")).hasMessageContaining("coverage incomplete");return;
        }
        assertThatThrownBy(()->service.generate(document)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM structured_insight",Integer.class)).isZero();
        if(scenario.equals("provider_failure"))assertThat(calls).hasValue(1);
        if(scenario.equals("search_failure"))assertThat(calls).hasValue(0);
    }
}
