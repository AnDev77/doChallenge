package com.fitmeet.daily.ingestion;

import com.fitmeet.briefing.retrieval.opensearch.*;
import com.fitmeet.daily.DailyUsagePolicy;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;

@Configuration
@ConditionalOnProperty(name="app.news.enabled",havingValue="true")
public class NewsSearchConfiguration {
    @Bean @Lazy public NewsEvidenceSearch newsEvidenceSearch(NewsRepository repo,DailyUsagePolicy usage,Environment env){
        var embedding=new GeminiQueryEmbedding(env.getProperty("GEMINI_API_KEY",""),repo.json());
        var http=new OpenSearchHttp(env.getRequiredProperty("app.briefing.search.endpoint"),env.getProperty("OPENSEARCH_USERNAME",""),env.getProperty("OPENSEARCH_PASSWORD",""),repo.json());
        return new NewsEvidenceSearch(repo,new NewsSearchIndex(http,NewsIndexContract.of(embedding)),embedding,usage);
    }
}
