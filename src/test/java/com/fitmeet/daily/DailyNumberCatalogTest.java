package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class DailyNumberCatalogTest {
    @Test void spelledQuantitiesRetainTheirNumericSourceBindingAndQuotesIgnoreOnlyLetterCase(){
        var market=new MarketMetrics.Result("CAMT",LocalDate.parse("2026-10-29"),Instant.EPOCH,Instant.EPOCH.plusSeconds(1),Instant.EPOCH.plusSeconds(2),"sip","split",null,null,null,null,MarketMetrics.Direction.UNKNOWN,MarketMetrics.Status.UNAVAILABLE,List.of());
        var e=new DailyEvidenceSource.Item("n-1","NEWS","Synthetic","fixture","https://example.com/story","news-1","a".repeat(64),Instant.EPOCH,Instant.EPOCH,"paragraph","$50 Billion Project\nThe $50 billion project spans nine buildings. One analyst disagrees. Another has twenty-one jobs.");
        var c=new DailyNumberCatalog(market,List.of(e));
        assertThat(c.json().findValuesAsText("sourceSpan")).contains("nine").doesNotContain("One","one","twenty");
        assertThat(c.render("{{source-n-1-cardinal-0}}개 동",Set.of("source-n-1-cardinal-0"),Set.of("n-1"))).isEqualTo("9개 동");
        var quotes=NewsCaptureMain.JSON.createArrayNode();quotes.addObject().put("evidenceId","n-1").put("text","The $50 billion project spans nine buildings.");
        c.requireQuotedNumbers(Set.of("source-n-1-0","source-n-1-cardinal-0"),quotes);
        var wrong=NewsCaptureMain.JSON.createArrayNode();wrong.addObject().put("evidenceId","n-1").put("text","The $51 billion project spans eight buildings.");
        assertThatThrownBy(()->c.requireQuotedNumbers(Set.of("source-n-1-0"),wrong)).hasMessageContaining("missing from cited quote");
    }
    @Test void namedSourceDateAndQuarterMonthsHaveExactNumericBindings(){
        var market=new MarketMetrics.Result("CAMT",LocalDate.parse("2026-10-29"),Instant.EPOCH,Instant.EPOCH.plusSeconds(1),Instant.EPOCH.plusSeconds(2),"sip","split",null,null,null,null,MarketMetrics.Direction.UNKNOWN,MarketMetrics.Status.UNAVAILABLE,List.of());
        var e=new DailyEvidenceSource.Item("n-1","NEWS","Synthetic","fixture","https://example.com/story","news-1","a".repeat(64),Instant.EPOCH,Instant.EPOCH,"paragraph","On December 9, 2026, October-quarter revenue was $35.4 billion. May demand improve.");
        var c=new DailyNumberCatalog(market,List.of(e));
        assertThat(c.json().findValuesAsText("sourceSpan")).contains("December","October").doesNotContain("May");
        assertThat(c.render("{{source-n-1-month-0}}월 {{source-n-1-0}}일 발표한 {{source-n-1-month-1}}월 분기 실적",Set.of("source-n-1-month-0","source-n-1-0","source-n-1-month-1"),Set.of("n-1")))
            .isEqualTo("12월 9일 발표한 10월 분기 실적");
    }
    @Test void currencyMagnitudeAndPercentArePreservedWithoutTreatingMillionsAsSingleDollars(){
        var market=new MarketMetrics.Result("CAMT",LocalDate.parse("2026-10-29"),Instant.EPOCH,Instant.EPOCH.plusSeconds(1),Instant.EPOCH.plusSeconds(2),"sip","split",null,null,null,null,MarketMetrics.Direction.UNKNOWN,MarketMetrics.Status.UNAVAILABLE,List.of());
        var evidence=new DailyEvidenceSource.Item("n-1","NEWS","Synthetic","fixture","https://example.com/story","news-1","a".repeat(64),Instant.EPOCH,Instant.EPOCH,"paragraph","Revenue was $1.20 million and margin was 12.5%.");
        var catalog=new DailyNumberCatalog(market,List.of(evidence));var values=catalog.json();
        assertThat(values.get(0).path("value").asText()).isEqualTo("1200000.00");assertThat(values.get(0).path("unit").asText()).isEqualTo("USD");
        assertThat(values.get(0).path("scale").asText()).isEqualTo("1");assertThat(values.get(1).path("unit").asText()).isEqualTo("PERCENT");
        assertThat(catalog.render("매출은 {{source-n-1-0}}입니다.",Set.of("source-n-1-0"),Set.of("n-1"))).contains("120만 달러");
        assertThat(catalog.render("매출은 {{source-n-1-0}}달러입니다.",Set.of("source-n-1-0"),Set.of("n-1"))).isEqualTo("매출은 120만 달러입니다.");
        assertThat(catalog.render("매출은 {{numberCatalog.source-n-1-0.display}}입니다.",Set.of("source-n-1-0"),Set.of("n-1"))).isEqualTo("매출은 120만 달러입니다.");
        assertThatThrownBy(()->catalog.render("{{numberCatalog.source-n-1-0.value}}",Set.of("source-n-1-0"),Set.of("n-1"))).hasMessageContaining("reference missing");
        assertThatThrownBy(()->catalog.render("매출은 999달러입니다.",Set.of(),Set.of("n-1"))).hasMessageContaining("source fact");
    }
}
