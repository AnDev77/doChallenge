package com.fitmeet.briefing.retrieval.opensearch;

import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import java.util.*;

/** Reuses computations, never old source evidence: exact text, model and dimensions must match. */
public final class FrozenDocumentEmbeddings {
    public record Source(String index,String manifest) {
        public Source {
            if(index==null||!index.matches("sg-briefing-[a-z0-9-]{1,100}")||manifest==null||!manifest.matches("[a-f0-9]{64}"))
                throw new IllegalArgumentException("Invalid registered embedding source");
        }
    }
    private final OpenSearchHttp http;
    private final QueryEmbedding embedding;
    private final String symbol;
    private final List<Source> sources=new ArrayList<>();
    private final Map<String,float[]> memo=new HashMap<>();
    private int reused,generated;

    FrozenDocumentEmbeddings(OpenSearchHttp http,QueryEmbedding embedding,String symbol,List<Source> candidates) {
        if(candidates.size()>3) throw new IllegalArgumentException("At most three registered generations");
        this.http=http;this.embedding=embedding;this.symbol=symbol;
        for(var source:candidates) {
            var meta=metadata(source.index());
            if(!meta.path("embedding_model").asText().equals(embedding.model())||meta.path("dimensions").asInt()!=embedding.dimensions()) continue;
            verify(source,meta);sources.add(source);
        }
    }
    private com.fasterxml.jackson.databind.JsonNode metadata(String index) {
        return http.request("GET","/"+index+"/_mapping",null).path(index).path("mappings").path("_meta");
    }
    private void verify(Source source,com.fasterxml.jackson.databind.JsonNode meta) {
        var settings=http.request("GET","/"+source.index()+"/_settings?flat_settings=true",null).path(source.index()).path("settings");
        if(!meta.path("ready").asBoolean()||meta.path("schema").asInt()!=1||!meta.path("symbol").asText().equals(symbol)
                ||!meta.path("manifest_sha256").asText().equals(source.manifest())||!settings.path("index.blocks.write").asBoolean()
                ||!meta.path("embedding_model").asText().equals(embedding.model())||meta.path("dimensions").asInt()!=embedding.dimensions())
            throw new IllegalStateException("Registered embedding source is not frozen or has changed");
    }
    float[] embed(String text) {
        String hash=EligibleEvidenceStore.sha256(text);
        if(memo.containsKey(hash)){reused++;return memo.get(hash);}
        for(var source:sources) {
            var hits=http.request("POST","/"+source.index()+"/_search",Map.of("size",1,
                "_source",List.of("text_hash","text","vector"),"query",Map.of("term",Map.of("text_hash",hash)))).path("hits").path("hits");
            if(!hits.isArray()) throw new IllegalStateException("Invalid cached embedding response");
            if(hits.isEmpty()) continue;
            var row=hits.get(0).path("_source");var vector=row.path("vector");
            if(!row.path("text_hash").asText().equals(hash)||!row.path("text").asText().equals(text)
                    ||!EligibleEvidenceStore.sha256(row.path("text").asText()).equals(hash))
                throw new IllegalStateException("Cached embedding text hash mismatch");
            if(!vector.isArray()||vector.size()!=embedding.dimensions()) throw new IllegalStateException("Cached embedding dimension mismatch");
            var values=new float[vector.size()];
            for(int i=0;i<values.length;i++) {
                if(!vector.get(i).isNumber()||!Float.isFinite(vector.get(i).floatValue())) throw new IllegalStateException("Invalid cached embedding value");
                values[i]=vector.get(i).floatValue();
            }
            remember(hash,values);reused++;return values;
        }
        var values=embedding.embed(text,true);remember(hash,values);generated++;return values;
    }
    private void remember(String hash,float[] values){if(memo.size()<512)memo.put(hash,values);}
    void verifyFrozen(){for(var source:sources)verify(source,metadata(source.index()));}
    int reused(){return reused;}
    int generated(){return generated;}
}
