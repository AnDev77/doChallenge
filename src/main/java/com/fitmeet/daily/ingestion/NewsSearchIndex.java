package com.fitmeet.daily.ingestion;

import com.fitmeet.briefing.retrieval.opensearch.OpenSearchHttp;
import java.util.*;

/** Mutable news-only index. SEC and frozen Daily generations are never written here. */
public final class NewsSearchIndex {
    private final OpenSearchHttp http;private final NewsIndexContract contract;
    public NewsSearchIndex(OpenSearchHttp http,NewsIndexContract contract){this.http=http;this.contract=contract;}
    public NewsIndexContract contract(){return contract;}
    public OpenSearchHttp http(){return http;}
    public void ensure(){
        try {verifyMapping();return;}catch(IllegalStateException missing){if(!missing.getMessage().equals("OpenSearch HTTP 404"))throw missing;}
        var properties=new LinkedHashMap<String,Object>();
        for(String f:List.of("chunk_hash","content_hash","raw_hash","symbols","rights_reference","contract"))properties.put(f,Map.of("type","keyword"));
        for(String f:List.of("job_id","version_id","article_id","ordinal","fence"))properties.put(f,Map.of("type","long"));
        for(String f:List.of("published_at","fetched_at"))properties.put(f,Map.of("type","date_nanos"));
        properties.put("text",Map.of("type","text","analyzer","english","similarity","BM25"));
        properties.put("vector",Map.of("type","knn_vector","dimension",contract.dimensions(),"method",Map.of("name","hnsw","engine","lucene","space_type","cosinesimil")));
        try {http.request("PUT","/"+contract.index(),Map.of("settings",Map.of("number_of_shards",1,"number_of_replicas",0,"index.knn",true),"mappings",Map.of("dynamic","strict","_meta",Map.of("contract",contract.hash(),"model",contract.model(),"dimensions",contract.dimensions()),"properties",properties)));}
        catch(IllegalStateException race){if(!race.getMessage().equals("OpenSearch HTTP 400"))throw race;}
        verifyMapping();
    }
    private void verifyMapping(){
        var mapping=http.request("GET","/"+contract.index()+"/_mapping",null).path(contract.index()).path("mappings");
        if(!mapping.path("_meta").path("contract").asText().equals(contract.hash())||mapping.path("properties").path("vector").path("dimension").asInt()!=contract.dimensions())throw new IllegalStateException("NEWS_INDEX_CONTRACT_CHANGED");
    }
    public void put(NewsRepository.Job job,NewsRepository.Version version,List<NewsRepository.Chunk> chunks,List<String> symbols){
        ensure();var lines=new ArrayList<Object>();
        for(var chunk:chunks){
            lines.add(Map.of("index",Map.of("_id",id(job.id(),chunk.ordinal()),"version",job.fence(),"version_type","external_gte")));
            var body=new LinkedHashMap<String,Object>();
            body.put("job_id",job.id());body.put("version_id",version.id());body.put("article_id",version.articleId());body.put("ordinal",chunk.ordinal());body.put("fence",job.fence());
            body.put("chunk_hash",chunk.hash());body.put("content_hash",version.hash());body.put("raw_hash",version.article().rawSha256());
            body.put("symbols",symbols);body.put("rights_reference",version.rights());body.put("contract",contract.hash());
            body.put("published_at",version.article().publishedAt().toString());body.put("fetched_at",version.observedAt().toString());body.put("text",chunk.text());body.put("vector",chunk.vector());lines.add(body);
        }
        var response=http.bulk("/"+contract.index()+"/_bulk",lines);
        verifyBulk(response,chunks.size());
        http.request("POST","/"+contract.index()+"/_refresh",Map.of());
        var docs=http.request("POST","/"+contract.index()+"/_mget",Map.of("ids",chunks.stream().map(c->id(job.id(),c.ordinal())).toList())).path("docs");
        if(!docs.isArray()||docs.size()!=chunks.size())throw new IllegalStateException("NEWS_INDEX_INCOMPLETE");
        for(int n=0;n<chunks.size();n++){
            var doc=docs.get(n);var source=doc.path("_source");var chunk=chunks.get(n);
            if(!doc.path("found").asBoolean()||doc.path("_version").asLong()!=job.fence()||source.path("fence").asLong()!=job.fence()
                    ||!source.path("content_hash").asText().equals(version.hash())||!source.path("chunk_hash").asText().equals(chunk.hash())||!source.path("text").asText().equals(chunk.text())||!source.path("contract").asText().equals(contract.hash()))throw new IllegalStateException("NEWS_INDEX_INCOMPLETE");
        }
    }
    public static void verifyBulk(com.fasterxml.jackson.databind.JsonNode response,int expected){
        var items=response.path("items");if(response.path("errors").asBoolean(true)||!items.isArray()||items.size()!=expected)throw new IllegalStateException("NEWS_INDEX_PARTIAL_FAILURE");
        for(var item:items){var result=item.path("index");if(result.has("error")||!Set.of(200,201).contains(result.path("status").asInt()))throw new IllegalStateException("NEWS_INDEX_PARTIAL_FAILURE");}
    }
    public static String id(long job,int ordinal){return job+"-"+ordinal;}
}
