package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class DailyNumberCatalogTest {
    @Test void currencyMagnitudeAndPercentArePreservedWithoutTreatingMillionsAsSingleDollars(){
        var market=new MarketMetrics.Result("CAMT",LocalDate.parse("2026-10-29"),Instant.EPOCH,Instant.EPOCH.plusSeconds(1),Instant.EPOCH.plusSeconds(2),"sip","split",null,null,null,null,MarketMetrics.Direction.UNKNOWN,MarketMetrics.Status.UNAVAILABLE,List.of());
        var evidence=new DailyEvidenceSource.Item("n-1","NEWS","Synthetic","fixture","https://example.com/story","news-1","a".repeat(64),Instant.EPOCH,Instant.EPOCH,"paragraph","Revenue was $1.20 million and margin was 12.5%.");
        var catalog=new DailyNumberCatalog(market,List.of(evidence));var values=catalog.json();
        assertThat(values.get(0).path("value").asText()).isEqualTo("1200000.00");assertThat(values.get(0).path("unit").asText()).isEqualTo("USD");
        assertThat(values.get(0).path("scale").asText()).isEqualTo("1");assertThat(values.get(1).path("unit").asText()).isEqualTo("PERCENT");
        assertThat(catalog.render("매출은 {{source-n-1-0}}입니다.",Set.of("source-n-1-0"),Set.of("n-1"))).contains("$1.20 million");
        assertThatThrownBy(()->catalog.render("매출은 999달러입니다.",Set.of(),Set.of("n-1"))).hasMessageContaining("source fact");
    }
}
