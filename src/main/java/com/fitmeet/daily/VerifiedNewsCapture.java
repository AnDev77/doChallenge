package com.fitmeet.daily;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Replays every original response through the provider parser; normalized manifest claims are not trusted. */
public record VerifiedNewsCapture(String manifestSha256,String inputSha256,boolean fixture,NewsCaptureMain.Scope scope,
        AlpacaDataClient.Capture capture,Instant asOf,String manifestJson) {
    private static final ObjectMapper JSON=JsonMapper.builder().addModule(new JavaTimeModule())
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();
    public static VerifiedNewsCapture read(Path directory,String manifestSha256,boolean allowFixture) throws Exception {
        byte[] bytes=raw(directory,manifestSha256);var root=JSON.readTree(bytes);
        if(!root.path("schemaVersion").asText().equals("alpaca-daily-capture-v1")||!root.path("inputVersion").asText().equals("alpaca-daily-input-v2")||!root.path("fixture").isBoolean()
                ||(root.path("fixture").asBoolean()&&!allowFixture))throw new IllegalArgumentException("Unsupported/fixture capture");
        var s=root.path("scope");
        var scope=NewsCaptureMain.Scope.parse(new String[]{required(s,"symbol"),required(s,"assetId"),
            s.path("validFrom").isNull()?"-":required(s,"validFrom"),required(s,"start"),required(s,"end"),
            required(s,"newsStart"),required(s,"newsEnd"),required(s,"feed"),required(s,"adjustment"),"unused",
            s.path("paper").asBoolean()?"paper":"live"});
        if(!s.path("paper").isBoolean())throw new IllegalArgumentException("Explicit provider environment required");
        var pages=root.path("pages");if(!pages.isArray()||pages.size()<4||pages.size()>202)throw new IllegalArgumentException("Capture page bound");
        var originals=new ArrayDeque<AlpacaDataClient.RawPage>();long total=0;Instant latest=Instant.EPOCH;
        for(var item:pages){
            String hash=required(item,"rawSha256");byte[] source=raw(directory,hash);total+=source.length;
            if(total>AlpacaDataClient.MAX_CAPTURE_BYTES)throw new IllegalArgumentException("Capture byte bound");
            Instant fetched=Instant.parse(required(item,"fetchedAt"));
            if(fetched.isAfter(Instant.now().plusSeconds(5)))throw new IllegalArgumentException("Future capture observation");
            latest=latest.isAfter(fetched)?latest:fetched;
            if(!required(item,"rawKey").equals(hash.substring(0,2)+"/"+hash+".json"))throw new IllegalArgumentException("Invalid raw key");
            originals.add(new AlpacaDataClient.RawPage(required(item,"endpoint"),fetched,hash,source));
        }
        var time=new AtomicReference<>(latest);Clock clock=new Clock(){
            public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;} public Instant instant(){return time.get();}};
        var client=new AlpacaDataClient(uri->{
            if(originals.isEmpty())throw new IOException("Missing original response");var page=originals.remove();
            if(!page.endpoint().equals(uri.getPath()))throw new IOException("Original endpoint order mismatch");
            if(page.fetchedAt().isBefore(time.get())&&originals.size()!=pages.size()-1)throw new IOException("Capture observation moved backwards");
            time.set(page.fetchedAt());return page.bytes();
        },clock);
        var capture=client.capture(scope.symbol(),scope.assetId(),scope.validFrom(),scope.start(),scope.end(),scope.newsStart(),scope.newsEnd(),
            scope.feed(),scope.adjustment(),scope.paper(),100);
        if(!originals.isEmpty())throw new IllegalArgumentException("Unused original responses");
        for(String field:List.of("calendar","bars","news")){
            var actual=JSON.valueToTree(switch(field){case "calendar"->capture.calendar();case "bars"->capture.bars();default->capture.news();});
            // Re-read both using the same decimal-node representation before comparing.
            var replayed=JSON.readTree(JSON.writeValueAsBytes(actual));var claimed=root.path(field).deepCopy();
            if(field.equals("news"))for(var array:List.of(replayed,claimed))for(var article:array){
                var sorted=JSON.createArrayNode();var symbols=new java.util.TreeSet<String>();article.path("symbols").forEach(sy->symbols.add(sy.asText()));symbols.forEach(sorted::add);
                ((com.fasterxml.jackson.databind.node.ObjectNode)article).set("symbols",sorted);
            }
            if(!replayed.equals(claimed))throw new IllegalArgumentException("Normalized capture mismatch: "+field);
        }
        String input=AlpacaDataClient.hash(NewsCaptureMain.JSON.writeValueAsBytes(NewsCaptureMain.semantic(scope,capture)));
        if(!input.equals(required(root,"inputSha256"))||!root.path("priceBasis").asText().equals("ALPACA_1DAY_CLOSE")
                ||!root.path("volumeBasis").asText().equals("ALPACA_1DAY_VOLUME_INCLUDES_EXTENDED_HOURS"))
            throw new IllegalArgumentException("Capture input/basis mismatch");
        return new VerifiedNewsCapture(manifestSha256,input,root.path("fixture").asBoolean(),scope,capture,latest,new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
    }
    private static byte[] raw(Path root,String hash) throws IOException {
        if(hash==null||!hash.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid raw digest");
        Path path=root.resolve(hash.substring(0,2)).resolve(hash+".json");
        if(Files.isSymbolicLink(path)||Files.isSymbolicLink(path.getParent())||Files.size(path)>AlpacaDataClient.MAX_CAPTURE_BYTES)
            throw new IOException("Invalid raw capture file");
        byte[] bytes=Files.readAllBytes(path);if(!AlpacaDataClient.hash(bytes).equals(hash))throw new IOException("Raw capture hash mismatch");return bytes;
    }
    private static String required(JsonNode node,String field){var value=node.get(field);
        if(value==null||!value.isTextual()||value.asText().isBlank())throw new IllegalArgumentException("Capture field missing: "+field);return value.asText();}
    @Override public String toString(){return "VerifiedNewsCapture[inputSha256="+inputSha256+",fixture="+fixture+"]";}
}
