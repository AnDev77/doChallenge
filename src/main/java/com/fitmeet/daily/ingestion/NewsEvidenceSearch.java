package com.fitmeet.daily.ingestion;

import com.fitmeet.daily.*;
import com.fitmeet.briefing.retrieval.opensearch.*;
import java.time.*;
import java.util.*;

/** Internal, read-only evidence tool. Source/rights/observed version are authoritative, never _source alone. */
public final class NewsEvidenceSearch {
    public record Evidence(long articleId,long versionId,String chunkId,String publisher,String title,String url,Instant publishedAt,Instant fetchedAt,String text,String contentSha256) {}
    public record Result(String status,int pending,int failed,int restricted,List<Evidence> evidence) {}
    private final NewsRepository repo;private final NewsSearchIndex index;private final QueryEmbedding embedding;private final DailyUsagePolicy usage;
    public NewsEvidenceSearch(NewsRepository repo,NewsSearchIndex index,QueryEmbedding embedding,DailyUsagePolicy usage){this.repo=repo;this.index=index;this.embedding=embedding;this.usage=usage;}
    public NewsIndexContract contract(){return index.contract();}
    public Result search(String symbol,String query,Instant asOf,Instant from,int topK,String mode){
        if(query==null||query.isBlank()||query.length()>500||topK<1||topK>30||asOf==null||from==null||!from.isBefore(asOf)||Duration.between(from,asOf).compareTo(Duration.ofDays(31))>0||!Set.of("bm25","vector","hybrid").contains(mode))throw new IllegalArgumentException("Invalid news search scope");
        usage.require("storage");var eligible=repo.eligible(symbol,from,asOf,index.contract());
        int failed=(int)eligible.stream().filter(e->"FAILED".equals(e.state())).count(),restricted=repo.restricted(symbol,from,asOf);
        int pending=(int)eligible.stream().filter(e->!Set.of("SUCCEEDED","FAILED").contains(e.state()==null?"MISSING":e.state())).count();var ready=eligible.stream().filter(e->"SUCCEEDED".equals(e.state())).map(NewsRepository.Eligible::versionId).toList();
        if(ready.isEmpty())return new Result(pending>0?"INDEXING":failed>0?"INDEX_FAILED":restricted>0?"SOURCE_RESTRICTED":"NO_RESULTS",pending,failed,restricted,List.of());
        // IDs are scoped by authoritative DB ticker links, including links observed after an earlier index build.
        var filters=List.of(Map.of("terms",Map.of("version_id",ready)),Map.of("range",Map.of("published_at",Map.of("gte",from.toString(),"lte",asOf.toString()))),Map.of("range",Map.of("fetched_at",Map.of("lte",asOf.toString()))));
        var hits=new LinkedHashMap<Long,com.fasterxml.jackson.databind.JsonNode>();var ranks=new ArrayList<List<Long>>();
        if(!mode.equals("vector"))ranks.add(candidates(Map.of("bool",Map.of("filter",filters,"must",List.of(Map.of("match",Map.of("text",query))))),hits));
        if(!mode.equals("bm25")){
            usage.require("embedding");var vector=embedding.embed(query,false);NewsRepository.vector(vector,index.contract().dimensions());
            ranks.add(candidates(Map.of("knn",Map.of("vector",Map.of("vector",vector,"k",100,"filter",Map.of("bool",Map.of("filter",filters))))),hits));
        }
        var allowedNow=new HashSet<>(repo.eligible(symbol,from,asOf,index.contract()).stream().filter(e->"SUCCEEDED".equals(e.state())).map(NewsRepository.Eligible::versionId).toList());
        var result=new ArrayList<Evidence>();
        for(long rank:ReciprocalRankFusion.rank(ranks,60)){
            var source=hits.get(rank);long versionId=source.path("version_id").asLong();if(!allowedNow.contains(versionId))continue;
            var v=repo.version(versionId);if(!repo.linked(v,symbol,asOf))continue;long jobId=source.path("job_id").asLong();int ordinal=source.path("ordinal").asInt(-1);
            var job=repo.jdbc().queryForMap("SELECT completed_fence,contract_sha256 FROM news_index_job WHERE id=? AND version_id=? AND state='SUCCEEDED'",jobId,versionId);
            var texts=DailyStore.chunks(v.article());
            if(ordinal<0||ordinal>=texts.size()||!source.path("text").asText().equals(texts.get(ordinal))||!source.path("chunk_hash").asText().equals(com.fitmeet.briefing.retrieval.EligibleEvidenceStore.sha256(texts.get(ordinal)))
                    ||!source.path("content_hash").asText().equals(v.hash())||!source.path("raw_hash").asText().equals(v.article().rawSha256())||!source.path("rights_reference").asText().equals(v.rights())
                    ||source.path("fence").asLong()!=((Number)job.get("completed_fence")).longValue()||!index.contract().hash().equals(job.get("contract_sha256"))
                    ||!Instant.parse(source.path("published_at").asText()).equals(v.article().publishedAt())||!Instant.parse(source.path("fetched_at").asText()).equals(v.observedAt()))throw new IllegalStateException("NEWS_SEARCH_SOURCE_MISMATCH");
            result.add(new Evidence(v.articleId(),v.id(),NewsSearchIndex.id(jobId,ordinal),v.article().publisher(),v.article().headline(),v.article().canonicalUrl().toString(),v.article().publishedAt(),v.observedAt(),texts.get(ordinal),v.hash()));
            if(result.size()==topK)break;
        }
        return new Result(pending+failed+restricted>0?"PARTIAL":result.isEmpty()?"NO_RESULTS":"READY",pending,failed,restricted,List.copyOf(result));
    }
    private List<Long> candidates(Object query,Map<Long,com.fasterxml.jackson.databind.JsonNode> values){
        var hits=index.http().request("POST","/"+index.contract().index()+"/_search",Map.of("size",100,"query",query)).path("hits").path("hits");
        var rank=new ArrayList<Long>();for(var hit:hits){var source=hit.path("_source");long key=source.path("job_id").asLong()*1000+source.path("ordinal").asInt();values.putIfAbsent(key,source);rank.add(key);}return rank;
    }
}
