package com.fitmeet.briefing.insight;

import static org.assertj.core.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.briefing.ingestion.*;
import com.fitmeet.briefing.retrieval.*;
import com.fitmeet.briefing.retrieval.opensearch.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.env.MockEnvironment;

/** Real OpenSearch/HTTP/DB and per-document registry; synthetic vectors prove wiring, not Gemini retrieval quality. */
@Tag("opensearch")
class InsightSnapshotIntegrationTest {
    @TempDir Path directory;
    @Test void twoIssuersUseSeparateFrozenGenerationsAndFixedQrelsCompareAllModes() throws Exception {
        String endpoint=System.getenv("OPENSEARCH_TEST_URL");assertThat(endpoint).isNotBlank();
        var mapper=new ObjectMapper();var http=new OpenSearchHttp(endpoint,"","",mapper);
        var ds=new DriverManagerDataSource("jdbc:h2:mem:snapshots-"+UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1","sa","");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V3__rag_source_documents.sql"),new ClassPathResource("db/migration/V5__structured_insights.sql"),new ClassPathResource("db/migration/V6__insight_generation_snapshots.sql")).execute(ds);
        var jdbc=new JdbcTemplate(ds);var env=new MockEnvironment();
        var embeddedDocuments=new java.util.concurrent.atomic.AtomicInteger();
        QueryEmbedding embedding=new QueryEmbedding(){public String model(){return "synthetic-snapshot-test";}public int dimensions(){return 3;}public float[] embed(String t,boolean document){if(document)embeddedDocuments.incrementAndGet();return t.toLowerCase().contains("risk")?new float[]{0,1,0}:new float[]{1,0,0};}};
        var snapshots=new InsightSearchSnapshots(jdbc,env,mapper){
            @Override OpenSearchEvidenceSearch search(String index,String mode){return new OpenSearchEvidenceSearch(http,new EligibleEvidenceStore(jdbc),embedding,index,mode,50);}
            @Override com.fasterxml.jackson.databind.JsonNode metadata(String index){return http.request("GET","/"+index+"/_mapping",null).path(index).path("mappings").path("_meta");}
        };
        var indexes=new ArrayList<String>();
        try {
            for(String symbol:List.of("CAMT","SPCX")) {
                var issuer=new SecIssuer(symbol,symbol.equals("CAMT")?"0001109138":"0001181412",Set.of("10-Q"));
                byte[] raw=((symbol.equals("CAMT")?InsightTestFilings.camt():InsightTestFilings.spcx())
                    +"<h2>Forward-Looking Expectations</h2><p>Known and unknown risks and uncertainties may cause actual results to differ materially. Middle East hostilities and disruption around the Strait of Hormuz affect shipment and supply chain. Export restrictions and foreign exchange fluctuations remain risks.</p>").getBytes(StandardCharsets.UTF_8);
                new FilingDocumentRepository(jdbc).save(new SecFiling(issuer,"0001181412-26-000001","10-Q",Instant.parse("2026-11-04T12:00:00Z"),"report.htm"),Instant.parse("2026-12-03T00:00:00Z"),new RawFilingStore().save(directory,raw),FilingChunker.chunks(raw));
                new KeywordReadinessService(jdbc).markPendingReady(100);
                long document=jdbc.queryForObject("SELECT MAX(id) FROM rag_document",Long.class);
                String id=snapshots.build(document,Instant.parse("2026-12-04T00:00:00Z"),365);env.setProperty("app.insight.operator.snapshot-id",id);
                assertThat(snapshots.reuseOrBuild(document,Instant.parse("2026-12-04T01:00:00Z"),365)).isEqualTo(id);
                String index=jdbc.queryForObject("SELECT index_name FROM insight_search_snapshot WHERE id=?",String.class,id);indexes.add(index);
                var selected=snapshots.select(document);assertThat(selected.evidence()).isNotEmpty().allMatch(e->e.symbol().equals(symbol)&&e.documentId()==document);
                assertThat(selected.evidence()).anyMatch(e->e.text().contains("Strait of Hormuz"))
                    .noneMatch(e->e.text().equals("Forward-Looking Expectations"));
                assertThat(snapshots.select(document,id).id()).isEqualTo(id);
                long relevant=selected.evidence().getFirst().chunkId();
                var cases=mapper.createArrayNode();var q=cases.addObject().put("id","synthetic-risk").put("query","risk business").put("split","wiring-only").put("k",6);q.putObject("relevance").put(Long.toString(relevant),1);
                var metrics=snapshots.evaluate(document,cases);assertThat(metrics.path("scores")).hasSize(3);
                assertThat(metrics.path("scores").findValuesAsText("mode")).containsExactly("bm25","vector","hybrid");
                long foreign=document==1?2:1;
                assertThatThrownBy(()->snapshots.select(foreign)).hasMessageContaining("No registered snapshot");
                int before=embeddedDocuments.get();
                for(int revision=1;revision<=2;revision++) {
                    byte[] updated=(new String(raw,StandardCharsets.UTF_8)+"\n"
                        +(revision==2?"<p>Additional new risk: a newly disclosed supplier interruption affects future deliveries.</p>":"")).getBytes(StandardCharsets.UTF_8);
                    var stored=new RawFilingStore().save(directory,updated);
                    new FilingDocumentRepository(jdbc).save(new SecFiling(issuer,"0001181412-26-000001","10-Q",Instant.parse("2026-11-04T12:00:00Z"),"report.htm"),Instant.parse("2026-12-03T00:0"+revision+":00Z"),stored,FilingChunker.chunks(updated));
                    new KeywordReadinessService(jdbc).markPendingReady(100);
                    long changed=jdbc.queryForObject("SELECT MAX(id) FROM rag_document",Long.class);
                    String next=snapshots.build(changed,Instant.parse("2026-12-04T00:00:00Z"),365);
                    indexes.add(jdbc.queryForObject("SELECT index_name FROM insight_search_snapshot WHERE id=?",String.class,next));
                    assertThat(embeddedDocuments).hasValue(before+(revision==2?1:0));
                    assertThat(snapshots.select(changed,next).evidence()).isNotEmpty()
                        .allMatch(e->e.documentId()==changed&&e.rawSha256().equals(stored.sha256()));
                }
            }
            assertThat(indexes).doesNotHaveDuplicates();
        } finally {for(String index:indexes) http.request("DELETE","/"+index,null);}
    }
}
