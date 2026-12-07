package com.fitmeet.briefing.insight;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.briefing.ingestion.*;
import com.fitmeet.briefing.retrieval.KeywordReadinessService;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Scheduled work ends at review. No approval, public mutation, or raw/model output in its report. */
@Component
@ConditionalOnProperty(name="app.insight.refresh",havingValue="true")
public class InsightRefreshRunner implements ApplicationRunner {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(InsightRefreshRunner.class);
    private final FilingIngestionService ingestion;
    private final IngestionProperties properties;
    private final KeywordReadinessService readiness;
    private final StructuredInsightService insights;
    private final InsightSearchSnapshots snapshots;
    private final JdbcTemplate jdbc;
    private final Environment env;
    private final ObjectMapper mapper;

    public InsightRefreshRunner(FilingIngestionService ingestion,IngestionProperties properties,
            KeywordReadinessService readiness,StructuredInsightService insights,InsightSearchSnapshots snapshots,
            JdbcTemplate jdbc,Environment env,ObjectMapper mapper) {
        this.ingestion=ingestion;this.properties=properties;this.readiness=readiness;this.insights=insights;
        this.snapshots=snapshots;this.jdbc=jdbc;this.env=env;this.mapper=mapper;
    }

    @Override public void run(ApplicationArguments args) throws Exception {
        if(!"none".equals(env.getProperty("spring.main.web-application-type"))
                || env.containsProperty("app.insight.operator.action")||env.containsProperty("app.briefing.operator.action")
                || env.getProperty("app.briefing.ingestion.run-once",Boolean.class,false)
                || env.getProperty("app.briefing.search.build",Boolean.class,false))
            throw new IllegalStateException("Run refresh separately in non-web mode");
        var issuers=properties.validatedIssuers();
        if(!issuers.stream().map(SecIssuer::symbol).sorted().toList().equals(List.of("CAMT","SPCX")))
            throw new IllegalStateException("Refresh is scoped to CAMT and SPCX");
        int saved=0;
        var report=mapper.createObjectNode().put("version",1);
        var results=report.putArray("results"); boolean failed=false;
        for(String symbol:List.of("CAMT","SPCX")) {
            var result=results.addObject().put("symbol",symbol);
            try {
                var issuer=issuers.stream().filter(value->value.symbol().equals(symbol)).findFirst().orElseThrow();
                saved+=ingestion.collect(List.of(issuer),properties.getUserAgent(),Path.of(properties.getRawDirectory()),
                    Instant.now(),90,5);
                int batch; do {batch=readiness.markPendingReady(symbol,100);} while(batch==100);
                long doc=latestResults(symbol);
                result.put("documentId",doc);
                String snapshot=snapshots.reuseOrBuild(doc,Instant.now(),90);
                result.put("snapshotId",snapshot);
                // Interrupted/failed paid runs require explicit inspection and retry, never a scheduled retry loop.
                var draft=insights.generate(doc,false,snapshot);
                result.put("publicationId",draft.path("publicationId").asText())
                    .put("contentSha256",draft.path("contentSha256").asText())
                    .put("status",draft.path("status").asText())
                    .put("findingCount",draft.path("reviewFindings").size());
            } catch(IOException | RuntimeException error) {
                failed=true;
                log.warn("INSIGHT_REFRESH_FAILURE_V1 symbol={} code={}",symbol,InsightFailureDiagnostics.code(error));
                // Do not print provider bodies, credentials, source prose or rejected model output.
                result.put("status","FAILED").put("errorType",error.getClass().getSimpleName());
            }
        }
        report.put("newDocumentVersions",saved);
        System.out.println("INSIGHT_REFRESH_V1="+report);
        if(failed) throw new IllegalStateException("Insight refresh incomplete; inspect private operator records");
    }

    long latestResults(String symbol) {
        var candidates=jdbc.query("SELECT id FROM rag_document WHERE symbol=? AND index_status='KEYWORD_READY' "
                +"AND parser_version=? AND chunk_version=? ORDER BY accepted_at DESC,id DESC LIMIT 20",
            (rs,n)->rs.getLong(1),symbol,FilingChunker.PARSER_VERSION,FilingChunker.CHUNK_VERSION);
        // Extraction/integrity errors stop this issuer; only verified filings without quarterly results are skipped.
        for(long id:candidates) if(insights.hasQuarterlyResults(id)) return id;
        throw new IllegalStateException("No supported current-parser quarterly results for "+symbol);
    }
}
