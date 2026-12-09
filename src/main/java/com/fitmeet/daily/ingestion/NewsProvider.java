package com.fitmeet.daily.ingestion;

import com.fitmeet.daily.NewsArticle;
import java.io.IOException;
import java.time.Instant;
import java.util.List;

public interface NewsProvider {
    Page fetch(String symbol, Instant from, Instant to, String cursor, Instant deadline)
            throws IOException, InterruptedException;
    record Page(List<NewsArticle> articles, String nextCursor, byte[] raw, Instant fetchedAt) {
        public Page {articles=List.copyOf(articles);raw=raw.clone();}
        @Override public byte[] raw(){return raw.clone();}
        @Override public String toString(){return "NewsPage[count="+articles.size()+"]";}
    }
}
