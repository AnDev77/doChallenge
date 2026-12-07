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
    @Test void trustedSourceFormIsMetadataAndCannotAuthorizeUnrelatedDigitsOrForms() {
        var facts=List.of(revenue("f1","161300000",2026));
        assertThatThrownBy(()->new InsightNumberRenderer(facts).render("10-Q 공시",Set.of())).hasMessageContaining("not grounded");
        var numbers=new InsightNumberRenderer(facts,"10-Q");
        assertThat(numbers.render("{{source-form}} 공시",Set.of())).isEqualTo("10-Q 공시");
        assertThat(numbers.render("10-Q 공시",Set.of())).isEqualTo("10-Q 공시");
        assertThat(numbers.referencedFacts("{{source-form}}")).isEmpty();
        for(String text:List.of("10 달러","6-K 공시","10-Q 99%","10-Q2027"))
            assertThatThrownBy(()->numbers.render(text,Set.of())).hasMessageContaining("not grounded");
    }
    @Test void numericDiagnosticRetainsOnlyBoundedNumbersAndFixedField() {
        var error=new UnverifiedInsightNumberException("private words key=SECRET 99.1% " + "1".repeat(50) + " 2 3 4 5 6 7 8 9");
        assertThat(error.clues()).hasSize(8).contains("99.1","NUMERIC_TOKEN_TOO_LONG");
        assertThat(error.clues().toString()).doesNotContain("private","SECRET");
        assertThat(error.at(UnverifiedInsightNumberException.Field.TITLE).field()).isEqualTo(UnverifiedInsightNumberException.Field.TITLE);
        assertThat(error.getMessage()).doesNotContain("99.1","SECRET");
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
    @Test void verifiedGreaterThanGuidanceGetsNaturalParticlesWithoutChangingTheThreshold() {
        var guidance=new FinancialFact("g","revenue",new BigDecimal("800000000"),"USD",LocalDate.of(2027,1,1),LocalDate.of(2027,12,31),
            "GAAP","CONSOLIDATED","800","source","GUIDANCE","GREATER_THAN","source excerpt");
        var numbers=new InsightNumberRenderer(List.of(guidance));
        String verified=numbers.render("{{period:g}} 연간 매출이 {{value:g}}을 초과할 전망입니다.",Set.of("g"));
        assertThat(verified).contains(InsightNumberRenderer.display(guidance),InsightNumberRenderer.period(guidance));
        assertThat(InsightNumberRenderer.normalizeKoreanProse(verified)).isEqualTo("2027년 연간 매출이 8억 달러를 초과할 전망입니다.");
        assertThat(guidance.value()).isEqualByComparingTo("800000000");assertThat(guidance.qualifier()).isEqualTo("GREATER_THAN");
    }
    @Test void grammaticalCleanupPreservesAllDigitsUnitsSignsAndApproximation() {
        var text="약 약 1억 달러을 기록했고 EPS는 -0.84 달러/주으로, 마진은 -0.4%p 변했습니다.";
        assertThat(InsightNumberRenderer.normalizeKoreanProse(text))
            .isEqualTo("약 1억 달러를 기록했고 EPS는 -0.84 달러/주로, 마진은 -0.4%p 변했습니다.");
        assertThat(InsightNumberRenderer.normalizeKoreanProse("매출은 8억 달러 미만으로 확인되지 않았습니다."))
            .isEqualTo("매출은 8억 달러 미만으로 확인되지 않았습니다.");
        assertThat(InsightNumberRenderer.normalizeKoreanProse("2026년 1~9월 누적 누적 매출과 2026-09-30 기준 기준 회선"))
            .isEqualTo("2026년 1~9월 누적 매출과 2026-09-30 기준 회선");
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
