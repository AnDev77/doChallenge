package com.fitmeet.briefing.insight;

/** Synthetic layouts, mixing selected audited values with explicit test-only values. Never a raw SEC file or publication. */
final class InsightTestFilings {
    static String camt(){return """
        <html><body><h2>Financial Results</h2>
        <p>Revenues for the third quarter of 2026 were $161.3 million. This compares to third quarter 2025 revenues of $126.0 million.</p>
        <p>Gross profit on a GAAP basis in the quarter totaled $80.6 million (50.0% of revenues), compared to $63.0 million (50.0% of revenues) in the third quarter of 2025.</p>
        <p>Gross profit on a non-GAAP basis in the quarter totaled $82.3 million (51.1% of revenues), compared to $64.9 million (51.5% of revenues) in the third quarter of 2025.</p>
        <p>Operating income on a GAAP basis in the quarter totaled $39.8 million (24.7% of revenues), compared to $31.8 million (25.3% of revenues) in the third quarter of 2025.</p>
        <p>Operating income on a non-GAAP basis in the quarter totaled $47.5 million (29.5% of revenues), compared to $37.6 million (29.9% of revenues) in the third quarter of 2025.</p>
        <p>Net income on a GAAP basis in the quarter totaled $42.8 million, or $0.84 per diluted share, compared to a net loss of $53.2 million, or $1.16 per diluted share, in the third quarter of 2025.</p>
        <p>Net income on a non-GAAP basis in the quarter totaled $50.3 million, or $0.99 per diluted share, an increase of 23% compared to a non-GAAP net income of $40.9 million, or $0.82 per diluted share, in the third quarter of 2025.</p>
        <p>During the third quarter, the Company generated an operating cash flow of $71.1 million.</p>
        <h2>Forward-Looking Expectations</h2>
        <p>Management expects continued growth in the fourth quarter with revenues of approximately $180 million, bringing full-year 2026 revenue to approximately $595 million.</p>
        <p>Management provided initial outlook for 2027 revenue to exceed $800 million.</p>
        <h2>Risks</h2><p>Supply-chain interruptions and export restrictions may affect deliveries. These are risk factors, not confirmed outcomes.</p>
        </body></html>
        """;}
    static String spcx(){return """
        <html><body><h2>Consolidated Statements of Operations</h2><p>(in millions, except per share data)</p>
        <table><tr><th></th><th colspan="2">Three Months Ended September 30,</th><th colspan="2">Nine Months Ended September 30,</th></tr>
        <tr><th></th><th>2026</th><th>2025</th><th>2026</th><th>2025</th></tr>
        <tr><td>Revenue</td><td>14,575</td><td>5,576</td><td>27,083</td><td>13,714</td></tr>
        <tr><td>Income (loss) from operations</td><td>2,791</td><td>(273)</td><td>705</td><td>(1,216)</td></tr>
        <tr><td>Net income (loss)</td><td>4,404</td><td>(1,054)</td><td>(413)</td><td>(2,590)</td></tr>
        <tr><td>Net income (loss) per share</td><td></td><td></td><td></td><td></td></tr>
        <tr><td>Diluted</td><td>0.35</td><td>(0.36)</td><td>(0.15)</td><td>(0.89)</td></tr>
        <tr><td>Weighted average shares used in computing net income (loss) per share</td><td></td><td></td><td></td><td></td></tr>
        <tr><td>Diluted</td><td>12,475</td><td>2,941</td><td>7,274</td><td>2,915</td></tr></table>
        <h2>Consolidated Statements of Cash Flows</h2><p>(in millions)</p>
        <table><tr><th></th><th colspan="2">Nine Months Ended September 30,</th></tr><tr><th></th><th>2026</th><th>2025</th></tr>
        <tr><td>Net cash provided by operating activities</td><td>13,097</td><td>4,120</td></tr>
        <tr><td>Purchases of property, plant, and equipment (related party of $480 and $285 for September 30, 2026 and 2025, respectively)</td><td>(48,069)</td><td>(13,846)</td></tr></table>
        <h2>Revenue by segment</h2><p>(in millions)</p>
        <table><tr><th></th><th colspan="2">Three Months Ended September 30,</th></tr><tr><th></th><th>2026</th><th>2025</th></tr>
        <tr><td>Space</td><td>1,767</td><td>1,666</td></tr><tr><td>Connectivity</td><td>5,248</td><td>3,097</td></tr><tr><td>SI</td><td>7,560</td><td>813</td></tr></table>
        <h2>Reportable segment information</h2><p>(in millions)</p><table>
        <tr><th></th><th colspan="4">Three Months Ended September 30, 2026</th></tr>
        <tr><th></th><th>Space</th><th>Connectivity</th><th>SI</th><th>Total Reportable Segments</th></tr>
        <tr><td>Income (loss) from operations</td><td>(7)</td><td>2,367</td><td>431</td><td>2,791</td></tr>
        <tr><td>Capital expenditures</td><td>1,606</td><td>1,543</td><td>16,444</td><td>19,593</td></tr></table>
        <h2>Connectivity key business metrics</h2><p>(in millions)</p>
        <table><tr><th></th><th colspan="2">As of September 30,</th></tr><tr><th></th><th>2026</th><th>2025</th></tr>
        <tr><td>Starlink consumer subscribers</td><td>13.6</td><td>7.2</td></tr></table>
        <p>(dollars per month)</p><table><tr><th></th><th colspan="2">Three Months Ended September 30,</th></tr><tr><th></th><th>2026</th><th>2025</th></tr>
        <tr><td>Starlink consumer ARPU</td><td>69</td><td>83</td></tr></table>
        <p>A service line is not a person. Consolidation changes limit period comparisons. Merger integration and launch risks remain uncertain.</p>
        </body></html>
        """;}
}
