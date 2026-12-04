package com.fitmeet.briefing.insight;

import static org.assertj.core.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ExtendedFinancialFactsTest {
    private java.util.List<FinancialFact> facts(String symbol,String html){return new FinancialFactExtractor().extract(html.getBytes(StandardCharsets.UTF_8),symbol,symbol.equals("CAMT")?"0001109138":"0001181412");}
    @Test void camtKeepsLossSignEpsUnitAndConditionalGuidance(){
        var rows=facts("CAMT",InsightTestFilings.camt());
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("net_income");assertThat(f.value()).isEqualByComparingTo("-53200000");assertThat(f.end().getYear()).isEqualTo(2025);});
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("eps_diluted");assertThat(f.unit()).isEqualTo("USD_PER_SHARE");assertThat(f.value()).isEqualByComparingTo("-1.16");});
        assertThat(rows.stream().filter(f->f.kind().equals("GUIDANCE"))).hasSize(3);
        assertThat(rows).anySatisfy(f->{assertThat(f.kind()).isEqualTo("GUIDANCE");assertThat(f.qualifier()).isEqualTo("GREATER_THAN");assertThat(f.value()).isEqualByComparingTo("800000000");assertThat(f.end().getYear()).isEqualTo(2027);});
        assertThat(rows).allMatch(f->!f.excerpt().isBlank()&&!f.location().isBlank());
    }
    @Test void spcxTableColumnsPreserveQuarterYtdSegmentsAndServiceLines(){
        var rows=facts("SPCX",InsightTestFilings.spcx());
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("revenue");assertThat(f.segment()).isEqualTo("CONSOLIDATED");assertThat(f.value()).isEqualByComparingTo("14575000000");assertThat(f.start()).hasToString("2026-07-01");});
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("revenue");assertThat(f.segment()).isEqualTo("CONNECTIVITY");assertThat(f.value()).isEqualByComparingTo("5248000000");});
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("consumer_service_lines");assertThat(f.unit()).isEqualTo("service_lines");assertThat(f.start()).isNull();assertThat(f.value()).isEqualByComparingTo("13600000");});
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("monthly_consumer_arpu");assertThat(f.unit()).isEqualTo("USD_PER_MONTH");assertThat(f.value()).isEqualByComparingTo("69");});
        assertThat(rows.stream().filter(f->f.metric().equals("operating_cash_flow"))).allMatch(f->f.start().getMonthValue()==1);
        assertThat(rows.stream().filter(f->f.metric().equals("operating_cash_flow"))).hasSize(2);
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("eps_diluted");assertThat(f.value()).isEqualByComparingTo("0.35");assertThat(f.unit()).isEqualTo("USD_PER_SHARE");});
        assertThat(rows.stream().filter(f->f.metric().equals("eps_diluted"))).hasSize(4);
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("ppe_cash_outflow");assertThat(f.value()).isEqualByComparingTo("-48069000000");assertThat(f.start()).hasToString("2026-01-01");});
        assertThat(rows).anySatisfy(f->{assertThat(f.metric()).isEqualTo("capital_expenditure");assertThat(f.segment()).isEqualTo("CONSOLIDATED");assertThat(f.value()).isEqualByComparingTo("19593000000");assertThat(f.start()).hasToString("2026-07-01");});
        assertThat(rows).allMatch(f->f.location().contains("table ")&&f.excerpt().contains("September 30"));
    }
    @Test void nestedTableGridAndSpansKeepCoordinates(){
        var doc=org.jsoup.Jsoup.parse("<table><tr><td><table><tr><th rowspan=2>Metric</th><th colspan=2>Three Months Ended September 30,</th></tr><tr><th>2026</th><th>2025</th></tr><tr><td>Revenue</td><td>14,575</td><td>5,576</td></tr></table></td></tr></table>");
        var rows=FilingTable.read(doc);
        assertThat(rows).hasSize(1);assertThat(rows.getFirst().ordinal()).isEqualTo(2);
        assertThat(rows.getFirst().rows().get(1)).containsExactly("Metric","2026","2025");
    }
    @org.junit.jupiter.api.TestFactory java.util.stream.Stream<org.junit.jupiter.api.DynamicTest> fixedNumericCases() throws Exception {
        var cases=new com.fasterxml.jackson.databind.ObjectMapper().readTree(new org.springframework.core.io.ClassPathResource("insight-quality-cases.json").getInputStream());
        assertThat(cases).hasSize(40);
        assertThat(java.util.stream.StreamSupport.stream(cases.spliterator(),false).filter(c->c.path("split").asText().equals("tuning")).count()).isEqualTo(24);
        return java.util.stream.StreamSupport.stream(cases.spliterator(),false).filter(c->c.path("category").asText().equals("numeric")).map(c->org.junit.jupiter.api.DynamicTest.dynamicTest("case-"+c.path("id").asInt()+"-"+c.path("split").asText(),()->{
            String symbol=c.path("symbol").asText();var rows=facts(symbol,symbol.equals("CAMT")?InsightTestFilings.camt():InsightTestFilings.spcx());
            assertThat(rows).anySatisfy(f->{
                assertThat(f.metric()).isEqualTo(c.path("metric").asText());assertThat(f.basis()).isEqualTo(c.path("basis").asText());
                assertThat(f.end().toString()).isEqualTo(c.path("end").asText());assertThat(f.kind()).isEqualTo(c.path("kind").asText());assertThat(f.value()).isEqualByComparingTo(c.path("value").asText());
                if(c.has("qualifier"))assertThat(f.qualifier()).isEqualTo(c.path("qualifier").asText());
            });
        }));
    }
}
