package com.fitmeet.briefing.retrieval.opensearch;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import java.time.Instant;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "app.briefing.search.provider", havingValue = "opensearch")
public class OpenSearchConfiguration {
    @Bean OpenSearchEvidenceSearch openSearchEvidenceSearch(Environment env, ObjectMapper mapper, JdbcTemplate jdbc) {
        var http = new OpenSearchHttp(env.getRequiredProperty("app.briefing.search.endpoint"),
                env.getProperty("OPENSEARCH_USERNAME", ""), env.getProperty("OPENSEARCH_PASSWORD", ""), mapper);
        return new OpenSearchEvidenceSearch(http, new EligibleEvidenceStore(jdbc),
                new GeminiQueryEmbedding(env.getProperty("GEMINI_API_KEY", ""), mapper),
                env.getRequiredProperty("app.briefing.search.index"),
                env.getProperty("app.briefing.search.mode", "bm25"),
                env.getProperty("app.briefing.search.candidates", Integer.class, 50));
    }

    @Bean
    @ConditionalOnProperty(name = "app.briefing.search.build", havingValue = "true")
    ApplicationRunner buildSearchSnapshot(Environment env, OpenSearchEvidenceSearch search) {
        return args -> {
            if (!"none".equals(env.getProperty("spring.main.web-application-type"))
                    || env.containsProperty("app.briefing.operator.action")
                    || env.getProperty("app.briefing.ingestion.run-once", Boolean.class, false))
                throw new IllegalStateException("Build search snapshots in a separate non-web command");
            int count = search.build(env.getRequiredProperty("app.briefing.search.symbol"),
                    Instant.parse(env.getRequiredProperty("app.briefing.search.as-of")),
                    env.getProperty("app.briefing.search.days", Integer.class, 30));
            System.out.println("Frozen OpenSearch snapshot: " + count + " verified chunks");
        };
    }
}
