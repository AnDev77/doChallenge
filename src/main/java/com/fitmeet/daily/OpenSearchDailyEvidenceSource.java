package com.fitmeet.daily;

import com.fitmeet.briefing.retrieval.opensearch.*;
import com.fitmeet.briefing.insight.InsightSearchSnapshots;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import java.time.*;
import java.util.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Reuses the real BM25/vector/RRF engine with a news-specific authoritative store. */
@Component
public class OpenSearchDailyEvidenceSource implements DailyEvidenceSource {
    private final DailyStore store;private final Environment env;private final DailyUsagePolicy usage;private final InsightSearchSnapshots filings;
    public OpenSearchDailyEvidenceSource(DailyStore store,Environment env,DailyUsagePolicy usage,InsightSearchSnapshots filings){this.store=store;this.env=env;this.usage=usage;this.filings=filings;}
    public Selection select(DailyStore.Snapshot input){
        var result=new LinkedHashMap<String,Item>();String index="none",manifest="0".repeat(64);
        var source=new NewsEvidenceStore(store,input.inputSha256());var cutoff=input.asOf().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if(!source.load(input.symbol(),cutoff,10,null,20001).isEmpty()){
            usage.require("embedding");
            var http=new OpenSearchHttp(env.getRequiredProperty("app.briefing.search.endpoint"),env.getProperty("OPENSEARCH_USERNAME",""),env.getProperty("OPENSEARCH_PASSWORD",""),store.json);
            var existing=store.jdbc.query("SELECT index_name,manifest_sha256 FROM daily_search_snapshot WHERE input_sha256=?",(rs,n)->Map.entry(rs.getString(1),rs.getString(2)),input.inputSha256());
            index=existing.isEmpty()?"sg-briefing-news-"+input.symbol().toLowerCase(Locale.ROOT)+"-"+UUID.randomUUID():existing.getFirst().getKey();
            var search=new OpenSearchEvidenceSearch(http,source,new GeminiQueryEmbedding(env.getProperty("GEMINI_API_KEY",""),store.json),index,"hybrid",50);
            if(existing.isEmpty()){
                var prior=store.jdbc.query("SELECT d.index_name,d.manifest_sha256 FROM daily_search_snapshot d JOIN daily_input_snapshot s ON s.input_sha256=d.input_sha256 WHERE s.symbol=? ORDER BY s.imported_at DESC LIMIT 3",
                    (rs,n)->new FrozenDocumentEmbeddings.Source(rs.getString(1),rs.getString(2)),input.symbol());
                search.build(input.symbol(),cutoff,10,prior);manifest=http.request("GET","/"+index+"/_mapping",null).path(index).path("mappings").path("_meta").path("manifest_sha256").asText();
                store.jdbc.update("INSERT INTO daily_search_snapshot(input_sha256,index_name,manifest_sha256) VALUES(?,?,?)",input.inputSha256(),index,manifest);
            }else{
                manifest=existing.getFirst().getValue();
                if(!manifest.equals(http.request("GET","/"+index+"/_mapping",null).path(index).path("mappings").path("_meta").path("manifest_sha256").asText()))
                    throw new IllegalStateException("Daily search manifest changed");
            }
            for(String query:List.of("실적 매출 이익 earnings revenue profit results","사업 변화 수요 계약 business demand orders product",
                    "전망 위험 악재 하락 outlook risks downgrades losses uncertainty")){
                for(var e:search.search(input.symbol(),query,cutoff,10,6)){
                    var article=store.jdbc.queryForObject("SELECT source_payload FROM news_document WHERE id=?",String.class,e.documentId());
                    try {var a=NewsCaptureMain.JSON.readValue(article,NewsArticle.class);
                        result.putIfAbsent("n-"+e.chunkId(),new Item("n-"+e.chunkId(),"NEWS",a.headline(),a.publisher(),e.sourceUrl(),"news-"+e.documentId(),e.rawSha256(),
                            e.acceptedAt(),e.fetchedAt(),"문단 "+(e.ordinal()+1),e.text()));
                    }catch(Exception error){throw new IllegalStateException("News source metadata invalid");}
                }
            }
        }
        addFilingBackground(input,result);
        return new Selection(index,manifest,new ArrayList<>(result.values()));
    }
    void addFilingBackground(DailyStore.Snapshot input,Map<String,Item> result){
        // Only a previously approved filing known at this capture cutoff can supply background.
        var approved=store.jdbc.query("SELECT payload,content_sha256 FROM structured_insight WHERE symbol=? AND status='APPROVED' AND approved_at<=? ORDER BY approved_at DESC LIMIT 1",
            (rs,n)->Map.entry(rs.getString(1),rs.getString(2)),input.symbol(),DailyStore.utc(input.asOf()));
        if(!approved.isEmpty()){
            var row=approved.getFirst();if(!EligibleEvidenceStore.sha256(row.getKey()).equals(row.getValue()))throw new IllegalStateException("Approved filing hash changed");
            try {
                var body=store.json.readTree(row.getKey());var p=body.path("provenance");
                var snapshot=filings.select(p.path("documentId").asLong(),p.path("snapshotId").asText());
                if(snapshot.asOf().isAfter(input.asOf()))throw new IllegalStateException("Future filing background snapshot");
                for(var e:snapshot.evidence().stream().limit(4).toList())result.put("f-"+e.chunkId(),new Item("f-"+e.chunkId(),"FILING",body.path("title").asText(),"SEC",e.sourceUrl(),
                    "document-"+e.documentId(),e.rawSha256(),e.acceptedAt(),e.fetchedAt(),"문단 "+(e.ordinal()+1),e.text()));
            }catch(java.io.IOException error){throw new IllegalStateException("Approved filing payload invalid");}
        }
    }
}
