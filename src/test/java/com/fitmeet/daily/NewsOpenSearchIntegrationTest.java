package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.Path;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import com.fitmeet.briefing.retrieval.opensearch.*;

@Tag("opensearch")
class NewsOpenSearchIntegrationTest {
    @TempDir Path directory;
    @Test void actualBm25VectorAndRrfReadOnlyThePinnedNewsSnapshotAndRejectDatabaseTampering() throws Exception {
        String url=System.getenv("OPENSEARCH_TEST_URL");assertThat(url).as("Actual isolated OpenSearch endpoint required").isNotBlank();
        var store=DailyTestFixture.store();String input=DailyTestFixture.seed(store,directory);var snapshot=store.load(input);
        var http=new OpenSearchHttp(url,"","",NewsCaptureMain.JSON);String index="sg-briefing-news-test-"+UUID.randomUUID();
        QueryEmbedding vectors=new QueryEmbedding(){public String model(){return "synthetic-news-vector-v1";}public int dimensions(){return 3;}public float[] embed(String text,boolean document){return new float[]{1,0,0};}};
        var source=new NewsEvidenceStore(store,input);var cutoff=snapshot.asOf().truncatedTo(ChronoUnit.MICROS);
        try {
            var hybrid=new OpenSearchEvidenceSearch(http,source,vectors,index,"hybrid",50);assertThat(hybrid.build("CAMT",cutoff,10)).isPositive();
            for(String mode:java.util.List.of("bm25","vector","hybrid"))assertThat(new OpenSearchEvidenceSearch(http,source,vectors,index,mode,50).search("CAMT","revenue orders",cutoff,10,4))
                .isNotEmpty().allMatch(e->e.accession().equals("alpaca:123")&&e.sourceUrl().equals("https://example.com/synthetic-article"));
            String newer=store.importCapture(directory,DailyTestFixture.save(directory,"112","2026-10-29T15:00:00Z",false,false).manifestSha256());assertThat(newer).isNotEqualTo(input);
            assertThat(hybrid.search("CAMT","revenue",cutoff,10,4)).isNotEmpty();
            assertThatThrownBy(()->hybrid.search("SPY","revenue",cutoff,10,4)).hasMessageContaining("scope");
            store.jdbc.update("UPDATE news_chunk SET section_text='tampered source' WHERE id=(SELECT MIN(id) FROM news_chunk)");
            assertThatThrownBy(()->hybrid.search("CAMT","revenue",cutoff,10,4)).hasMessageContaining("changed");
        }finally {http.request("DELETE","/"+index,null);}
    }
}
