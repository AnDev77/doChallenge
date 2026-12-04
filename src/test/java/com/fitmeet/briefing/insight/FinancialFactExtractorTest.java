package com.fitmeet.briefing.insight;

import static org.assertj.core.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class FinancialFactExtractorTest {
    private final FinancialFactExtractor extractor = new FinancialFactExtractor();
    static String tagged(String value, String scale, String entity) {
        return """
            <html><body><xbrli:context id="q"><xbrli:entity><xbrli:identifier>%s</xbrli:identifier></xbrli:entity>
            <xbrli:period><xbrli:startDate>2026-07-01</xbrli:startDate><xbrli:endDate>2026-09-30</xbrli:endDate></xbrli:period></xbrli:context>
            <xbrli:unit id="usd"><xbrli:measure>iso4217:USD</xbrli:measure></xbrli:unit>
            <ix:nonFraction name="us-gaap:Revenues" contextRef="q" unitRef="usd" format="ixt:num-dot-decimal" scale="%s">%s</ix:nonFraction>
            </body></html>
            """.formatted(entity,scale,value);
    }
    @Test void preservesPeriodCurrencyAndScaleWithoutModelArithmetic() {
        var facts = extractor.extract(tagged("14,575", "6", "1181412").getBytes(StandardCharsets.UTF_8), "SPCX", "0001181412");
        assertThat(facts).hasSize(1);
        assertThat(facts.getFirst().value()).isEqualByComparingTo("14575000000");
        assertThat(facts.getFirst().start()).hasToString("2026-07-01");
        assertThat(facts.getFirst().rawValue()).isEqualTo("14,575");
    }
    @Test void rejectsWrongIssuerAndUnsupportedFormat() {
        assertThatThrownBy(() -> extractor.extract(tagged("14575", "6", "999").getBytes(StandardCharsets.UTF_8), "SPCX", "0001181412"))
            .hasMessageContaining("issuer mismatch");
        assertThatThrownBy(() -> extractor.extract(tagged("14,575", "6", "1181412").replace("num-dot-decimal", "num-comma-decimal").getBytes(StandardCharsets.UTF_8), "SPCX", "0001181412"))
            .hasMessageContaining("No supported");
    }
    @Test void segmentFactIsNotMislabelledAsConsolidated() {
        String input = tagged("100", "6", "1181412").replace("</xbrli:entity>", "<xbrli:segment><xbrldi:explicitMember dimension='d'>Space</xbrldi:explicitMember></xbrli:segment></xbrli:entity>");
        assertThatThrownBy(() -> extractor.extract(input.getBytes(StandardCharsets.UTF_8), "SPCX", "0001181412"))
            .hasMessageContaining("No supported");
    }
    @Test void extractsCamtRevenueAndSeparatesGappAndAdjustedMargins() {
        String html = """
            <p>Revenues for the third quarter of 2026 were $161.3 million. This compares to third quarter 2025 revenues of $126.0 million, a year-over-year growth of 28%.</p>
            <p>Gross profit on a GAAP basis in the quarter totaled $80.6 million (50.0% of revenues), an increase of 28% compared to $63.0 million (50.0% of revenues) in the third quarter of 2025.</p>
            <p>Gross profit on a non-GAAP basis in the quarter totaled $82.3 million (51.1% of revenues), an increase of 27% compared to $64.9 million (51.5% of revenues) in the third quarter of 2025.</p>
            """;
        var facts = extractor.extract(html.getBytes(StandardCharsets.UTF_8), "CAMT", "0001109138");
        assertThat(facts).hasSize(10);
        assertThat(facts.getFirst().value()).isEqualByComparingTo("161300000");
        assertThat(facts.stream().filter(f -> f.basis().equals("NON_GAAP"))).hasSize(4);
        assertThat(facts.stream().filter(f -> f.metric().equals("gross_margin") && f.basis().equals("NON_GAAP") && f.end().getYear()==2025).findFirst().orElseThrow().value()).isEqualByComparingTo("51.5");
    }
    @Test void doesNotTurnGuidanceOrUnlabelledTableIntoActuals() {
        assertThatThrownBy(() -> extractor.extract("<p>Expects $180 million in Q4</p>".getBytes(StandardCharsets.UTF_8), "CAMT", "0001109138"))
            .hasMessageContaining("No supported");
    }
    @Test void extractsOperatingIncomeAndCashFlowOnlyWithQuarterContext() {
        String html = """
            <p>Revenues for the third quarter of 2026 were $161.3 million.</p>
            <p>Operating income on a GAAP basis in the quarter totaled $39.8 million (24.7% of revenues), an increase of 25% compared to $31.8 million (25.3% of revenues) in the third quarter of 2025.</p>
            <p>During the third quarter, the Company generated an operating cash flow of $71.1 million.</p>
            """;
        var facts = extractor.extract(html.getBytes(StandardCharsets.UTF_8), "CAMT", "0001109138");
        assertThat(facts).hasSize(6);
        assertThat(facts.get(1).value()).isEqualByComparingTo("39800000");
        assertThat(facts.stream().filter(f->f.metric().equals("operating_income")&&f.end().getYear()==2025).findFirst().orElseThrow().value()).isEqualByComparingTo("31800000");
        assertThat(facts.getLast().value()).isEqualByComparingTo("71100000");
        assertThat(facts.getLast().start()).hasToString("2026-07-01");
    }
}
