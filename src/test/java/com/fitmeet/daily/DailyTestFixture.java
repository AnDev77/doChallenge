package com.fitmeet.daily;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;

final class DailyTestFixture {
    static final Instant NOW=Instant.parse("2026-10-30T00:00:00.123456789Z");
    static final String ASSET_ID="11111111-1111-4111-8111-111111111111";
    static DailyUsagePolicy usage(){var env=new StandardEnvironment();env.getPropertySources().addFirst(new MapPropertySource("fixture",Map.of(
        "app.daily.alpaca.contract-reference","synthetic-fixture-only","app.daily.alpaca.allowed-storage",true,
        "app.daily.alpaca.allowed-embedding",true,"app.daily.alpaca.allowed-llm-transfer",true,"app.daily.alpaca.allowed-public-display",true)));return new DailyUsagePolicy(env);}
    static DailyStore store(){
        var ds=new DriverManagerDataSource("jdbc:h2:mem:daily-"+UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1","sa","");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V8__daily_news_and_publications.sql")).execute(ds);
        return new DailyStore(new JdbcTemplate(ds),NewsCaptureMain.JSON,usage());
    }
    static NewsCaptureMain.Saved save(Path directory,String amount,String published,boolean fixture,boolean noNews) throws Exception {
        var json=NewsCaptureMain.JSON;var dates=LocalDate.of(2026,10,1).datesUntil(LocalDate.of(2026,10,30))
            .filter(d->d.getDayOfWeek()!=DayOfWeek.SATURDAY&&d.getDayOfWeek()!=DayOfWeek.SUNDAY).toList();
        var calendar=json.createArrayNode();var bars=json.createArrayNode();
        for(var date:dates){calendar.addObject().put("date",date.toString()).put("open","09:30").put("close","16:00");
            String price=date.equals(dates.getLast())?amount:"100";
            if(price==null)continue;
            bars.addObject().put("t",date.atStartOfDay(MarketSession.NEW_YORK).toInstant().toString()).put("o",new java.math.BigDecimal(price))
                .put("h",new java.math.BigDecimal(price)).put("l",new java.math.BigDecimal(price)).put("c",new java.math.BigDecimal(price)).put("v",date.equals(dates.getLast())?200:100);
        }
        for(String date:List.of("2026-10-30","2026-11-02"))calendar.addObject().put("date",date).put("open","09:30").put("close","16:00");
        var news=json.createArrayNode();if(!noNews)news.addObject().put("id",123).put("source","fixture-publisher").put("url","https://example.com/synthetic-article")
            .put("headline","Synthetic company update").put("summary","Revenue increased 12.5% after a company update.")
            .put("content","<p>Customers delayed some orders. This article is a synthetic test fixture.</p>")
            .put("created_at",published).put("updated_at",published).putArray("symbols").add("CAMT").add("SPY");
        var responses=new ArrayDeque<String>(List.of(json.createObjectNode().put("id",ASSET_ID).put("symbol","CAMT").put("class","us_equity").put("status","active").toString(),
            calendar.toString(),json.createObjectNode().set("bars",json.createObjectNode().set("CAMT",bars)).toString(),json.createObjectNode().set("news",news).toString()));
        var client=new AlpacaDataClient(uri->responses.remove().getBytes(StandardCharsets.UTF_8),Clock.fixed(NOW,ZoneOffset.UTC));
        var scope=new NewsCaptureMain.Scope("CAMT",ASSET_ID,null,dates.getFirst(),dates.getLast(),Instant.parse("2026-10-28T20:00:00Z"),Instant.parse("2026-10-29T23:50:00Z"),"sip","split",true);
        var capture=client.capture(scope.symbol(),scope.assetId(),null,scope.start(),scope.end(),scope.newsStart(),scope.newsEnd(),scope.feed(),scope.adjustment(),true,5);
        return NewsCaptureMain.save(directory,scope,capture,fixture);
    }
    static String seed(DailyStore store,Path directory) throws Exception{return store.importCapture(directory,save(directory,"110","2026-10-29T15:00:00Z",false,false).manifestSha256());}
    static DailyEvidenceSource evidence(DailyStore store){return input->{
        var values=new NewsEvidenceStore(store,input.inputSha256()).load(input.symbol(),input.asOf().truncatedTo(java.time.temporal.ChronoUnit.MICROS),10,null,100);
        var items=values.stream().map(e->new DailyEvidenceSource.Item("n-"+e.chunkId(),"NEWS","Synthetic company update","fixture-publisher",e.sourceUrl(),"news-"+e.documentId(),e.rawSha256(),e.acceptedAt(),e.fetchedAt(),"paragraph",e.text())).toList();
        return new DailyEvidenceSource.Selection("fixture-search","0".repeat(64),items);
    };}
    static String output(String input){
        try {var json=NewsCaptureMain.JSON;var data=json.readTree(input);var e=data.path("evidence").get(0);String id=e.path("id").asText();
            var root=json.createObjectNode().put("title","기업의 새 소식과 주가 흐름");var sections=root.putArray("sections");
            var news=sections.addObject().put("id","news").putArray("claims").addObject().put("text","보도에 따르면 매출이 {{source-"+id+"-0}} 증가했습니다.").put("kind","FACT").put("linkStrength","NONE");
            news.putArray("factIds").add("source-"+id+"-0");news.putArray("evidenceIds").add(id);news.putArray("quotes").addObject().put("evidenceId",id).put("text","Revenue increased 12.5% after a company update.");
            var price=sections.addObject().put("id","priceContext").putArray("claims").addObject().put("text","주가는 {{returnPct}} 올랐고, 회사 소식은 가능한 배경으로 볼 수 있어요.").put("kind","INTERPRETATION").put("linkStrength","POSSIBLE");
            price.putArray("factIds").add("returnPct");price.putArray("evidenceIds").add(id).add("m-calculation");price.putArray("quotes").addObject().put("evidenceId",id).put("text","Revenue increased 12.5% after a company update.");
            sections.addObject().put("id","background").putArray("claims");
            var risk=sections.addObject().put("id","risks").putArray("claims").addObject().put("text","일부 고객의 발주 지연도 보도됐어요.").put("kind","FACT").put("linkStrength","NONE");
            risk.putArray("factIds");risk.putArray("evidenceIds").add(id);risk.putArray("quotes").addObject().put("evidenceId",id).put("text","Customers delayed some orders.");
            var unknown=sections.addObject().put("id","unknowns").putArray("claims").addObject().put("text","개별 매매의 직접적인 원인은 기사만으로 확정하기 어려워요.").put("kind","UNKNOWN").put("linkStrength","INSUFFICIENT");
            unknown.putArray("factIds");unknown.putArray("evidenceIds");unknown.putArray("quotes");return root.toString();
        }catch(Exception error){throw new IllegalStateException(error);}
    }
}
