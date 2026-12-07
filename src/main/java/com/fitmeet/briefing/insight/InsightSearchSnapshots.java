package com.fitmeet.briefing.insight;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;
import com.fitmeet.briefing.retrieval.opensearch.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** One DB registry entry selects a frozen generation for this document; never switches a process-wide index. */
@Component
public class InsightSearchSnapshots implements InsightEvidenceSource {
    private final JdbcTemplate jdbc; private final Environment env; private final ObjectMapper mapper;
    public InsightSearchSnapshots(JdbcTemplate jdbc,Environment env,ObjectMapper mapper){this.jdbc=jdbc;this.env=env;this.mapper=mapper;}
    private OpenSearchHttp http(){return new OpenSearchHttp(env.getRequiredProperty("app.briefing.search.endpoint"),env.getProperty("OPENSEARCH_USERNAME",""),env.getProperty("OPENSEARCH_PASSWORD",""),mapper);}
    OpenSearchEvidenceSearch search(String index,String mode){return new OpenSearchEvidenceSearch(http(),new EligibleEvidenceStore(jdbc),
        new GeminiQueryEmbedding(env.getProperty("GEMINI_API_KEY",""),mapper),index,mode,50);}
    com.fasterxml.jackson.databind.JsonNode metadata(String index){return http().request("GET","/"+index+"/_mapping",null).path(index).path("mappings").path("_meta");}

    public String build(long documentId,Instant asOf,int days) {
        var source=source(documentId); asOf=asOf.truncatedTo(ChronoUnit.MICROS);
        if(asOf.isBefore(source.fetched())||asOf.isBefore(source.accepted())||asOf.isAfter(Instant.now())) throw new IllegalArgumentException("Invalid snapshot cutoff");
        var eligible=new EligibleEvidenceStore(jdbc).load(source.symbol(),asOf,days,null,20001);
        if(eligible.stream().noneMatch(e->e.documentId()==documentId)) throw new IllegalStateException("Requested document absent from search snapshot");
        String id=UUID.randomUUID().toString(),index="sg-briefing-"+source.symbol().toLowerCase(Locale.ROOT)+"-"+id;
        var previous=jdbc.query("SELECT index_name,manifest_sha256 FROM insight_search_snapshot WHERE symbol=? ORDER BY created_at DESC LIMIT 3",
            (rs,n)->new FrozenDocumentEmbeddings.Source(rs.getString(1),rs.getString(2)),source.symbol());
        search(index,"hybrid").build(source.symbol(),asOf,days,previous);
        var meta=metadata(index);
        jdbc.update("INSERT INTO insight_search_snapshot(id,document_id,symbol,index_name,as_of,days,manifest_sha256,created_at) VALUES(?,?,?,?,?,?,?,?)",
            id,documentId,source.symbol(),index,LocalDateTime.ofInstant(asOf,ZoneOffset.UTC),days,meta.path("manifest_sha256").asText(),LocalDateTime.now(ZoneOffset.UTC));
        return id;
    }
    @Override public Snapshot select(long documentId) {
        return select(documentId,env.getRequiredProperty("app.insight.operator.snapshot-id"));
    }
    /** Reuse the latest frozen generation for this immutable document; verify it again when selected. */
    public String reuseOrBuild(long documentId, Instant asOf, int days) {
        var existing=jdbc.query("SELECT id FROM insight_search_snapshot WHERE document_id=? AND days=? ORDER BY created_at DESC LIMIT 1",
            (rs,n)->rs.getString(1),documentId,days);
        return existing.isEmpty()?build(documentId,asOf,days):existing.getFirst();
    }
    @Override public Snapshot select(long documentId,String id) {
        var rows=jdbc.query("SELECT index_name,as_of,days,manifest_sha256 FROM insight_search_snapshot WHERE id=? AND document_id=?",
            (rs,n)->new Row(rs.getString(1),rs.getObject(2,LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getInt(3),rs.getString(4)),id,documentId);
        if(rows.size()!=1) throw new IllegalStateException("No registered snapshot for requested document");
        var row=rows.getFirst(); var source=source(documentId);
        var meta=metadata(row.index());
        if(!row.manifest().equals(meta.path("manifest_sha256").asText())) throw new IllegalStateException("Registered search manifest changed");
        var found=new LinkedHashMap<Long,Evidence>(); var search=search(row.index(),"hybrid");
        for(String topic:source.symbol().equals("SPCX")?List.of(
            "사업 및 연결 범위 business segment operating results xAI acquisition common control retrospectively restated consolidated comparability",
            "경영진 전망 management outlook guidance expectations capital investment data centers",
            "위험 불확실성 risks uncertainty financing liquidity cash flows launch regulatory acquisitions merger consolidation comparability"):
            List.of("사업 변화 매출 수익성 business operating results demand segment performance",
            "경영진 전망 가이던스 management outlook guidance expectations backlog sales pipeline",
            "위험 불확실성 risks uncertainty forward-looking statements actual results differ materially supply chain export restrictions merger consolidation comparability")) {
            var results=search.searchDocument(source.symbol(),topic,row.asOf(),row.days(),8,documentId).stream()
                .filter(e->!bareHeading(e.text())).limit(6).toList();
            if(results.stream().noneMatch(e->e.documentId()==documentId)) throw new IllegalStateException("Topic search returned no evidence from requested filing");
            for(var e:results) if(e.documentId()==documentId) found.putIfAbsent(e.chunkId(),e);
        }
        if(found.isEmpty()) throw new IllegalStateException("No topic evidence from requested filing");
        return new Snapshot(id,row.index(),row.manifest(),row.asOf(),List.copyOf(found.values()));
    }
    static boolean bareHeading(String text) {
        return text.trim().toLowerCase(Locale.ROOT).replaceAll("[-–—:.;]"," ").replaceAll("\\s+"," ").trim()
            .matches("forward looking (?:statements|expectations)|risk factors|risks and uncertainties");
    }
    public com.fasterxml.jackson.databind.JsonNode evaluate(long documentId,com.fasterxml.jackson.databind.JsonNode cases) {
        String id=env.getRequiredProperty("app.insight.operator.snapshot-id");
        var row=jdbc.query("SELECT index_name,as_of,days,manifest_sha256 FROM insight_search_snapshot WHERE id=? AND document_id=?",
            (rs,n)->new Row(rs.getString(1),rs.getObject(2,LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getInt(3),rs.getString(4)),id,documentId)
            .stream().findFirst().orElseThrow(()->new IllegalStateException("No registered snapshot"));
        if(!row.manifest().equals(metadata(row.index()).path("manifest_sha256").asText())) throw new IllegalStateException("Search manifest changed");
        if(!cases.isArray()||cases.isEmpty()||cases.size()>50) throw new IllegalArgumentException("Use 1..50 fixed qrel cases");
        var source=source(documentId); var output=mapper.createObjectNode().put("snapshotId",id).put("manifestSha256",row.manifest()).put("asOf",row.asOf().toString());
        var scores=output.putArray("scores");
        var eligible=new EligibleEvidenceStore(jdbc).load(source.symbol(),row.asOf(),row.days(),null,20001).stream().filter(e->e.documentId()==documentId).map(Evidence::chunkId).collect(java.util.stream.Collectors.toSet());
        for(var item:cases) {
            int k=item.path("k").asInt(6); var qrels=new LinkedHashMap<Long,Integer>();
            if(!item.path("relevance").isObject()) throw new IllegalArgumentException("Missing human relevance labels");
            item.path("relevance").properties().forEach(entry->qrels.put(Long.parseLong(entry.getKey()),entry.getValue().asInt(-1)));
            if(qrels.size()>200||!eligible.containsAll(qrels.keySet())) throw new IllegalArgumentException("Qrels do not match the source snapshot");
            RetrievalMetrics.score(List.of(),qrels,k);
            for(String mode:List.of("bm25","vector","hybrid")) {
                var rank=search(row.index(),mode).searchDocument(source.symbol(),item.path("query").asText(),row.asOf(),row.days(),k,documentId).stream().map(Evidence::chunkId).toList();
                var result=RetrievalMetrics.score(rank,qrels,k);
                scores.addObject().put("caseId",item.path("id").asText()).put("split",item.path("split").asText()).put("mode",mode).put("k",k)
                    .put("recall",result.recall()).put("ndcg",result.ndcg()).put("mrr",result.mrr());
            }
        }
        return output;
    }
    private Source source(long id){return jdbc.query("SELECT symbol,accepted_at,fetched_at FROM rag_document WHERE id=? AND index_status='KEYWORD_READY'",
        (rs,n)->new Source(rs.getString(1),rs.getObject(2,LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getObject(3,LocalDateTime.class).toInstant(ZoneOffset.UTC)),id)
        .stream().findFirst().orElseThrow(()->new IllegalStateException("Source is not search ready"));}
    private record Source(String symbol,Instant accepted,Instant fetched){}
    private record Row(String index,Instant asOf,int days,String manifest){}
}
