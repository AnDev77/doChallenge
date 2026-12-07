package com.fitmeet.briefing.insight;

import static org.assertj.core.api.Assertions.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InsightNumberRendererTest {
    private FinancialFact fact(String id, String metric, String value, String unit, int year, String basis, String segment) {
        return new FinancialFact(id, metric, new BigDecimal(value), unit,
            LocalDate.of(year,7,1),LocalDate.of(year,9,30),basis,segment,value,"test sentence");
    }
    private FinancialFact revenue(String id, String value, int year) {
        return fact(id,"revenue",value,"USD",year,"GAAP","CONSOLIDATED");
    }
    @Test void proseDisplaysMoneyPeriodAndCalculatedRateAndAcceptsGroundedLiterals() {
        var numbers = new InsightNumberRenderer(List.of(revenue("f1","161300000",2026),revenue("f2","126000000",2025)));
        var refs = Set.of("f1","f2");
        assertThat(numbers.render("{{period:f1}} 매출은 {{value:f1}}로, 전년 동기 {{value:f2}} 대비 약 {{yoy:f1:f2}} 늘었다.",refs))
            .isEqualTo("2026년 3분기 매출은 1억 6,130만 달러로, 전년 동기 1억 2,600만 달러 대비 약 28.0% 늘었다.");
        assertThat(numbers.render("매출 1억 6,130만 달러, 전년 동기 대비 약 28.0%.",refs))
            .isEqualTo("매출 1억 6,130만 달러, 전년 동기 대비 약 28.0%.");
    }
    @Test void missingReferencesUnknownExpressionsAndInventedLiteralsAreRejected() {
        var numbers = new InsightNumberRenderer(List.of(revenue("f1","161300000",2026),revenue("f2","126000000",2025)));
        for (String text : List.of("{{yoy:f1:f2}}", "{{value:missing}}", "{{value:f2}}"))
            assertThatThrownBy(() -> numbers.render(text,Set.of("f1"))).hasMessageContaining("referenced source");
        for (String text : List.of("매출 9억 달러", "30.0% 증가", "2027년 실적", "28.0%%", "-1억 6,130만 달러", "128.0%", "28.0%p"))
            assertThatThrownBy(() -> numbers.render(text,Set.of("f1","f2"))).hasMessageContaining("not grounded");
    }
    @Test void tokenReferencesAreExactAndCannotCreateUnknownFactsOrCalculations() {
        var numbers=new InsightNumberRenderer(List.of(revenue("f1","161300000",2026),revenue("f2","126000000",2025)));
        assertThat(numbers.referencedFacts("{{period:f1}} {{value:f1}} 전년 대비 {{yoy:f1:f2}}"))
            .containsExactlyInAnyOrder("f1","f2");
        assertThat(numbers.referencedFacts("매출 9억 달러")).isEmpty();
        assertThatThrownBy(()->numbers.referencedFacts("{{value:f999}}"))
            .hasMessageContaining("referenced source facts");
        assertThatThrownBy(()->numbers.referencedFacts("{{yoy:f2:f1}}"))
            .hasMessageContaining("referenced source facts");
    }
    @Test void marginDifferenceUsesPercentagePointsAndPreservesSign() {
        var numbers = new InsightNumberRenderer(List.of(
            fact("a","gross_margin","51.1","percent",2026,"NON_GAAP","CONSOLIDATED"),
            fact("b","gross_margin","51.5","percent",2025,"NON_GAAP","CONSOLIDATED")));
        assertThat(numbers.render("매출총이익률 {{value:a}}, 전년 동기 대비 {{pp:a:b}}.",Set.of("a","b")))
            .isEqualTo("매출총이익률 51.1%, 전년 동기 대비 -0.4%p.");
        assertThatThrownBy(() -> numbers.render("{{yoy:a:b}}",Set.of("a","b"))).hasMessageContaining("referenced source");
    }
    @Test void invalidDenominatorsDoNotProduceMisleadingGrowth() {
        for (String prior : List.of("0","-100")) {
            var numbers = new InsightNumberRenderer(List.of(revenue("a","200",2026),revenue("b",prior,2025)));
            assertThatThrownBy(() -> numbers.render("{{yoy:a:b}}",Set.of("a","b"))).hasMessageContaining("referenced source");
        }
    }
    @Test void differentMetricsBasisSegmentsAndDurationsCannotBeCompared() {
        var current = revenue("a","200",2026);
        var ytd = new FinancialFact("b","revenue",new BigDecimal("100"),"USD",LocalDate.of(2025,1,1),
            LocalDate.of(2025,9,30),"GAAP","CONSOLIDATED","100","test");
        for (var prior : List.of(fact("b","net_income","100","USD",2025,"GAAP","CONSOLIDATED"),
            fact("b","revenue","100","USD",2025,"NON_GAAP","CONSOLIDATED"),
            fact("b","revenue","100","USD",2025,"GAAP","CONNECTIVITY"),
            revenue("b","100",2024), ytd)) {
            var numbers = new InsightNumberRenderer(List.of(current,prior));
            assertThatThrownBy(() -> numbers.render("{{yoy:a:b}}",Set.of("a","b"))).hasMessageContaining("referenced source");
        }
    }
    @Test void moneyPrecisionAndNegativeGrowthArePreserved() {
        var numbers = new InsightNumberRenderer(List.of(revenue("a","0.84",2026),revenue("b","1",2025)));
        assertThat(numbers.render("{{value:a}}, 전년 동기 대비 {{yoy:a:b}}.",Set.of("a","b")))
            .isEqualTo("0.84 달러, 전년 동기 대비 -16.0%.");
        assertThat(InsightNumberRenderer.display(revenue("a","-53200000",2026))).isEqualTo("-5,320만 달러");
    }
}
