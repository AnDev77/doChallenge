package com.fitmeet.daily.ingestion;

import static org.assertj.core.api.Assertions.*;
import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;

@Tag("mysql")
class NewsIngestionMySqlTest {
    NewsRepository repo;
    NewsIndexContract contract=NewsIndexContract.of(NewsFixtures.embedding());
    @BeforeEach void start(){repo=NewsFixtures.localRepository();}
    int count(String table){return repo.jdbc().queryForObject("SELECT COUNT(*) FROM "+table,Integer.class);}
    @Test void fourthPageFailureKeepsCommittedPagesAndCheckpointThenRetryIsIdempotent() throws Exception {
        var pages=new ArrayList<NewsProvider.Page>();for(int i=1;i<=4;i++)pages.add(NewsFixtures.page(i,"Synthetic revenue update",NewsFixtures.NOW.minusSeconds(1800),NewsFixtures.NOW,i==4?null:"token-"+i,"CAMT"));
        var calls=new AtomicInteger();
        assertThatThrownBy(()->NewsFixtures.service(repo,(a,b,c,d,e)->{int n=calls.getAndIncrement();if(n==3)throw new IOException("SYNTHETIC_TIMEOUT");return pages.get(n);},NewsFixtures.NOW).collect("CAMT")).hasMessage("SYNTHETIC_TIMEOUT");
        assertThat(count("news_article_version")).isEqualTo(3);assertThat(count("news_index_job")).isEqualTo(3);
        assertThat(repo.jdbc().queryForObject("SELECT upper_bound FROM news_collection_checkpoint",LocalDateTime.class)).isEqualTo(NewsRepository.utc(NewsFixtures.NOW.minusSeconds(3600)));
        calls.set(0);var result=NewsFixtures.service(repo,(a,b,c,d,e)->pages.get(calls.getAndIncrement()),NewsFixtures.NOW).collect("CAMT");
        assertThat(result.pages()).isEqualTo(4);assertThat(result.newVersions()).isEqualTo(1);assertThat(count("news_article_version")).isEqualTo(4);assertThat(count("news_index_job")).isEqualTo(4);
        assertThat(repo.jdbc().queryForObject("SELECT revision FROM news_collection_checkpoint",Integer.class)).isEqualTo(1);
    }
    @Test void emptyPageWithCursorContinuesAndRepeatedCursorNeverAdvancesCheckpoint() throws Exception {
        var empty=NewsFixtures.page(-1,"",NewsFixtures.NOW,NewsFixtures.NOW,"next");var news=NewsFixtures.page(1,"Synthetic empty-page follow-up",NewsFixtures.NOW.minusSeconds(1),NewsFixtures.NOW,null,"CAMT");var calls=new AtomicInteger();
        assertThat(NewsFixtures.service(repo,(a,b,c,d,e)->calls.getAndIncrement()==0?empty:news,NewsFixtures.NOW).collect("CAMT").pages()).isEqualTo(2);
        var repeat=NewsFixtures.page(-1,"",NewsFixtures.NOW,NewsFixtures.NOW,"loop");
        assertThatThrownBy(()->NewsFixtures.service(repo,(a,b,c,d,e)->repeat,NewsFixtures.NOW.plusSeconds(10)).collect("CAMT")).hasMessage("NEWS_REPEATED_CURSOR");
        assertThat(repo.jdbc().queryForObject("SELECT revision FROM news_collection_checkpoint",Integer.class)).isEqualTo(1);
    }
    @Test void articleAndJobRegistrationAreOneTransaction() throws Exception {
        var page=NewsFixtures.page(1,"Synthetic rollback",NewsFixtures.NOW.minusSeconds(1),NewsFixtures.NOW,null,"CAMT");
        repo.jdbc().execute("ALTER TABLE news_index_job ADD CONSTRAINT sg_local_reject_job CHECK (version_id<0)");
        try {assertThatThrownBy(()->NewsFixtures.service(repo,(a,b,c,d,e)->page,NewsFixtures.NOW).collect("CAMT")).isInstanceOf(org.springframework.dao.DataAccessException.class);
            for(String table:List.of("news_article","news_article_version","news_ingest_page","news_article_symbol","news_index_job"))assertThat(count(table)).isZero();}
        finally {repo.jdbc().execute("ALTER TABLE news_index_job DROP CHECK sg_local_reject_job");}
    }
    @Test void reclaimedCollectionLeaseRejectsStaleWritesAndLateRelease() throws Exception {
        var old=repo.acquire("CAMT",NewsFixtures.NOW.minusSeconds(3600),Duration.ofMinutes(5)).orElseThrow();
        repo.jdbc().update("UPDATE news_collection_checkpoint SET lease_until=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND");repo.jdbc().update("UPDATE news_provider_budget SET lease_until=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND");
        var fresh=repo.acquire("CAMT",NewsFixtures.NOW,Duration.ofMinutes(5)).orElseThrow();assertThat(fresh.fence()).isGreaterThan(old.fence());
        assertThatThrownBy(()->repo.finish(old,NewsFixtures.NOW,true)).hasMessage("NEWS_COLLECTION_OWNERSHIP_LOST");
        repo.release(old,"OLD_OWNER",null);repo.requireOwned(fresh);repo.finish(fresh,NewsFixtures.NOW,true);repo.release(fresh,null,null);
    }
    @Test void providerLeaseSerializesCollectorsEvenForDifferentSymbols() throws Exception {
        try(var threads=Executors.newVirtualThreadPerTaskExecutor()){
            var start=new CountDownLatch(1);var calls=new ArrayList<Future<Optional<NewsRepository.Lease>>>();
            for(String symbol:List.of("CAMT","SPY","QQQ","AVGO"))calls.add(threads.submit(()->{start.await();return repo.acquire(symbol,NewsFixtures.NOW.minusSeconds(3600),Duration.ofMinutes(5));}));
            start.countDown();var leases=new ArrayList<NewsRepository.Lease>();for(var call:calls)call.get(20,TimeUnit.SECONDS).ifPresent(leases::add);assertThat(leases).hasSize(1);repo.release(leases.getFirst(),null,null);
        }
    }
    @Test void concurrentClaimsAndExpiredOwnerCannotOverwriteRecoveredJob() throws Exception {
        NewsFixtures.seed(repo,1,"Synthetic revenue");NewsFixtures.seed(repo,2,"Synthetic risks");
        var claims=new ArrayList<NewsRepository.Job>();
        try(var threads=Executors.newVirtualThreadPerTaskExecutor()){
            var calls=new ArrayList<Future<Optional<NewsRepository.Job>>>();for(int i=0;i<4;i++)calls.add(threads.submit(()->repo.claim(contract,Duration.ofMinutes(5),4)));
            for(var call:calls)call.get(20,TimeUnit.SECONDS).ifPresent(claims::add);
        }
        assertThat(claims).hasSize(2);assertThat(claims.stream().map(NewsRepository.Job::id).distinct()).hasSize(2);
        var old=claims.getFirst();repo.jdbc().update("UPDATE news_index_job SET lease_until=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE id=?",old.id());var recovered=repo.claim(contract,Duration.ofMinutes(5),4).orElseThrow();
        assertThat(recovered.fence()).isGreaterThan(old.fence());assertThatThrownBy(()->repo.complete(old)).hasMessage("NEWS_INDEX_OWNERSHIP_LOST");repo.fail(old,"OLD_OWNER",false,4);repo.owned(recovered);
    }
    @Test void embeddingFailureKeepsArticleAndBecomesRetryWaitWithoutPublicResult() throws Exception {
        NewsFixtures.seed(repo,1,"Synthetic revenue update");
        var bad=new com.fitmeet.briefing.retrieval.opensearch.QueryEmbedding(){public String model(){return NewsFixtures.embedding().model();}public int dimensions(){return 3;}public float[] embed(String text,boolean document){throw new IllegalStateException("simulated external failure");}};
        var worker=new NewsIndexWorker(repo,bad,(a,b,c,d)->{throw new AssertionError();},NewsFixtures.usage(),Duration.ofMinutes(5),4,20);
        assertThat(worker.processOne(Instant.now().plusSeconds(10))).isEqualTo("FAILED_OR_RETRY_WAIT");assertThat(count("news_article_version")).isEqualTo(1);
        assertThat(repo.jdbc().queryForObject("SELECT state FROM news_index_job",String.class)).isEqualTo("RETRY_WAIT");
    }
    @Test void requeueKeepsMonotonicExternalFenceAndDailyBudget() throws Exception {
        NewsFixtures.seed(repo,1,"Synthetic revenue");var job=repo.claim(contract,Duration.ofMinutes(5),4).orElseThrow();repo.reserveEmbedding(job,1);
        assertThatThrownBy(()->repo.reserveEmbedding(job,1)).hasMessage("NEWS_EMBEDDING_BUDGET");repo.fail(job,"SIMULATED",false,4);repo.requeue(job.id());var fresh=repo.claim(contract,Duration.ofMinutes(5),4).orElseThrow();
        assertThat(fresh.fence()).isGreaterThan(job.fence());assertThatThrownBy(()->repo.reserveEmbedding(fresh,1)).hasMessage("NEWS_EMBEDDING_BUDGET");
    }
    @Test void pageLimitAndProviderCooldownKeepCheckpointAtLastSuccessfulUpperBound() throws Exception {
        var page=NewsFixtures.page(-1,"",NewsFixtures.NOW,NewsFixtures.NOW,"more");
        var config=new NewsCollectionService.Config(Duration.ofHours(1),Duration.ofMinutes(30),Duration.ZERO,Duration.ofMinutes(2),Duration.ofMinutes(5),1);
        assertThatThrownBy(()->new NewsCollectionService(repo,(a,b,c,d,e)->page,contract,Clock.fixed(NewsFixtures.NOW,ZoneOffset.UTC),config).collect("CAMT")).hasMessage("NEWS_PAGE_LIMIT");
        var retry=repo.now().plusSeconds(3600);
        assertThatThrownBy(()->NewsFixtures.service(repo,(a,b,c,d,e)->{throw new AlpacaNewsProvider.Failure("NEWS_PROVIDER_COOLDOWN",retry);},NewsFixtures.NOW).collect("CAMT")).hasMessage("NEWS_PROVIDER_COOLDOWN");
        assertThat(repo.acquire("SPY",NewsFixtures.NOW,Duration.ofMinutes(5))).isEmpty();assertThat(repo.jdbc().queryForObject("SELECT revision FROM news_collection_checkpoint",Integer.class)).isZero();
    }
    @Test void crashedFinalAttemptBecomesFailedAndCannotBeCompletedByOldOwner() throws Exception {
        NewsFixtures.seed(repo,1,"Synthetic final failure");var job=repo.claim(contract,Duration.ofMinutes(5),1).orElseThrow();
        repo.jdbc().update("UPDATE news_index_job SET lease_until=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE id=?",job.id());
        assertThat(repo.claim(contract,Duration.ofMinutes(5),1)).isEmpty();assertThat(repo.jdbc().queryForObject("SELECT state FROM news_index_job WHERE id=?",String.class,job.id())).isEqualTo("FAILED");
        assertThatThrownBy(()->repo.complete(job)).hasMessage("NEWS_INDEX_OWNERSHIP_LOST");
    }
}
