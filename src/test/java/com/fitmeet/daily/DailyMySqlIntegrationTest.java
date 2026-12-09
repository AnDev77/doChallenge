package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** This database belongs solely to deploy/local/compose.yaml; never accepts arbitrary DB hosts or names. */
@Tag("mysql")
class DailyMySqlIntegrationTest {
    @TempDir Path directory;
    private DailyStore store;
    @BeforeEach void isolatedDatabase() {
        String url=System.getenv("MYSQL_TEST_URL");
        if(url==null || !url.equals("jdbc:mysql://127.0.0.1:13306/shockgraph_local_verify?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"))
            throw new IllegalStateException("MYSQL_TEST_URL must target the dedicated loopback local verification database");
        var ds=new DriverManagerDataSource(url,"sg_local_verify","local-test-only");
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        var jdbc=new JdbcTemplate(ds);
        assertThat(jdbc.queryForObject("SELECT DATABASE()",String.class)).isEqualTo("shockgraph_local_verify");
        assertThat(jdbc.queryForObject("SELECT VERSION()",String.class)).startsWith("8.");
        // Only synthetic rows in our dedicated local database; no source/production schema deletion.
        for(String table:List.of("daily_generation_run","daily_briefing","daily_search_snapshot","daily_snapshot_news",
                "news_chunk","news_document","market_bar","daily_capture_observation","daily_input_snapshot"))jdbc.update("DELETE FROM "+table);
        jdbc.update("UPDATE daily_generation_lock SET owner=NULL,leased_until=NULL WHERE id=1");
        store=new DailyStore(jdbc,NewsCaptureMain.JSON,DailyTestFixture.usage());
    }
    @Test void actualMysqlPersistsAndReusesVerifiedGenerationAndHashApproval() throws Exception {
        String input=DailyTestFixture.seed(store,directory);
        var service=new DailyBriefingService(store,(a,b)->DailyTestFixture.output(b),DailyTestFixture.evidence(store),DailyTestFixture.usage(),"synthetic-mysql-model",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));
        var draft=service.generate(input,false);String id=draft.path("publicationId").asText(),hash=draft.path("contentSha256").asText();
        assertThat(service.published(id)).isEmpty();service.approve(id,hash,"synthetic-mysql-reviewer");
        assertThat(service.latest("CAMT",null).path("status").asText()).isEqualTo("READY");
        assertThat(service.published(id).orElseThrow().path("payload").path("market").path("returnPct").decimalValue()).isEqualByComparingTo("10");
        assertThat(service.generate(input,false).path("publicationId").asText()).isEqualTo(id);
        service.withdraw(id,hash,"Synthetic local correction");assertThat(service.published(id)).isEmpty();
    }
    @Test void failedChunkWriteRollsBackInputBarsArticleAndObservationTogether() throws Exception {
        var saved=DailyTestFixture.save(directory,"110","2026-10-29T15:00:00Z",false,false);
        store.jdbc.execute("ALTER TABLE news_chunk ADD CONSTRAINT sg_verify_reject_chunk CHECK (ordinal_no < 0)");
        try {
            assertThatThrownBy(()->store.importCapture(directory,saved.manifestSha256())).isInstanceOf(org.springframework.dao.DataAccessException.class);
            for(String table:List.of("daily_input_snapshot","market_bar","news_document","news_chunk","daily_capture_observation"))
                assertThat(store.jdbc.queryForObject("SELECT COUNT(*) FROM "+table,Integer.class)).isZero();
        }finally {store.jdbc.execute("ALTER TABLE news_chunk DROP CHECK sg_verify_reject_chunk");}
        assertThat(store.importCapture(directory,saved.manifestSha256())).matches("[a-f0-9]{64}");
    }
    @Test void simultaneousImportsResolveToOneImmutableInputWithoutDuplicates() throws Exception {
        var saved=DailyTestFixture.save(directory,"110","2026-10-29T15:00:00Z",false,false);
        var start=new CountDownLatch(1);
        try(var workers=Executors.newVirtualThreadPerTaskExecutor()){
            var calls=new ArrayList<Future<String>>();
            for(int n=0;n<4;n++)calls.add(workers.submit(()->{start.await();return store.importCapture(directory,saved.manifestSha256());}));
            start.countDown();var hashes=new HashSet<String>();for(var call:calls)hashes.add(call.get(30,TimeUnit.SECONDS));
            assertThat(hashes).hasSize(1);
        }
        for(String table:List.of("daily_input_snapshot","news_document","daily_capture_observation"))
            assertThat(store.jdbc.queryForObject("SELECT COUNT(*) FROM "+table,Integer.class)).isEqualTo(1);
        assertThat(store.jdbc.queryForObject("SELECT COUNT(*) FROM market_bar",Integer.class)).isEqualTo(21);
    }
}
