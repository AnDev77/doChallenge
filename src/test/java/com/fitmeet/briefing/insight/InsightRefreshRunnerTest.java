package com.fitmeet.briefing.insight;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.briefing.ingestion.*;
import com.fitmeet.briefing.retrieval.KeywordReadinessService;
import java.io.IOException;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;

class InsightRefreshRunnerTest {
    final FilingIngestionService ingestion=mock(FilingIngestionService.class);
    final KeywordReadinessService readiness=mock(KeywordReadinessService.class);
    final StructuredInsightService insights=mock(StructuredInsightService.class);
    final InsightSearchSnapshots snapshots=mock(InsightSearchSnapshots.class);
    final IngestionProperties properties=new IngestionProperties();
    final MockEnvironment env=new MockEnvironment().withProperty("spring.main.web-application-type","none");
    final ObjectMapper mapper=new ObjectMapper();
    JdbcTemplate jdbc; InsightRefreshRunner runner;
    @BeforeEach void setup() {
        properties.setIssuers(List.of(new SecIssuer("CAMT","0001109138",Set.of("6-K")),new SecIssuer("SPCX","0001181412",Set.of("10-Q"))));
        jdbc=new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:"+UUID.randomUUID()+";DB_CLOSE_DELAY=-1","sa",""));
        jdbc.execute("CREATE TABLE rag_document(id BIGINT,symbol VARCHAR,accepted_at TIMESTAMP,index_status VARCHAR,parser_version VARCHAR,chunk_version VARCHAR)");
        row(2,"CAMT","2026-11-04");row(3,"CAMT","2026-11-05");row(7,"SPCX","2026-10-22");
        runner=new InsightRefreshRunner(ingestion,properties,readiness,insights,snapshots,jdbc,env,mapper);
    }
    void row(long id,String symbol,String date) {jdbc.update("INSERT INTO rag_document VALUES(?,?,?,'KEYWORD_READY','jsoup-2','context-blocks-2')",id,symbol,date+" 00:00:00");}
    @Test void skipsOnlyVerifiedNonResultsAndSelectsLatestResults() {
        when(insights.hasQuarterlyResults(2)).thenReturn(true);
        assertEquals(2,runner.latestResults("CAMT"));
        verify(insights).hasQuarterlyResults(3);
    }
    @Test void doesNotHideCorruptNewerSourceBehindOlderResults() {
        when(insights.hasQuarterlyResults(3)).thenThrow(new IllegalStateException("raw hash mismatch"));
        assertThrows(IllegalStateException.class,()->runner.latestResults("CAMT"));
        verify(insights,never()).hasQuarterlyResults(2);
    }
    @Test void reusesSnapshotsAndLeavesBothDraftsInReviewWithoutApproving() throws Exception {
        for(long doc:List.of(3L,7L)) {
            when(insights.hasQuarterlyResults(doc)).thenReturn(true);
            when(snapshots.reuseOrBuild(eq(doc),any(Instant.class),eq(90))).thenReturn("snapshot-"+doc);
            when(insights.generate(doc,false,"snapshot-"+doc)).thenReturn(mapper.createObjectNode().put("publicationId","draft-"+doc).put("contentSha256","a".repeat(64)).put("status","REVIEW"));
        }
        runner.run(new DefaultApplicationArguments());
        verify(insights,never()).approve(anyString(),anyString(),anyString());
        verify(insights).generate(3,false,"snapshot-3");verify(insights).generate(7,false,"snapshot-7");
    }
    @Test void oneIssuerFailureDoesNotPreventOtherIssuerAndDoesNotRetryPaidFailure() {
        when(insights.hasQuarterlyResults(3)).thenThrow(new IllegalStateException("failure"));
        when(insights.hasQuarterlyResults(7)).thenReturn(true);
        when(snapshots.reuseOrBuild(eq(7L),any(),eq(90))).thenReturn("s7");
        when(insights.generate(7,false,"s7")).thenReturn(mapper.createObjectNode().put("status","REVIEW"));
        assertThrows(IllegalStateException.class,()->runner.run(new DefaultApplicationArguments()));
        verify(insights).generate(7,false,"s7");
    }
    @Test void webModeAndConflictingOperatorsCannotStartRefresh() {
        env.setProperty("app.insight.operator.action","approve");
        assertThrows(IllegalStateException.class,()->runner.run(new DefaultApplicationArguments()));
        verifyNoInteractions(ingestion,snapshots);
    }

    @Test void collectionFailureDoesNotPreventOtherIssuerOrUseStaleDrafts() throws Exception {
        when(ingestion.collect(eq(List.of(properties.getIssuers().getFirst())),anyString(),any(),any(),eq(90),eq(5)))
            .thenThrow(new IOException("private SEC response"));
        when(insights.hasQuarterlyResults(7)).thenReturn(true);
        when(snapshots.reuseOrBuild(eq(7L),any(),eq(90))).thenReturn("s7");
        when(insights.generate(7,false,"s7")).thenReturn(mapper.createObjectNode().put("status","REVIEW"));

        assertThrows(IllegalStateException.class,()->runner.run(new DefaultApplicationArguments()));

        verify(ingestion).collect(eq(List.of(properties.getIssuers().get(1))),anyString(),any(),any(),eq(90),eq(5));
        verify(insights,never()).hasQuarterlyResults(3);
        verify(insights).generate(7,false,"s7");
        verify(readiness,never()).markPendingReady("CAMT",100);
        verify(readiness).markPendingReady("SPCX",100);
    }

    @Test void readinessFailureIsScopedAndDoesNotPreventOtherIssuer() throws Exception {
        when(readiness.markPendingReady("CAMT",100)).thenThrow(new IllegalStateException("corrupt chunk"));
        when(insights.hasQuarterlyResults(7)).thenReturn(true);
        when(snapshots.reuseOrBuild(eq(7L),any(),eq(90))).thenReturn("s7");
        when(insights.generate(7,false,"s7")).thenReturn(mapper.createObjectNode().put("status","REVIEW"));

        assertThrows(IllegalStateException.class,()->runner.run(new DefaultApplicationArguments()));

        verify(insights,never()).hasQuarterlyResults(3);
        verify(insights).generate(7,false,"s7");
        verify(readiness,never()).markPendingReady(100);
    }

    @Test void interruptionStopsRefreshInsteadOfStartingAnotherPaidRun() throws Exception {
        when(ingestion.collect(anyList(),anyString(),any(),any(),eq(90),eq(5)))
            .thenThrow(new InterruptedException("cancelled"));
        assertThrows(InterruptedException.class,()->runner.run(new DefaultApplicationArguments()));
        verify(ingestion,times(1)).collect(anyList(),anyString(),any(),any(),eq(90),eq(5));
        verifyNoInteractions(readiness,insights,snapshots);
    }
}
