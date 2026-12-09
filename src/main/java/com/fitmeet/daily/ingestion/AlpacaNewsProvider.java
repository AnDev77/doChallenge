package com.fitmeet.daily.ingestion;

import com.fitmeet.daily.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.DoubleSupplier;

public final class AlpacaNewsProvider implements NewsProvider {
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON=com.fasterxml.jackson.databind.json.JsonMapper.builder()
        .enable(com.fasterxml.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
    public static final class Failure extends IOException {
        private final Instant retryAt;
        public Failure(String code,Instant retryAt){super(code);this.retryAt=retryAt;}
        public Instant retryAt(){return retryAt;}
    }
    private final AlpacaDataClient.BudgetGateway gateway;
    private final ProviderRequestBudget quota;private final Clock clock;private final DoubleSupplier random;
    public AlpacaNewsProvider(AlpacaDataClient.BudgetGateway gateway,ProviderRequestBudget quota,Clock clock,DoubleSupplier random){this.gateway=gateway;this.quota=quota;this.clock=clock;this.random=random;}
    public Page fetch(String symbol,Instant from,Instant to,String cursor,Instant deadline) throws IOException,InterruptedException {
        NewsRepository.symbol(symbol);
        if(!from.isBefore(to)||to.isAfter(clock.instant())||Duration.between(from,to).compareTo(Duration.ofDays(8))>0||cursor!=null&&(cursor.isBlank()||cursor.length()>4096))throw new IllegalArgumentException("Invalid news provider scope");
        String url="https://data.alpaca.markets/v1beta1/news?symbols="+symbol+"&start="+enc(from.toString())+"&end="+enc(to.toString())+"&limit=50&include_content=true&sort=asc"+(cursor==null?"":"&page_token="+enc(cursor));
        for(int attempt=0;;attempt++){
            quota.acquire(deadline);
            try {
                Duration left=Duration.between(clock.instant(),deadline);if(left.isZero()||left.isNegative())throw new Failure("NEWS_COLLECTION_DEADLINE",null);
                byte[] raw=gateway.get(URI.create(url),left.compareTo(Duration.ofSeconds(15))<0?left:Duration.ofSeconds(15));
                Page page=decode(raw,clock.instant());
                for(var a:page.articles())if(!a.symbols().contains(symbol)||a.updatedAt().isBefore(from)||a.updatedAt().isAfter(to))throw new Failure("NEWS_PROVIDER_SCOPE",null);
                return page;
            }catch(IOException error){
                if(error instanceof Failure)throw error;
                boolean retry=error instanceof AlpacaResponseException response?(response.status()==429||response.status()>=500):Set.of("ALPACA_TRANSPORT_FAILURE","ALPACA_BODY_DEADLINE").contains(error.getMessage());
                if(!retry)throw error;
                Instant pause=clock.instant().plusMillis((long)(Math.max(0,Math.min(1,random.getAsDouble()))*1000*(1L<<attempt)));
                if(error instanceof AlpacaResponseException response&&response.status()==429){Instant specified=retryAfter(response.retryAfter(),clock.instant());if(specified!=null&&specified.isAfter(pause))pause=specified;}
                quota.cooldown(pause);
                if(attempt>=3)throw new Failure("NEWS_PROVIDER_RETRIES_EXHAUSTED",pause);
                if(!pause.isBefore(deadline))throw new Failure("NEWS_PROVIDER_COOLDOWN",pause);
            }
        }
    }
    public static Instant retryAfter(String value,Instant now){
        if(value==null)return null;
        try {long seconds=Long.parseLong(value);if(seconds<0)return null;try{return now.plusSeconds(seconds);}catch(RuntimeException tooLarge){return Instant.MAX;}}
        catch(RuntimeException e){try{var time=ZonedDateTime.parse(value,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();return time.isAfter(now)?time:now;}catch(RuntimeException ignored){return null;}}
    }
    public static Page decode(byte[] raw,Instant fetchedAt) throws IOException {
        if(raw==null||raw.length==0||raw.length>AlpacaDataClient.MAX_RESPONSE_BYTES)throw new Failure("NEWS_RESPONSE_BOUND",null);
        try {
            var root=JSON.readTree(raw);var values=root.get("news");if(values==null||!values.isArray()||values.size()>50)throw new IllegalArgumentException();
            var articles=new ArrayList<NewsArticle>();String rawHash=NewsRepository.sha(raw);
            for(var a:values){
                if(!a.path("id").isIntegralNumber()||a.path("id").bigIntegerValue().signum()<0||!a.path("symbols").isArray())throw new IllegalArgumentException();
                var symbols=new HashSet<String>();for(var ticker:a.path("symbols")){if(!ticker.isTextual())throw new IllegalArgumentException();symbols.add(ticker.asText());}
                articles.add(NewsArticle.create(a.path("id").asText(),text(a,"source",false),URI.create(text(a,"url",false)),text(a,"headline",false),text(a,"summary",true),text(a,"content",true),symbols,Instant.parse(text(a,"created_at",false)),Instant.parse(text(a,"updated_at",false)),fetchedAt,rawHash));
            }
            var next=root.get("next_page_token");String cursor=next==null||next.isNull()?null:next.isTextual()?next.asText():"";
            if(cursor!=null&&(cursor.isBlank()||cursor.length()>4096))throw new IllegalArgumentException();
            return new Page(articles,cursor,raw,fetchedAt);
        }catch(IOException|RuntimeException e){throw new Failure("NEWS_PROVIDER_SCHEMA",null);}
    }
    private static String text(com.fasterxml.jackson.databind.JsonNode node,String key,boolean optional){var value=node.get(key);if(optional&&(value==null||value.isNull()))return "";if(value==null||!value.isTextual()||!optional&&value.asText().isBlank())throw new IllegalArgumentException();return value.asText();}
    private static String enc(String value){return URLEncoder.encode(value,StandardCharsets.UTF_8);}
}
