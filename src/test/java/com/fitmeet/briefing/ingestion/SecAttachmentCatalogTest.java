package com.fitmeet.briefing.ingestion;

import static org.assertj.core.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SecAttachmentCatalogTest {
    private final SecFiling primary=new SecFiling(new SecIssuer("CAMT","0001109138",Set.of("6-K")),"0001178913-26-005000","6-K",Instant.parse("2026-11-04T12:00:00Z"),"cover.htm");
    private byte[] index(String href){return ("<table class=tableFile><tr><td>2</td><td>Quarterly financial results</td><td><a href='"+href+"'>release</a></td><td>EX-99.1</td></tr></table>").getBytes(StandardCharsets.UTF_8);}
    @Test void selectsOnlySameAccessionEarningsExhibit(){
        var rows=SecAttachmentCatalog.select(primary,index("/Archives/edgar/data/1109138/000117891326005000/release.htm"));
        assertThat(rows).hasSize(1);assertThat(rows.getFirst().accession()).isEqualTo(primary.accession());
        assertThat(rows.getFirst().documentName()).isEqualTo("release.htm");
    }
    @Test void rejectsExternalAndTraversalLinks(){for(String href:java.util.List.of("https://evil.example/release.htm","../release.htm","/Archives/edgar/data/999/000117891326005000/release.htm"))
        assertThatThrownBy(()->SecAttachmentCatalog.select(primary,index(href))).isInstanceOf(IllegalArgumentException.class);}
}
