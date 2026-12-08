package com.fitmeet.daily;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.nio.file.Path;
import java.time.*;
import java.util.*;

/** Standalone read-only capture inside the same verified ECR image, without Spring/DB startup. */
public final class NewsCaptureMain {
    static final ObjectMapper JSON=JsonMapper.builder().addModule(new JavaTimeModule()).enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
    public record Scope(String symbol,String assetId,LocalDate validFrom,LocalDate start,LocalDate end,
            Instant newsStart,Instant newsEnd,String feed,String adjustment,boolean paper) {
        public static Scope parse(String[] args){
            if(args.length!=11)throw new IllegalArgumentException("Expected symbol asset-uuid valid-from start end news-start news-end feed adjustment output-directory paper|live");
            UUID.fromString(args[1]);
            if(!Set.of("paper","live").contains(args[10]))throw new IllegalArgumentException("Explicit Alpaca trading environment required");
            return new Scope(args[0],args[1],args[2].equals("-")?null:LocalDate.parse(args[2]),LocalDate.parse(args[3]),LocalDate.parse(args[4]),
                Instant.parse(args[5]),Instant.parse(args[6]),args[7],args[8],args[10].equals("paper"));
        }
    }
    public record Saved(String manifestSha256,String manifestKey,String inputSha256,int pages,int bars,int news) {}
    public static void main(String[] args) throws Exception {
        try {
            if(args.length==3&&args[0].equals("latest")){
                var env=System.getenv();boolean paper=!"live".equals(env.getOrDefault("ALPACA_TRADING_ENVIRONMENT","paper"));
                var client=new AlpacaDataClient(AlpacaDataClient.authenticated(env.get("ALPACA_API_KEY_ID"),env.get("ALPACA_API_SECRET_KEY"),paper),Clock.systemUTC());
                var saved=captureLatest(client,args[1],Path.of(args[2]),Clock.systemUTC(),paper);
                System.out.printf("ALPACA_CAPTURE_V1 symbol=%s manifestSha256=%s inputSha256=%s pages=%d bars=%d news=%d%n",args[1],saved.manifestSha256(),saved.inputSha256(),saved.pages(),saved.bars(),saved.news());return;
            }
            var scope=Scope.parse(args);var env=System.getenv();
            var client=new AlpacaDataClient(AlpacaDataClient.authenticated(env.get("ALPACA_API_KEY_ID"),env.get("ALPACA_API_SECRET_KEY"),scope.paper()),Clock.systemUTC());
            var capture=client.capture(scope.symbol(),scope.assetId(),scope.validFrom(),scope.start(),scope.end(),scope.newsStart(),scope.newsEnd(),scope.feed(),scope.adjustment(),scope.paper(),40);
            var saved=save(Path.of(args[9]),scope,capture,false);
            System.out.printf("ALPACA_CAPTURE_V1 symbol=%s manifestSha256=%s inputSha256=%s pages=%d bars=%d news=%d%n",
                scope.symbol(),saved.manifestSha256(),saved.inputSha256(),saved.pages(),saved.bars(),saved.news());
        } catch(Exception error) {
            // Raw HTTP/model text and secrets must not reach GitHub logs via an exception chain.
            String code=error.getMessage();
            System.err.println("ALPACA_CAPTURE_FAILED "+(code!=null&&code.matches("ALPACA_[A-Z0-9_]+")?code:error.getClass().getSimpleName()));
            System.exit(1);
        }
    }
    static Saved captureLatest(AlpacaDataClient client,String symbol,Path directory,Clock clock,boolean paper) throws Exception {
        if(!Set.of("CAMT","SPCX","AVGO","QQQ","SPY").contains(symbol))throw new IllegalArgumentException("Unsupported daily symbol");
        Instant cutoff=clock.instant().minusSeconds(900);var today=cutoff.atZone(MarketSession.NEW_YORK).toLocalDate();
        var calendar=client.calendar(today.minusDays(15),today,paper);
        var completed=calendar.stream().filter(s->!s.closesAt().isAfter(cutoff)).toList();
        if(completed.size()<2)throw new IllegalStateException("ALPACA_COMPLETED_SESSIONS_MISSING");
        var session=completed.getLast();var previous=completed.get(completed.size()-2);var asset=client.asset(symbol,paper);
        String name=asset.name().toLowerCase(Locale.ROOT);
        boolean identity=switch(symbol){case "CAMT"->name.contains("camtek");case "SPCX"->name.contains("space exploration technologies")||name.contains("spacex");
            case "AVGO"->name.contains("broadcom");case "QQQ"->name.contains("invesco")&&name.contains("qqq");case "SPY"->name.contains("spdr")&&name.contains("500");default->false;};
        if(!identity)throw new IllegalStateException("ALPACA_CURRENT_ISSUER_NAME_MISMATCH");
        LocalDate validFrom=symbol.equals("SPCX")?LocalDate.of(2026,6,12):null;
        var scope=new Scope(symbol,asset.id(),validFrom,session.date().minusDays(60),session.date(),previous.closesAt(),cutoff,"sip","split",paper);
        var capture=client.capture(symbol,scope.assetId(),validFrom,scope.start(),scope.end(),scope.newsStart(),scope.newsEnd(),"sip","split",paper,40);
        var saved=save(directory,scope,capture,false);
        var summary=JSON.createObjectNode().put("symbol",symbol).put("manifestSha256",saved.manifestSha256()).put("inputSha256",saved.inputSha256()).put("sessionDate",session.date().toString());
        java.nio.file.Files.createDirectories(directory);java.nio.file.Files.writeString(directory.resolve(symbol+"-capture.json"),summary.toString());return saved;
    }
    static Saved save(Path directory,Scope scope,AlpacaDataClient.Capture capture,boolean fixture) throws Exception {
        var store=new RawNewsCaptureStore();var pages=JSON.createArrayNode();
        var hashes=new HashSet<String>();for(var page:capture.pages()){
            String key=store.save(directory,page);hashes.add(page.sha256());
            var node=pages.addObject();node.put("endpoint",page.endpoint());node.put("fetchedAt",page.fetchedAt().toString());
            node.put("rawSha256",page.sha256());node.put("rawKey",key);
        }
        if(capture.bars().stream().anyMatch(bar->!hashes.contains(bar.rawSha256()))
                ||capture.news().stream().anyMatch(news->!hashes.contains(news.rawSha256())))
            throw new IllegalArgumentException("Capture contains detached normalized data");
        var semantic=semantic(scope,capture);
        String inputHash=AlpacaDataClient.hash(JSON.writeValueAsBytes(semantic));
        var manifest=JSON.createObjectNode();manifest.put("schemaVersion","alpaca-daily-capture-v1").put("inputVersion","alpaca-daily-input-v2");manifest.put("fixture",fixture);
        manifest.put("inputSha256",inputHash);manifest.set("scope",JSON.valueToTree(scope));manifest.set("pages",pages);
        manifest.put("priceBasis","ALPACA_1DAY_CLOSE");manifest.put("volumeBasis","ALPACA_1DAY_VOLUME_INCLUDES_EXTENDED_HOURS");
        manifest.set("calendar",JSON.valueToTree(capture.calendar()));manifest.set("bars",JSON.valueToTree(capture.bars()));
        manifest.set("news",JSON.valueToTree(capture.news()));byte[] bytes=JSON.writeValueAsBytes(manifest);
        String hash=AlpacaDataClient.hash(bytes);String key=store.save(directory,new AlpacaDataClient.RawPage("manifest",Instant.EPOCH,hash,bytes));
        return new Saved(hash,key,inputHash,capture.pages().size(),capture.bars().size(),capture.news().size());
    }
    static com.fasterxml.jackson.databind.node.ObjectNode semantic(Scope scope,AlpacaDataClient.Capture capture) {
        // Stable identity excludes fetch time/raw transport formatting; real corrections create new input versions.
        var semantic=JSON.createObjectNode();semantic.put("schemaVersion","alpaca-daily-input-v2");
        var scopeIdentity=(com.fasterxml.jackson.databind.node.ObjectNode)JSON.valueToTree(scope);scopeIdentity.remove("newsEnd");
        semantic.set("scope",scopeIdentity);semantic.set("calendar",JSON.valueToTree(capture.calendar().stream().sorted(Comparator.comparing(MarketSession::date)).toList()));
        var prices=semantic.putArray("bars");
        for(var bar:capture.bars().stream().sorted(Comparator.comparing(MarketBar::sessionDate)).toList()){
            var value=(com.fasterxml.jackson.databind.node.ObjectNode)JSON.valueToTree(bar);
            value.remove(List.of("fetchedAt","rawSha256"));
            for(String field:List.of("open","high","low","close","volume"))value.put(field,value.get(field).decimalValue().stripTrailingZeros().toPlainString());
            prices.add(value);
        }
        var versions=semantic.putArray("newsVersions");capture.news().stream().map(NewsArticle::contentSha256).sorted().forEach(versions::add);
        return semantic;
    }
    private NewsCaptureMain() {}
}
