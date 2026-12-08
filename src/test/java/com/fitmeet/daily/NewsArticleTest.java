package com.fitmeet.daily;

import static org.assertj.core.api.Assertions.*;
import java.net.URI;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NewsArticleTest {
    private final Instant published=Instant.parse("2026-12-07T14:00:00Z"),updated=Instant.parse("2026-12-07T14:01:00Z"),
        fetched=Instant.parse("2026-12-08T00:00:00Z");
    private NewsArticle article(String html,Instant changed,Instant captured){return NewsArticle.create("123","benzinga",
        URI.create("https://www.benzinga.com/story?id=123&utm_source=test#paragraph"),"Synthetic company update","Synthetic summary",
        html,Set.of("CAMT"),published,changed,captured,"a".repeat(64));}
    @Test void canonicalUrlRemovesTrackingButPreservesArticleIdentity(){
        assertThat(article("<p>Revenue was $1.20 million.</p>",updated,fetched).canonicalUrl().toString())
            .isEqualTo("https://www.benzinga.com/story?id=123");
    }
    @Test void metadataRefreshDoesNotInventNewContentButBodyCorrectionDoes(){
        var first=article("<p>Revenue was $1.20 million.</p>",updated,fetched);
        var refreshed=article("<p>Revenue was $1.20 million.</p>",updated.plusSeconds(60),fetched.plusSeconds(60));
        assertThat(refreshed.contentSha256()).isEqualTo(first.contentSha256());
        assertThat(article("<p>Revenue was $1.25 million.</p>",updated,fetched).contentSha256()).isNotEqualTo(first.contentSha256());
        assertThat(first.body()).contains("$1.20 million");assertThat(first.toString()).doesNotContain("Revenue","$1.20");
    }
    @Test void executableHtmlIsNotEvidenceAndPostCloseNewsIsNotARegularSessionCause(){
        var article=article("<script>fetch('secret')</script><style>hidden</style><p>Actual source text.</p>",updated,fetched);
        assertThat(article.body()).isEqualTo("Actual source text.");
        assertThat(article.relationTo(published.minusSeconds(3600),published.minusSeconds(60))).isEqualTo(NewsArticle.Relation.AFTER_PRICE_WINDOW);
        assertThat(article.relationTo(published.minusSeconds(60),published.plusSeconds(60))).isEqualTo(NewsArticle.Relation.IN_PRICE_WINDOW);
    }
    @Test void unsafeLinksAndFutureVersionsAreRejected(){
        for(String url:Set.of("http://example.com/a","https://user:secret@example.com/a","https://127.0.0.1/a","javascript:alert(1)"))
            assertThatThrownBy(()->NewsArticle.canonical(URI.create(url))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->article("source",fetched.plusSeconds(1),fetched)).hasMessageContaining("Invalid news");
    }
}
