package com.fitmeet.daily;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.*;
import java.math.BigDecimal;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

/** Read-only provider adapter. Credentials never enter capture metadata or error messages. */
public final class AlpacaDataClient {
    public static final int MAX_RESPONSE_BYTES=2_000_000;
    public static final int MAX_CAPTURE_BYTES=20_000_000;
    private static final Set<String> SYMBOLS=Set.of("CAMT","SPCX","AVGO","QQQ","SPY");
    private final Gateway gateway;
    private final Clock clock;
    private final ObjectMapper json=JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
    @FunctionalInterface public interface Gateway { byte[] get(URI uri) throws IOException,InterruptedException; }
    public record RawPage(String endpoint,Instant fetchedAt,String sha256,byte[] bytes) {
        public RawPage { bytes=bytes.clone(); }
        @Override public byte[] bytes(){return bytes.clone();}
        @Override public String toString(){return "RawPage[endpoint="+endpoint+",sha256="+sha256+"]";}
    }
    public record Asset(String id,String symbol,String name,String exchange) {}
    public record Capture(List<MarketSession> calendar,List<MarketBar> bars,List<NewsArticle> news,List<RawPage> pages) {
        public Capture {calendar=List.copyOf(calendar);bars=List.copyOf(bars);news=List.copyOf(news);pages=List.copyOf(pages);}
        @Override public String toString(){return "Capture[pages="+pages.size()+",bars="+bars.size()+",news="+news.size()+"]";}
    }
    public AlpacaDataClient(Gateway gateway,Clock clock){this.gateway=Objects.requireNonNull(gateway);this.clock=Objects.requireNonNull(clock);}

    /** Only two fixed Alpaca hosts are reachable; redirects cannot forward API credentials. */
    public static Gateway authenticated(String keyId,String secret,boolean paper) {
        for(String value:Arrays.asList(keyId,secret))if(value==null||value.isBlank()||value.length()>1000||value.contains("\n")||value.contains("\r"))
            throw new IllegalArgumentException("Alpaca credentials are not configured");
        var http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
        String trading=paper?"paper-api.alpaca.markets":"api.alpaca.markets";
        return uri->{
            if(!"https".equals(uri.getScheme())||!Set.of("data.alpaca.markets",trading).contains(uri.getHost())
                    ||uri.getUserInfo()!=null||uri.getPort()!=-1||uri.getFragment()!=null)
                throw new IllegalArgumentException("Unsupported Alpaca endpoint");
            var request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(40)).header("APCA-API-KEY-ID",keyId)
                .header("APCA-API-SECRET-KEY",secret).header("Accept","application/json").GET().build();
            try {
                var response=http.send(request,HttpResponse.BodyHandlers.ofInputStream());
                try(var stream=response.body()) {
                    if(response.statusCode()!=200)throw new IOException("ALPACA_HTTP_"+response.statusCode());
                    var bytes=stream.readNBytes(MAX_RESPONSE_BYTES+1);
                    if(bytes.length>MAX_RESPONSE_BYTES)throw new IOException("ALPACA_RESPONSE_BOUND");
                    return bytes;
                }
            } catch(IOException error) {
                // Do not attach vendor bodies, requests, or credential-bearing causes to public logs.
                if(error.getMessage()!=null&&error.getMessage().matches("ALPACA_(HTTP_[0-9]{3}|RESPONSE_BOUND)"))throw error;
                throw new IOException("ALPACA_TRANSPORT_FAILURE");
            }
        };
    }

    public Asset asset(String symbol,boolean paper) throws IOException,InterruptedException {
        requireSymbol(symbol);var pages=new ArrayList<RawPage>();
        var node=fetch("https://"+(paper?"paper-api":"api")+".alpaca.markets/v2/assets/"+symbol,pages);
        if(!symbol.equals(text(node,"symbol"))||!"us_equity".equals(text(node,"class"))||!"active".equals(text(node,"status")))
            throw new IOException("ALPACA_ASSET_IDENTITY_MISMATCH");
        String id=text(node,"id");
        try {UUID.fromString(id);}catch(IllegalArgumentException error){throw new IOException("ALPACA_ASSET_SCHEMA");}
        return new Asset(id,symbol,text(node,"name"),text(node,"exchange"));
    }
    public List<MarketSession> calendar(LocalDate start,LocalDate end,boolean paper) throws IOException,InterruptedException {
        if(start==null||end==null||start.isAfter(end)||java.time.temporal.ChronoUnit.DAYS.between(start,end)>120)throw new IllegalArgumentException("Invalid calendar scope");
        var values=fetch("https://"+(paper?"paper-api":"api")+".alpaca.markets/v2/calendar?start="+start+"&end="+end,new ArrayList<>());
        if(!values.isArray()||values.size()>100)throw new IOException("ALPACA_CALENDAR_SCHEMA");var sessions=new TreeMap<LocalDate,MarketSession>();
        for(var item:values){var session=MarketSession.fromAlpaca(text(item,"date"),text(item,"open"),text(item,"close"));
            if(session.date().isBefore(start)||session.date().isAfter(end)||sessions.put(session.date(),session)!=null)throw new IOException("ALPACA_CALENDAR_SCOPE");}
        return List.copyOf(sessions.values());
    }

    /** No silent IEX/raw fallback, partial pagination success, or pre-listing ticker reuse. */
    public Capture capture(String symbol,String assetId,LocalDate validFrom,LocalDate start,LocalDate end,
            Instant newsStart,Instant newsEnd,String feed,String adjustment,boolean paper,int maxPages) throws IOException,InterruptedException {
        requireSymbol(symbol);
        if(assetId==null||!assetId.matches("[a-zA-Z0-9_.-]{1,128}")||start==null||end==null||start.isAfter(end)
                ||java.time.temporal.ChronoUnit.DAYS.between(start,end)>100||newsStart==null||newsEnd==null
                ||!newsStart.isBefore(newsEnd)||Duration.between(newsStart,newsEnd).compareTo(Duration.ofDays(8))>0
                ||feed==null||adjustment==null||!Set.of("sip","iex").contains(feed)||!Set.of("raw","split","all").contains(adjustment)||maxPages<1||maxPages>100)
            throw new IllegalArgumentException("Invalid Alpaca capture scope");
        if("SPCX".equals(symbol)&&(validFrom==null||validFrom.isBefore(LocalDate.of(2026,6,12))))
            throw new IllegalArgumentException("SPCX requires current issuer validity boundary");
        if(validFrom!=null&&start.isBefore(validFrom))start=validFrom;
        if(start.isAfter(end))throw new IllegalArgumentException("Capture precedes instrument validity");
        if(newsEnd.isAfter(clock.instant()))throw new IllegalArgumentException("Capture cannot request future news");
        var pages=new ArrayList<RawPage>();var calendar=new ArrayList<MarketSession>();
        var identity=fetch("https://"+(paper?"paper-api":"api")+".alpaca.markets/v2/assets/"+symbol,pages);
        if(!assetId.equals(text(identity,"id"))||!symbol.equals(text(identity,"symbol"))
                ||!"us_equity".equals(text(identity,"class"))||!"active".equals(text(identity,"status")))
            throw new IOException("ALPACA_ASSET_IDENTITY_MISMATCH");
        // Carry upcoming authoritative sessions so public freshness handles weekends/holidays without weekday guesses.
        LocalDate calendarEnd=end.plusDays(14);
        var cal=fetch("https://"+(paper?"paper-api":"api")+".alpaca.markets/v2/calendar?start="+start+"&end="+calendarEnd,pages);
        if(!cal.isArray()||cal.size()>100)throw new IOException("ALPACA_CALENDAR_SCHEMA");
        var dates=new HashSet<LocalDate>();
        for(var item:cal){
            var session=MarketSession.fromAlpaca(text(item,"date"),text(item,"open"),text(item,"close"));
            if(session.date().isBefore(start)||session.date().isAfter(calendarEnd)||!dates.add(session.date()))throw new IOException("ALPACA_CALENDAR_SCOPE");
            calendar.add(session);
        }
        calendar.sort(Comparator.comparing(MarketSession::date));
        var bars=new ArrayList<MarketBar>();var barDates=new HashSet<LocalDate>();
        Instant dayEnd=end.plusDays(1).atStartOfDay(MarketSession.NEW_YORK).toInstant().minusNanos(1);
        Instant barEnd=dayEnd.isAfter(newsEnd)?newsEnd:dayEnd;
        String base="https://data.alpaca.markets/v2/stocks/bars?symbols="+symbol+"&timeframe=1Day&start="
            +enc(start.atStartOfDay(MarketSession.NEW_YORK).toInstant().toString())+"&end="
            +enc(barEnd.toString())
            +"&feed="+feed+"&adjustment="+adjustment+"&asof="+end+"&limit=1000&sort=asc";
        String token=null;var seen=new HashSet<String>();
        for(int page=0;;page++){
            if(page>=maxPages)throw new IOException("ALPACA_BAR_PAGE_BOUND");
            var root=fetch(base+pageParam(token),pages);var values=root.get("bars");
            if(values==null||!values.isObject())throw new IOException("ALPACA_BAR_SCHEMA");
            var keys=values.fieldNames();while(keys.hasNext())if(!keys.next().equals(symbol))throw new IOException("ALPACA_BAR_SYMBOL_MISMATCH");
            var items=values.get(symbol);
            if(items!=null&&!items.isArray())throw new IOException("ALPACA_BAR_SCHEMA");
            if(items!=null)for(var item:items){
                Instant time=Instant.parse(text(item,"t"));LocalDate date=time.atZone(MarketSession.NEW_YORK).toLocalDate();
                if(!time.equals(date.atStartOfDay(MarketSession.NEW_YORK).toInstant())||!dates.contains(date)||!barDates.add(date))
                    throw new IOException("ALPACA_BAR_SESSION_MISMATCH");
                var raw=pages.getLast();
                bars.add(new MarketBar(symbol,assetId,date,feed,adjustment,decimal(item,"o"),decimal(item,"h"),decimal(item,"l"),
                    decimal(item,"c"),decimal(item,"v"),raw.fetchedAt(),raw.sha256()));
            }
            token=next(root,seen);if(token==null)break;
        }
        var articles=new LinkedHashMap<String,NewsArticle>();
        base="https://data.alpaca.markets/v1beta1/news?symbols="+symbol+"&start="+enc(newsStart.toString())+"&end="+enc(newsEnd.toString())
            +"&limit=50&include_content=true&sort=asc";
        token=null;seen.clear();
        for(int page=0;;page++){
            if(page>=maxPages)throw new IOException("ALPACA_NEWS_PAGE_BOUND");
            var root=fetch(base+pageParam(token),pages);var values=root.get("news");
            if(values==null||!values.isArray())throw new IOException("ALPACA_NEWS_SCHEMA");
            var raw=pages.getLast();
            for(var item:values){
                var symbols=new HashSet<String>();var tickers=item.get("symbols");
                if(tickers==null||!tickers.isArray())throw new IOException("ALPACA_NEWS_SCHEMA");
                for(var ticker:tickers){if(!ticker.isTextual())throw new IOException("ALPACA_NEWS_SCHEMA");symbols.add(ticker.textValue());}
                Instant published=Instant.parse(text(item,"created_at")),updated=Instant.parse(text(item,"updated_at"));
                // Endpoint is ordered/filtered by updated_at. A corrected older article is background, not new publication.
                if(!symbols.contains(symbol)||published.isAfter(newsEnd)||updated.isAfter(newsEnd)||updated.isAfter(raw.fetchedAt())
                        ||(published.isBefore(newsStart)&&updated.isBefore(newsStart)))throw new IOException("ALPACA_NEWS_SCOPE");
                var id=item.get("id");if(id==null||!id.isIntegralNumber()||id.bigIntegerValue().signum()<0)throw new IOException("ALPACA_NEWS_SCHEMA");
                var article=NewsArticle.create(id.asText(),text(item,"source"),URI.create(text(item,"url")),text(item,"headline"),
                    optionalText(item,"summary"),optionalText(item,"content"),symbols,published,updated,raw.fetchedAt(),raw.sha256());
                var prior=articles.putIfAbsent(article.sourceId(),article);
                if(prior!=null&&!prior.contentSha256().equals(article.contentSha256()))throw new IOException("ALPACA_NEWS_CHANGED_DURING_CAPTURE");
            }
            token=next(root,seen);if(token==null)break;
        }
        return new Capture(calendar,bars,new ArrayList<>(articles.values()),pages);
    }

    private JsonNode fetch(String url,List<RawPage> pages) throws IOException,InterruptedException {
        byte[] bytes=gateway.get(URI.create(url));
        if(bytes==null||bytes.length==0||bytes.length>MAX_RESPONSE_BYTES)throw new IOException("ALPACA_RESPONSE_BOUND");
        if(pages.stream().mapToLong(p->p.bytes.length).sum()+bytes.length>MAX_CAPTURE_BYTES)throw new IOException("ALPACA_CAPTURE_BYTE_BOUND");
        String hash=hash(bytes);JsonNode node;
        try {node=json.readTree(bytes);}catch(IOException error){throw new IOException("ALPACA_INVALID_JSON");}
        if(node==null)throw new IOException("ALPACA_INVALID_JSON");
        pages.add(new RawPage(URI.create(url).getPath(),clock.instant(),hash,bytes));return node;
    }
    static String hash(byte[] bytes){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(NoSuchAlgorithmException error){throw new IllegalStateException("SHA-256 unavailable",error);}
    }
    private static String next(JsonNode root,Set<String> seen) throws IOException {
        var node=root.get("next_page_token");if(node==null||node.isNull())return null;
        if(!node.isTextual()||node.asText().isBlank()||node.asText().length()>4096||!seen.add(node.asText()))throw new IOException("ALPACA_PAGE_TOKEN_INVALID");
        return node.asText();
    }
    private static String text(JsonNode node,String name) throws IOException {
        var value=node.get(name);if(value==null||!value.isTextual()||value.asText().isBlank())throw new IOException("ALPACA_REQUIRED_FIELD_"+name);
        return value.textValue();
    }
    private static String optionalText(JsonNode node,String name) throws IOException {
        var value=node.get(name);if(value==null||value.isNull())return "";
        if(!value.isTextual())throw new IOException("ALPACA_NEWS_SCHEMA");return value.textValue();
    }
    private static BigDecimal decimal(JsonNode node,String name) throws IOException {
        var value=node.get(name);if(value==null||!value.isNumber())throw new IOException("ALPACA_BAR_DECIMAL_SCHEMA");return value.decimalValue();
    }
    private static void requireSymbol(String symbol){if(symbol==null||!SYMBOLS.contains(symbol))throw new IllegalArgumentException("Unsupported daily instrument");}
    private static String pageParam(String token){return token==null?"":"&page_token="+enc(token);}
    private static String enc(String text){return URLEncoder.encode(text,StandardCharsets.UTF_8);}
}
