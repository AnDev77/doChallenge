package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import com.fitmeet.daily.ingestion.*;
import com.fitmeet.briefing.retrieval.opensearch.*;
import java.time.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.*;

@Tag("news-system")
class IncrementalDailyBriefingIntegrationTest {
    @TempDir Path directory;
    NewsRepository repo;DailyStore store;NewsSearchIndex index;OpenSearchHttp http;
    IncrementalDailyEvidenceSource source;NewsIndexWorker worker;String input;DailyUsagePolicy usage;
    @BeforeEach void setup() throws Exception {
        var base=NewsFixtures.localRepository();usage=DailyTestFixture.usage();repo=new NewsRepository(base.jdbc(),NewsFixtures.JSON,usage);
        for(String table:List.of("daily_news_evidence_snapshot","daily_briefing","daily_generation_run","daily_capture_observation","daily_search_snapshot","daily_snapshot_news","market_bar","daily_input_snapshot"))repo.jdbc().update("DELETE FROM "+table);
        repo.jdbc().update("UPDATE daily_generation_lock SET owner=NULL,leased_until=NULL WHERE id=1");
        store=new DailyStore(repo.jdbc(),NewsFixtures.JSON,usage);input=DailyTestFixture.seed(store,directory);
        var baseEmbedding=NewsFixtures.embedding();String name="synthetic-daily-"+UUID.randomUUID();
        QueryEmbedding embedding=new QueryEmbedding(){public String model(){return name;}public int dimensions(){return 3;}public float[] embed(String text,boolean document){return baseEmbedding.embed(text,document);}};
        http=new OpenSearchHttp(System.getenv("OPENSEARCH_TEST_URL"),"","",NewsFixtures.JSON);index=new NewsSearchIndex(http,NewsIndexContract.of(embedding));
        var env=new StandardEnvironment();env.getPropertySources().addFirst(new MapPropertySource("local",Map.of("app.daily.news-source","incremental","app.news.enabled",true)));
        var legacy=new OpenSearchDailyEvidenceSource(store,env,usage,null){@Override void addFilingBackground(DailyStore.Snapshot s,Map<String,Item> items){}};
        source=new IncrementalDailyEvidenceSource(store,repo,usage,legacy,()->new NewsEvidenceSearch(repo,index,embedding,usage),env);
        worker=new NewsIndexWorker(repo,embedding,index,usage);
        collect("Revenue increased 12.5% after a company update. Customers delayed some orders.",DailyTestFixture.NOW.minusSeconds(120));
    }
    @AfterEach void cleanup(){if(index!=null)try{http.request("DELETE","/"+index.contract().index(),null);}catch(IllegalStateException e){if(!e.getMessage().equals("OpenSearch HTTP 404"))throw e;}}
    void collect(String body,Instant observed) throws Exception {
        collect(123,body,observed);
    }
    void collect(int articleId,String body,Instant observed) throws Exception {
        var raw=NewsFixtures.JSON.createObjectNode();var a=raw.putArray("news").addObject().put("id",articleId).put("source","fixture-publisher").put("url","https://example.com/synthetic-article")
            .put("headline","Synthetic company update").put("summary",body).put("content",body).put("created_at","2026-10-29T15:00:00Z").put("updated_at",observed.minusSeconds(1).toString());a.putArray("symbols").add("CAMT");
        var page=AlpacaNewsProvider.decode(NewsFixtures.JSON.writeValueAsBytes(raw),observed);
        var config=new NewsCollectionService.Config(Duration.ofDays(2),Duration.ofMinutes(30),Duration.ZERO,Duration.ofMinutes(2),Duration.ofMinutes(5),100);
        new NewsCollectionService(repo,(s,f,t,c,d)->page,index.contract(),Clock.fixed(observed,ZoneOffset.UTC),config).collect("CAMT");
    }
    DailyBriefingService service(AtomicInteger calls){return new DailyBriefingService(store,(s,data)->{calls.incrementAndGet();return DailyTestFixture.output(data);},source,usage,"fixture-model",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));}
    @Test void readyIncrementalNewsCreatesNumericDraftAndApprovedPublicResultWithoutRepeatedModelCalls() throws Exception {
        var calls=new AtomicInteger();var service=service(calls);
        assertThatThrownBy(()->service.generate(input,false)).hasMessage("DAILY_NEWS_INDEXING");assertThat(calls).hasValue(0);
        assertThat(worker.processOne(Instant.now().plusSeconds(30))).isEqualTo("SUCCEEDED");
        var draft=service.generate(input,false);String id=draft.path("publicationId").asText(),hash=draft.path("contentSha256").asText();
        assertThat(draft.path("payload").path("sections").toString()).contains("12.5%","10%","발주 지연");
        assertThat(draft.path("payload").path("provenance").path("searchIndex").asText()).isEqualTo(index.contract().index());
        assertThat(service.generate(input,false).path("publicationId").asText()).isEqualTo(id);assertThat(calls).hasValue(1);
        service.approve(id,hash,"local-test-reviewer");assertThat(service.latest("CAMT",null).path("status").asText()).isEqualTo("READY");
        assertThat(repo.jdbc().queryForObject("SELECT COUNT(*) FROM daily_news_evidence_snapshot",Integer.class)).isEqualTo(1);
        long article=repo.jdbc().queryForObject("SELECT id FROM news_article",Long.class);repo.restrict(article);
        assertThatThrownBy(()->service.published(id)).hasMessage("NEWS_SOURCE_RESTRICTED");assertThat(calls).hasValue(1);
    }
    @Test void newlyObservedCorrectionBlocksOldApprovalAndMarksPreviouslyApprovedRevisionStale() throws Exception {
        assertThat(worker.processOne(Instant.now().plusSeconds(30))).isEqualTo("SUCCEEDED");
        var service=service(new AtomicInteger());var first=service.generate(input,false);String id=first.path("publicationId").asText(),hash=first.path("contentSha256").asText();
        service.approve(id,hash,"local-test-reviewer");
        collect("Revenue increased 13.5% after a correction. Customers delayed some orders.",DailyTestFixture.NOW.plusSeconds(60));
        assertThat(service.latest("CAMT",null).path("status").asText()).isEqualTo("STALE");
        assertThat(service.published(id).orElseThrow().path("payload").path("sections").toString()).contains("12.5%").doesNotContain("13.5%");
        assertThatThrownBy(()->service.generate(input,false)).hasMessage("DAILY_NEWS_CORRECTED_CAPTURE_REQUIRED");
    }
    @Test void tamperedFrozenSelectionIsRejectedWithoutSearchOrModelCalls() throws Exception {
        assertThat(worker.processOne(Instant.now().plusSeconds(30))).isEqualTo("SUCCEEDED");
        var selected=source.select(store.load(input));repo.jdbc().update("UPDATE daily_news_evidence_snapshot SET payload='{}' WHERE manifest_sha256=?",selected.manifestSha256());
        assertThatThrownBy(()->source.validate(selected.index(),selected.manifestSha256())).hasMessage("DAILY_NEWS_SNAPSHOT_CHANGED");
    }
    @Test void negativeObservedReturnIsPreservedAndExplanationCannotBeOmitted() throws Exception {
        assertThat(worker.processOne(Instant.now().plusSeconds(30))).isEqualTo("SUCCEEDED");
        String down=store.importCapture(directory,DailyTestFixture.save(directory,"90","2026-10-29T15:00:00Z",false,false).manifestSha256());
        var calls=new AtomicInteger();var service=new DailyBriefingService(store,(s,data)->{
            calls.incrementAndGet();assertThat(data).contains("\"observedDirection\":\"DOWN\"");
            return DailyTestFixture.output(data).replace("올랐고","내렸고");
        },source,usage,"fixture-model",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));
        var draft=service.generate(down,false);assertThat(draft.path("payload").path("sections").get(1).toString()).contains("-10%","내렸고");
        var omission=new DailyBriefingService(store,(s,data)->{
            try {var out=NewsFixtures.JSON.readTree(DailyTestFixture.output(data));((com.fasterxml.jackson.databind.node.ObjectNode)out.path("sections").get(1)).putArray("claims");return out.toString();}
            catch(Exception e){throw new IllegalStateException(e);}
        },source,usage,"fixture-omission",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));
        assertThatThrownBy(()->omission.generate(down,false)).hasMessage("Observed price explanation missing");
    }
    @Test void correctionBeforeApprovalBlocksPublication() throws Exception {
        assertThat(worker.processOne(Instant.now().plusSeconds(30))).isEqualTo("SUCCEEDED");
        var service=service(new AtomicInteger());var draft=service.generate(input,false);
        collect("Revenue increased 13.5% after a correction. Customers delayed some orders.",DailyTestFixture.NOW.plusSeconds(60));
        assertThatThrownBy(()->service.approve(draft.path("publicationId").asText(),draft.path("contentSha256").asText(),"local-reviewer")).hasMessage("Daily evidence changed before approval");
        assertThat(service.published(draft.path("publicationId").asText())).isEmpty();
    }
    @Test void readyEvidenceWithOtherPendingArticlesIsPartialRatherThanComplete() throws Exception {
        assertThat(worker.processOne(Instant.now().plusSeconds(30))).isEqualTo("SUCCEEDED");
        collect(124,"Other synthetic news awaits indexing.",DailyTestFixture.NOW.minusSeconds(60));
        var draft=service(new AtomicInteger()).generate(input,false);
        assertThat(draft.path("payload").path("dataStatus").asText()).isEqualTo("PARTIAL");
        assertThat(draft.path("payload").path("sections").get(1).toString()).contains("10%");
    }
    @Test void restrictionWhileModelRunsPreventsSavingTheGeneratedPublication() throws Exception {
        assertThat(worker.processOne(Instant.now().plusSeconds(30))).isEqualTo("SUCCEEDED");
        long article=repo.jdbc().queryForObject("SELECT id FROM news_article",Long.class);
        var service=new DailyBriefingService(store,(s,data)->{repo.restrict(article);return DailyTestFixture.output(data);},source,usage,"fixture-model",Clock.fixed(DailyTestFixture.NOW,ZoneOffset.UTC));
        assertThatThrownBy(()->service.generate(input,false)).hasMessage("NEWS_SOURCE_RESTRICTED");
        assertThat(repo.jdbc().queryForObject("SELECT COUNT(*) FROM daily_briefing",Integer.class)).isZero();
    }
}
