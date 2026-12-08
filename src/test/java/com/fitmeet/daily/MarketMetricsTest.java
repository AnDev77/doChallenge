package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class MarketMetricsTest {
    private final Instant asOf=Instant.parse("2026-10-30T00:00:00Z");
    private final Duration delay=Duration.ofMinutes(15);
    // Synthetic supplied sessions. Production never infers sessions from weekdays.
    private List<MarketSession> calendar(){return LocalDate.of(2026,10,1).datesUntil(LocalDate.of(2026,11,1))
        .filter(d->d.getDayOfWeek()!=DayOfWeek.SATURDAY&&d.getDayOfWeek()!=DayOfWeek.SUNDAY).limit(21)
        .map(d->MarketSession.fromAlpaca(d.toString(),"09:30","16:00")).toList();}
    private MarketBar bar(LocalDate date,String close,String volume){return new MarketBar("CAMT","fixture-asset",date,"sip","split",
        new BigDecimal(close),new BigDecimal(close),new BigDecimal(close),new BigDecimal(close),new BigDecimal(volume),asOf,"a".repeat(64));}
    private List<MarketBar> bars(){var sessions=calendar();var bars=new ArrayList<MarketBar>();
        for(int n=0;n<sessions.size();n++)bars.add(bar(sessions.get(n).date(),n==20?"110":"100",n==20?"200":"100"));return bars;}
    private MarketMetrics.Result calculate(List<MarketBar> bars){return MarketMetrics.calculate("CAMT",calendar().getLast().date(),asOf,delay,null,calendar(),bars);}
    @Test void returnAndVolumeUseExactPreviousSessionAndExcludeTodayFromTwentySessionMean(){
        var result=calculate(bars());assertThat(result.status()).isEqualTo(MarketMetrics.Status.READY);
        assertThat(result.returnPct()).isEqualByComparingTo("10");assertThat(result.volumeRatio20d()).isEqualByComparingTo("2");
        assertThat(result.direction()).isEqualTo(MarketMetrics.Direction.UP);
        assertThat(result.windowStart()).isEqualTo(calendar().get(19).closesAt());
        assertThat(result.windowEnd()).isEqualTo(calendar().getLast().closesAt());
    }
    @Test void decreaseAndFlatAreObservedRatherThanGuessedFromNews(){
        for(String close:List.of("87.5","100")){
            var bars=bars();bars.set(20,bar(calendar().getLast().date(),close,"200"));var result=calculate(bars);
            assertThat(result.returnPct()).isEqualByComparingTo(close.equals("87.5")?"-12.5":"0");
            assertThat(result.direction()).isEqualTo(close.equals("87.5")?MarketMetrics.Direction.DOWN:MarketMetrics.Direction.FLAT);
        }
    }
    @Test void missingImmediateSessionIsNotSubstitutedWithAnOlderClose(){
        var bars=bars();bars.remove(19);var result=calculate(bars);
        assertThat(result.returnPct()).isNull();assertThat(result.direction()).isEqualTo(MarketMetrics.Direction.UNKNOWN);
        assertThat(result.findings()).contains("PREVIOUS_SESSION_CLOSE_MISSING","TWENTY_COMPLETED_SESSIONS_MISSING");
    }
    @Test void missingVolumeHistoryAndZeroDenominatorsRemainUnavailable(){
        var bars=bars();bars.remove(0);var partial=calculate(bars);
        assertThat(partial.returnPct()).isEqualByComparingTo("10");assertThat(partial.volumeRatio20d()).isNull();
        assertThat(partial.status()).isEqualTo(MarketMetrics.Status.PARTIAL);
        bars=bars();bars.set(19,bar(calendar().get(19).date(),"0","100"));
        assertThat(calculate(bars).returnPct()).isNull();
        bars=bars();for(int n=0;n<20;n++)bars.set(n,bar(calendar().get(n).date(),"100","0"));
        assertThat(calculate(bars).volumeRatio20d()).isNull();
    }
    @Test void feedAdjustmentIdentityAndVersionMixingCannotProduceAChange(){
        var first=bars().getFirst();
        for(var changed:List.of(
                new MarketBar("CAMT","fixture-asset",first.sessionDate(),"iex","split",first.open(),first.high(),first.low(),first.close(),first.volume(),asOf,first.rawSha256()),
                new MarketBar("CAMT","fixture-asset",first.sessionDate(),"sip","raw",first.open(),first.high(),first.low(),first.close(),first.volume(),asOf,first.rawSha256()),
                new MarketBar("CAMT","different-security",first.sessionDate(),"sip","split",first.open(),first.high(),first.low(),first.close(),first.volume(),asOf,first.rawSha256()))){
            var bars=bars();bars.set(0,changed);assertThatThrownBy(()->calculate(bars)).hasMessageContaining("Mixed market");
        }
        var duplicates=bars();duplicates.add(first);assertThatThrownBy(()->calculate(duplicates)).hasMessageContaining("Multiple bar versions");
    }
    @Test void explicitCalendarHandlesDstEarlyCloseAndClosedOrDelayedSessions(){
        assertThat(MarketSession.fromAlpaca("2026-07-13","09:30","16:00").closesAt()).isEqualTo(Instant.parse("2026-07-13T20:00:00Z"));
        assertThat(MarketSession.fromAlpaca("2026-11-16","09:30","16:00").closesAt()).isEqualTo(Instant.parse("2026-11-16T21:00:00Z"));
        var early=MarketSession.fromAlpaca("2026-11-27","09:30","13:00");
        assertThat(early.closesAt()).isEqualTo(Instant.parse("2026-11-27T18:00:00Z"));
        assertThat(MarketMetrics.calculate("CAMT",early.date(),early.closesAt().plusSeconds(60),delay,null,List.of(early),List.of()).findings())
            .contains("SESSION_NOT_COMPLETED_OR_FEED_DELAY");
        assertThat(MarketMetrics.calculate("CAMT",LocalDate.of(2026,11,26),asOf,delay,null,List.of(early),List.of()).findings())
            .contains("NON_SESSION_OR_CALENDAR_MISSING");
    }
    @Test void futureCapturedVersionsAndPreListingTickerHistoryAreNotEligible(){
        var tooEarly=MarketMetrics.calculate("CAMT",calendar().getLast().date(),asOf.minusSeconds(60),delay,null,calendar(),bars());
        assertThat(tooEarly.findings()).contains("CURRENT_CLOSE_MISSING");
        var listingDate=calendar().getLast().date();
        var result=MarketMetrics.calculate("CAMT",listingDate,asOf,delay,listingDate,calendar(),bars());
        assertThat(result.returnPct()).isNull();assertThat(result.volumeRatio20d()).isNull();
        assertThat(result.findings()).contains("PREVIOUS_SESSION_CLOSE_MISSING");
    }
}
