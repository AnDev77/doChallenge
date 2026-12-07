package com.fitmeet.briefing.insight;

import static org.assertj.core.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class LiveFilingContextRegressionTest {
    @Test void selectionCanSkipOrdinaryNonFinancialFilingsWhileGenerationStillRequiresFacts() {
        byte[] raw="<h1>Form 8-K</h1><p>The board appointed a new independent director.</p>".getBytes(StandardCharsets.UTF_8);
        var extractor=new FinancialFactExtractor();
        assertThatThrownBy(()->extractor.extract(raw,"SPCX","0001181412"))
            .isInstanceOf(FinancialFactExtractor.NoFinancialDataException.class);
    }
    static String tagged(String concept,String value) {
        return """
            <xbrli:context id="c-14"><xbrli:entity><xbrli:identifier>0001181412</xbrli:identifier></xbrli:entity><xbrli:period><xbrli:startdate>2026-07-01</xbrli:startdate><xbrli:enddate>2026-09-30</xbrli:enddate></xbrli:period></xbrli:context>
            <xbrli:unit id="usd"><xbrli:measure>iso4217:USD</xbrli:measure></xbrli:unit>
            <ix:nonfraction name="us-gaap:%s" contextref="c-14" unitref="usd" scale="6">%s</ix:nonfraction>
            """.formatted(concept,value);
    }
    @Test void originalSpaceMdATableDoesNotConflictWithConsolidatedIxbrlRevenue() throws Exception {
        String fragment=new ClassPathResource("spcx-20260930-space-table-fragment.html").getContentAsString(StandardCharsets.UTF_8);
        var facts=new FinancialFactExtractor().extract((tagged("RevenueFromContractWithCustomerExcludingAssessedTax","14,575")+fragment).getBytes(StandardCharsets.UTF_8),"SPCX","0001181412");
        assertThat(facts).anySatisfy(f->{assertThat(f.segment()).isEqualTo("CONSOLIDATED");assertThat(f.value()).isEqualByComparingTo("14575000000");});
        assertThat(facts.stream().filter(f->f.segment().equals("SPACE"))).hasSize(4);
        assertThat(facts).anySatisfy(f->{assertThat(f.segment()).isEqualTo("SPACE");assertThat(f.value()).isEqualByComparingTo("1767000000");assertThat(f.start()).hasToString("2026-07-01");});
        assertThat(facts).noneMatch(f->f.value().compareTo(new java.math.BigDecimal("101000000"))==0); // Change columns are not actual revenue.
    }
    @Test void hypotheticalProFormaTableIsNeverLabeledActualGaap() {
        String table="<p>Supplemental Unaudited Pro Forma Information</p><p>(in millions)</p><table><tr><th></th><th>Three Months Ended September 30, 2026</th></tr><tr><td>Revenue</td><td>15,114</td></tr></table>";
        var facts=new FinancialFactExtractor().extract((tagged("RevenueFromContractWithCustomerExcludingAssessedTax","14,575")+table).getBytes(StandardCharsets.UTF_8),"SPCX","0001181412");
        assertThat(facts).hasSize(1);assertThat(facts.getFirst().value()).isEqualByComparingTo("14575000000");
    }
    @Test void cashPurchaseConceptKeepsCashOutflowMetricAndDoesNotClaimReportedCapex() {
        var facts=new FinancialFactExtractor().extract(tagged("PaymentsToAcquirePropertyPlantAndEquipment","48,069").getBytes(StandardCharsets.UTF_8),"SPCX","0001181412");
        assertThat(facts.getFirst().metric()).isEqualTo("ppe_cash_outflow");
        assertThat(facts.getFirst().value()).isEqualByComparingTo("-48069000000");
    }
    @Test void financialNotesUnitDeclarationAppliesToNotesAndEndsAtMdA() {
        String header="<tr><td></td><th>Three Months Ended September 30, 2026</th></tr>";
        String html=tagged("RevenueFromContractWithCustomerExcludingAssessedTax","14,575")
            +"<p>(tables in millions, except per share data)</p><table>"+header+"<tr><td>Capital expenditures</td><td>19,593</td></tr></table>"
            +"<h2>Item 2. Management's Discussion and Analysis</h2><table>"+header+"<tr><td>Revenue</td><td>999</td></tr></table>";
        var facts=new FinancialFactExtractor().extract(html.getBytes(StandardCharsets.UTF_8),"SPCX","0001181412");
        assertThat(facts).anySatisfy(f->{assertThat(f.metric()).isEqualTo("capital_expenditure");assertThat(f.value()).isEqualByComparingTo("19593000000");assertThat(f.excerpt()).contains("financial-notes declaration");});
        assertThat(facts).noneMatch(f->f.value().compareTo(new java.math.BigDecimal("999000000"))==0);
    }
}
