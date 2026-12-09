package com.fitmeet.daily.ingestion;

import static org.assertj.core.api.Assertions.*;
import com.fitmeet.daily.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class NewsProviderPolicyTest {
    static final class MutableClock extends Clock {
        Instant value=NewsFixtures.NOW;
        public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}public Instant instant(){return value;}
    }
    @Test void allRetriesUseSharedQuotaAndRespect429CooldownAcrossSymbols() throws Exception {
        var clock=new MutableClock();var starts=new ArrayList<Instant>();var calls=new AtomicInteger();
        var quota=new ProviderRequestBudget(clock,millis->clock.value=clock.value.plusMillis(millis),Duration.ofSeconds(1));
        byte[] raw=NewsFixtures.page(-1,"",NewsFixtures.NOW.minusSeconds(10),NewsFixtures.NOW,null).raw();
        var provider=new AlpacaNewsProvider((uri,deadline)->{starts.add(clock.instant());int n=calls.getAndIncrement();if(n==0)throw new AlpacaResponseException(503,null);if(n==1)throw new AlpacaResponseException(429,"3");return raw;},quota,clock,()->0.0);
        provider.fetch("CAMT",NewsFixtures.NOW.minusSeconds(100),NewsFixtures.NOW,null,NewsFixtures.NOW.plusSeconds(20));
        provider.fetch("SPY",NewsFixtures.NOW.minusSeconds(100),NewsFixtures.NOW,null,NewsFixtures.NOW.plusSeconds(20));
        assertThat(starts).containsExactly(NewsFixtures.NOW,NewsFixtures.NOW.plusSeconds(1),NewsFixtures.NOW.plusSeconds(4),NewsFixtures.NOW.plusSeconds(5));
    }
    @Test void unauthorizedAndForbiddenDoNotRetry() {
        for(int status:List.of(401,403)){var calls=new AtomicInteger();var clock=new MutableClock();
            var provider=new AlpacaNewsProvider((uri,time)->{calls.incrementAndGet();throw new AlpacaResponseException(status,null);},new ProviderRequestBudget(clock,m->{},Duration.ZERO),clock,()->0.0);
            assertThatThrownBy(()->provider.fetch("CAMT",clock.instant().minusSeconds(60),clock.instant(),null,clock.instant().plusSeconds(10))).hasMessage("ALPACA_HTTP_"+status);assertThat(calls).hasValue(1);
        }
    }
    @Test void retryAfterBeyondDeadlineFailsWithoutSleepingAndRetainsRetryTime() {
        var clock=new MutableClock();var provider=new AlpacaNewsProvider((uri,time)->{throw new AlpacaResponseException(429,"120");},new ProviderRequestBudget(clock,m->{throw new AssertionError("No long sleep");},Duration.ZERO),clock,()->0.0);
        assertThatThrownBy(()->provider.fetch("CAMT",clock.instant().minusSeconds(60),clock.instant(),null,clock.instant().plusSeconds(10))).isInstanceOf(AlpacaNewsProvider.Failure.class).satisfies(e->assertThat(((AlpacaNewsProvider.Failure)e).retryAt()).isEqualTo(clock.instant().plusSeconds(120)));
        assertThat(AlpacaNewsProvider.retryAfter("Tue, 08 Dec 2026 20:01:00 GMT",clock.instant())).isEqualTo(clock.instant().plusSeconds(60));
        assertThat(AlpacaNewsProvider.retryAfter("172800",clock.instant())).isEqualTo(clock.instant().plusSeconds(172800));
    }
    @Test void totalAttemptsAreBoundedAndInvalidSchemasNeverRetry() throws Exception {
        var clock=new MutableClock();var calls=new AtomicInteger();
        var provider=new AlpacaNewsProvider((uri,time)->{calls.incrementAndGet();throw new AlpacaResponseException(503,null);},new ProviderRequestBudget(clock,millis->clock.value=clock.value.plusMillis(millis),Duration.ZERO),clock,()->0.0);
        assertThatThrownBy(()->provider.fetch("CAMT",clock.instant().minusSeconds(60),clock.instant(),null,clock.instant().plusSeconds(10))).hasMessage("NEWS_PROVIDER_RETRIES_EXHAUSTED");assertThat(calls).hasValue(4);
        assertThatThrownBy(()->AlpacaNewsProvider.decode("{not json}".getBytes(),clock.instant())).hasMessage("NEWS_PROVIDER_SCHEMA").hasNoCause();
    }
    @Test void bulkHttpSuccessDoesNotHidePartialItemFailure() throws Exception {
        var response=NewsFixtures.JSON.readTree("{\"errors\":false,\"items\":[{\"index\":{\"status\":201}},{\"index\":{\"status\":429,\"error\":{}}}]}");
        assertThatThrownBy(()->NewsSearchIndex.verifyBulk(response,2)).hasMessage("NEWS_INDEX_PARTIAL_FAILURE");
    }
    @Test void interruptedQuotaPreservesStateAndNeverCallsProvider() {
        var clock=new MutableClock();var calls=new AtomicInteger();
        var provider=new AlpacaNewsProvider((a,b)->{calls.incrementAndGet();return new byte[0];},new ProviderRequestBudget(clock,m->{},Duration.ZERO),clock,()->0.0);
        Thread.currentThread().interrupt();try {assertThatThrownBy(()->provider.fetch("CAMT",clock.instant().minusSeconds(60),clock.instant(),null,clock.instant().plusSeconds(10))).isInstanceOf(InterruptedException.class);assertThat(Thread.currentThread().isInterrupted()).isTrue();assertThat(calls).hasValue(0);}
        finally {Thread.interrupted();}
    }
}
