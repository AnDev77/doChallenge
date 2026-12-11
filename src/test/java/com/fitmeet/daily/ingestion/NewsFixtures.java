package com.fitmeet.daily.ingestion;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fitmeet.daily.DailyUsagePolicy;
import com.fitmeet.briefing.retrieval.opensearch.QueryEmbedding;
import java.time.*;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.springframework.core.env.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

public final class NewsFixtures {
    public static final Instant NOW=Instant.parse("2026-12-08T20:00:00Z");
    public static final ObjectMapper JSON=new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    public static DailyUsagePolicy usage(){var env=new StandardEnvironment();env.getPropertySources().addFirst(new MapPropertySource("synthetic",Map.of(
        "app.daily.alpaca.contract-reference","synthetic-news-local-only","app.daily.alpaca.allowed-storage",true,"app.daily.alpaca.allowed-embedding",true)));return new DailyUsagePolicy(env);}
    public static QueryEmbedding embedding(){return new QueryEmbedding(){public String model(){return "synthetic-news-test-v1";}public int dimensions(){return 3;}public float[] embed(String text,boolean document){return text.toLowerCase(Locale.ROOT).contains("risk")?new float[]{0,1,0}:new float[]{1,0,0};}};}
    public static NewsProvider.Page page(int id,String body,Instant updated,Instant fetched,String next,String...symbols) throws Exception {
        var root=JSON.createObjectNode();var articles=root.putArray("news");
        if(id>=0){var a=articles.addObject().put("id",id).put("source","synthetic-publisher").put("url","https://example.com/synthetic-news/"+id).put("headline","Synthetic company news").put("summary",body).put("content","<p>"+body+"</p>").put("created_at",NOW.minusSeconds(7200).toString()).put("updated_at",updated.toString());
            for(String symbol:symbols)a.withArray("symbols").add(symbol);}
        if(next==null)root.putNull("next_page_token");else root.put("next_page_token",next);
        return AlpacaNewsProvider.decode(JSON.writeValueAsBytes(root),fetched);
    }
    public static NewsRepository localRepository(){
        String url=System.getenv("MYSQL_TEST_URL");
        if(!"jdbc:mysql://127.0.0.1:13306/shockgraph_local_verify?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC".equals(url))throw new IllegalStateException("Dedicated local MySQL required");
        var ds=new DriverManagerDataSource(url,"sg_local_verify","local-test-only");Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        var repo=new NewsRepository(new JdbcTemplate(ds),JSON,usage());clear(repo);return repo;
    }
    public static void clear(NewsRepository repo){
        String database=repo.jdbc().queryForObject("SELECT DATABASE()",String.class);
        if(!Set.of("shockgraph_local_verify","shockgraph_news_acceptance").contains(database))throw new IllegalStateException("Not a local synthetic database");
        for(String table:List.of("news_index_chunk","news_index_job","news_article_symbol","news_article_version","news_article","news_ingest_page","news_collection_checkpoint","news_provider_budget","news_embedding_budget"))repo.jdbc().update("DELETE FROM "+table);
    }
    public static NewsCollectionService service(NewsRepository repo,NewsProvider provider,Instant now){return new NewsCollectionService(repo,provider,NewsIndexContract.of(embedding()),Clock.fixed(now,ZoneOffset.UTC),new NewsCollectionService.Config(Duration.ofHours(1),Duration.ofMinutes(30),Duration.ZERO,Duration.ofMinutes(2),Duration.ofMinutes(5),100));}
    public static void seed(NewsRepository repo,int id,String body) throws Exception {var page=page(id,body,NOW.minusSeconds(1800),NOW,null,"CAMT");service(repo,(a,b,c,d,e)->page,NOW).collect("CAMT");}
    public static void readyToRetry(NewsRepository repo){repo.jdbc().update("UPDATE news_index_job SET next_attempt_at=UTC_TIMESTAMP(6) WHERE state='RETRY_WAIT'");}
}
