package com.fitmeet.daily.ingestion;

import static org.assertj.core.api.Assertions.*;
import com.fitmeet.briefing.retrieval.opensearch.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;

@Tag("news-system")
class NewsSystemIntegrationTest {
    NewsRepository repo;OpenSearchHttp http;NewsSearchIndex index;QueryEmbedding embedding;
    @BeforeEach void start(){
        repo=NewsFixtures.localRepository();String endpoint=System.getenv("OPENSEARCH_TEST_URL");
        if(!Set.of("http://localhost:19200","http://127.0.0.1:19200").contains(endpoint))throw new IllegalStateException("Dedicated local search required");
        http=new OpenSearchHttp(endpoint,"","",NewsFixtures.JSON);
        // A distinct contract creates a disposable synthetic index without touching any existing generation.
        String model="synthetic-system-"+UUID.randomUUID();var base=NewsFixtures.embedding();
        embedding=new QueryEmbedding(){public String model(){return model;}public int dimensions(){return 3;}public float[] embed(String text,boolean doc){return base.embed(text,doc);}};
        index=new NewsSearchIndex(http,NewsIndexContract.of(embedding));
    }
    @AfterEach void stop(){try{http.request("DELETE","/"+index.contract().index(),null);}catch(IllegalStateException e){if(!e.getMessage().equals("OpenSearch HTTP 404"))throw e;}}
    void collect(NewsProvider.Page page,Instant now) throws Exception {
        new NewsCollectionService(repo,(a,b,c,d,e)->page,index.contract(),Clock.fixed(now,ZoneOffset.UTC),new NewsCollectionService.Config(Duration.ofHours(1),Duration.ofMinutes(30),Duration.ZERO,Duration.ofMinutes(2),Duration.ofMinutes(5),100)).collect("CAMT");
    }
    NewsEvidenceSearch search(){return new NewsEvidenceSearch(repo,index,embedding,NewsFixtures.usage());}
    @Test void realEngineRetrievalUsesLatestReadyObservedVersionAndHonorsRestriction() throws Exception {
        var first=NewsFixtures.page(1,"Synthetic revenue rose 12.5% and orders improved.",NewsFixtures.NOW.minusSeconds(100),NewsFixtures.NOW,null,"CAMT");collect(first,NewsFixtures.NOW);
        assertThat(search().search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),6,"hybrid").status()).isEqualTo("INDEXING");
        var worker=new NewsIndexWorker(repo,embedding,index,NewsFixtures.usage());assertThat(worker.processOne(Instant.now().plusSeconds(20))).isEqualTo("SUCCEEDED");
        for(String mode:List.of("bm25","vector","hybrid"))assertThat(search().search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),6,mode).evidence()).isNotEmpty();
        Instant later=NewsFixtures.NOW.plusSeconds(60);collect(NewsFixtures.page(1,"Synthetic revenue fell and risk increased.",later.minusSeconds(1),later,null,"CAMT"),later);
        assertThat(search().search("CAMT","revenue",later,NewsFixtures.NOW.minusSeconds(86400),6,"bm25").status()).isEqualTo("INDEXING");
        assertThat(search().search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),6,"bm25").evidence().getFirst().text()).contains("12.5%");
        assertThat(worker.processOne(Instant.now().plusSeconds(20))).isEqualTo("SUCCEEDED");
        var latest=search().search("CAMT","revenue",later,NewsFixtures.NOW.minusSeconds(86400),6,"hybrid");assertThat(latest.evidence().getFirst().text()).contains("fell");
        repo.restrict(latest.evidence().getFirst().articleId());assertThat(search().search("CAMT","revenue",later,NewsFixtures.NOW.minusSeconds(86400),6,"hybrid").evidence()).isEmpty();
    }
    @Test void crashAfterExternalIndexWriteReusesEmbeddingsAndIndexesIdempotently() throws Exception {
        collect(NewsFixtures.page(1,"Synthetic revenue with source evidence.",NewsFixtures.NOW.minusSeconds(1),NewsFixtures.NOW,null,"CAMT"),NewsFixtures.NOW);
        var calls=new AtomicInteger();var counted=new QueryEmbedding(){public String model(){return embedding.model();}public int dimensions(){return 3;}public float[] embed(String text,boolean doc){calls.incrementAndGet();return embedding.embed(text,doc);}};
        var old=new java.util.concurrent.atomic.AtomicReference<NewsRepository.Job>();
        var crashed=new NewsIndexWorker(repo,counted,(job,version,chunks,symbols)->{old.set(job);index.put(job,version,chunks,symbols);throw new IllegalStateException("simulated crash before DB completion");},NewsFixtures.usage(),Duration.ofMinutes(5),4,20);
        assertThat(crashed.processOne(Instant.now().plusSeconds(20))).isEqualTo("FAILED_OR_RETRY_WAIT");int paid=calls.get();assertThat(paid).isPositive();
        assertThat(search().search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),6,"bm25").status()).isEqualTo("INDEXING");
        NewsFixtures.readyToRetry(repo);assertThat(new NewsIndexWorker(repo,counted,index,NewsFixtures.usage()).processOne(Instant.now().plusSeconds(20))).isEqualTo("SUCCEEDED");assertThat(calls).hasValue(paid);
        assertThat(http.request("GET","/"+index.contract().index()+"/_count",null).path("count").asInt()).isEqualTo(1);
        var previous=old.get();var v=repo.version(previous.versionId());String original=com.fitmeet.daily.DailyStore.chunks(v.article()).getFirst();
        var chunk=repo.cached(previous,0,original,3).orElseThrow();
        assertThatThrownBy(()->index.put(previous,v,List.of(chunk),List.of("CAMT"))).hasMessage("NEWS_INDEX_PARTIAL_FAILURE");
        assertThat(repo.jdbc().queryForObject("SELECT state FROM news_index_job WHERE id=?",String.class,previous.id())).isEqualTo("SUCCEEDED");
        var evidence=search().search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),6,"bm25").evidence();assertThat(evidence).hasSize(1);
        repo.jdbc().update("UPDATE news_article_version SET source_payload='{}' WHERE id=?",evidence.getFirst().versionId());
        assertThatThrownBy(()->search().search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),6,"bm25")).isInstanceOf(IllegalStateException.class);
    }
    @Test void lateObservationAndAddedTickerLinksDoNotRewriteHistoricalSearch() throws Exception {
        var page=NewsFixtures.page(1,"Synthetic revenue related ticker update",NewsFixtures.NOW.minusSeconds(1),NewsFixtures.NOW,null,"CAMT");collect(page,NewsFixtures.NOW);
        var worker=new NewsIndexWorker(repo,embedding,index,NewsFixtures.usage());assertThat(worker.processOne(Instant.now().plusSeconds(20))).isEqualTo("SUCCEEDED");
        var from=NewsFixtures.NOW.minusSeconds(86400);
        assertThat(search().search("CAMT","revenue",NewsFixtures.NOW.minusSeconds(1),from,5,"hybrid").evidence()).isEmpty();
        var later=NewsFixtures.NOW.plusSeconds(60);
        collect(NewsFixtures.page(1,"Synthetic revenue related ticker update",NewsFixtures.NOW.minusSeconds(1),later,null,"CAMT","SPY"),later);
        assertThat(repo.jdbc().queryForObject("SELECT COUNT(*) FROM news_article_version",Integer.class)).isEqualTo(1);
        assertThat(search().search("SPY","revenue",NewsFixtures.NOW,from,5,"bm25").evidence()).isEmpty();
        assertThat(search().search("SPY","revenue",later,from,5,"hybrid").evidence()).hasSize(1);
        repo.jdbc().update("INSERT INTO news_article_symbol(article_id,symbol,first_observed_at) SELECT id,'QQQ',? FROM news_article",NewsRepository.utc(later));
        assertThat(search().search("QQQ","revenue",later,from,5,"hybrid").evidence()).isEmpty();
    }
}
