package com.fitmeet.daily.ingestion;

import com.fitmeet.FitmeetBackendApplication;
import com.fitmeet.daily.DailyUsagePolicy;
import com.fitmeet.briefing.retrieval.opensearch.*;
import java.time.*;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;

/** Test classes only. Mounted explicitly by the WSL acceptance script, never packaged or auto-started. */
public final class NewsProductionAcceptanceMain {
    public static void main(String[] args) throws Exception {
        try(var context=SpringApplication.run(FitmeetBackendApplication.class,"--spring.main.web-application-type=none","--app.news.enabled=true","--app.briefing.search.endpoint=http://127.0.0.1:19210")){
            if(!Arrays.asList(context.getEnvironment().getActiveProfiles()).contains("prod"))throw new IllegalStateException("Production profile required");
            var jdbc=context.getBean(JdbcTemplate.class);
            if(!"shockgraph_news_acceptance".equals(jdbc.queryForObject("SELECT DATABASE()",String.class)))throw new IllegalStateException("Dedicated acceptance DB required");
            var usage=context.getBean(DailyUsagePolicy.class);usage.require("storage");usage.require("embedding");if(usage.allowed("public-display"))throw new IllegalStateException("Synthetic publication forbidden");
            var repo=context.getBean(NewsRepository.class);
            if(!org.springframework.aop.support.AopUtils.isAopProxy(repo)||repo.jdbc()==null||repo.json()==null)throw new IllegalStateException("Actual repository proxy required");
            NewsFixtures.clear(repo);
            var embedding=NewsFixtures.embedding();var http=new OpenSearchHttp("http://127.0.0.1:19210","","",NewsFixtures.JSON);
            var index=new NewsSearchIndex(http,NewsIndexContract.of(embedding));
            var page=NewsFixtures.page(101,"Synthetic acceptance: revenue rose 12.5%; customers delayed orders.",NewsFixtures.NOW.minusSeconds(60),NewsFixtures.NOW,null,"CAMT");
            var collected=NewsFixtures.service(repo,(a,b,c,d,e)->page,NewsFixtures.NOW).collect("CAMT");if(collected.pages()!=1||collected.newVersions()!=1)throw new IllegalStateException("Collection failed");
            var search=new NewsEvidenceSearch(repo,index,embedding,usage);
            if(!search.search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),5,"hybrid").status().equals("INDEXING"))throw new IllegalStateException("Unindexed source was visible");
            if(!new NewsIndexWorker(repo,embedding,index,usage).processOne(Instant.now().plusSeconds(60)).equals("SUCCEEDED"))throw new IllegalStateException("Index worker failed");
            // Production bean wiring uses the real default model contract. Without a key it can still report pending status.
            if(!context.getBean(NewsEvidenceSearch.class).search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),5,"bm25").status().equals("INDEXING"))throw new IllegalStateException("Production search bean did not preserve contract isolation");
            for(String mode:List.of("bm25","vector","hybrid")){
                var result=search.search("CAMT","revenue",NewsFixtures.NOW,NewsFixtures.NOW.minusSeconds(86400),5,mode);
                if(result.evidence().isEmpty()||!result.evidence().getFirst().text().contains("12.5%"))throw new IllegalStateException("Evidence search failed");
            }
            System.out.println("WSL_NEWS_PIPELINE_ACCEPTANCE_V1 profile=prod provider=synthetic embeddings=synthetic mysql=true opensearch=true checkpoint=true queue=true public=false");
        }
    }
}
