package com.fitmeet.daily;

import com.fitmeet.daily.ingestion.*;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Freeze authoritative incremental results before generation. Public reads never call a model/search API. */
@Component @Primary
public class IncrementalDailyEvidenceSource implements DailyEvidenceSource {
    record Stamp(long version,long job,int ordinal,long fence,Item item) {}
    record Frozen(String input,String symbol,Instant from,Instant asOf,NewsIndexContract contract,
                  String scope,String policy,String status,List<Stamp> stamps,List<Item> filings) {}
    private final DailyStore store;private final NewsRepository repo;private final DailyUsagePolicy usage;
    private final OpenSearchDailyEvidenceSource legacy;private final java.util.function.Supplier<NewsEvidenceSearch> search;
    private final Environment env;
    @org.springframework.beans.factory.annotation.Autowired
    public IncrementalDailyEvidenceSource(DailyStore store,NewsRepository repo,DailyUsagePolicy usage,
            OpenSearchDailyEvidenceSource legacy,ObjectProvider<NewsEvidenceSearch> search,Environment env){
        this(store,repo,usage,legacy,search::getObject,env);
    }
    public String identity(DailyStore.Snapshot input){
        if(!"incremental".equals(env.getProperty("app.daily.news-source","capture")))return "";
        var selected=select(input);
        if(!current(selected.index(),selected.manifestSha256()))throw new IllegalStateException("DAILY_NEWS_CORRECTED_CAPTURE_REQUIRED");
        return selected.manifestSha256();
    }
    IncrementalDailyEvidenceSource(DailyStore store,NewsRepository repo,DailyUsagePolicy usage,
            OpenSearchDailyEvidenceSource legacy,java.util.function.Supplier<NewsEvidenceSearch> search,Environment env){
        this.store=store;this.repo=repo;this.usage=usage;this.legacy=legacy;this.search=search;this.env=env;
    }
    public Selection select(DailyStore.Snapshot input){
        if(!"incremental".equals(env.getProperty("app.daily.news-source","capture")))return legacy.select(input);
        if(!env.getProperty("app.news.enabled",Boolean.class,false))throw new IllegalStateException("DAILY_INCREMENTAL_NEWS_DISABLED");
        var tool=search.get();var contract=tool.contract();Instant from=input.scope().newsStart(),asOf=input.asOf();
        if(!from.isBefore(asOf)||Duration.between(from,asOf).compareTo(Duration.ofDays(31))>0)throw new IllegalStateException("DAILY_NEWS_WINDOW_INVALID");
        String scope=scope(input.symbol(),from,asOf,contract);
        var existing=store.jdbc.queryForList("SELECT manifest_sha256 FROM daily_news_evidence_snapshot WHERE input_sha256=? AND scope_sha256=?",String.class,input.inputSha256(),scope);
        if(!existing.isEmpty())return selection(read(existing.getFirst()),existing.getFirst());
        var chosen=new LinkedHashMap<String,Stamp>();boolean partial=false;
        for(String query:List.of("실적 매출 이익 earnings revenue profit results","사업 변화 수요 계약 business demand orders product",
                "하락 위험 악재 전망 risks downgrade losses outlook uncertainty")){
            var found=tool.search(input.symbol(),query,asOf,from,6,"hybrid");
            if(found.evidence().isEmpty()&&Set.of("INDEXING","INDEX_FAILED","SOURCE_RESTRICTED").contains(found.status()))
                throw new IllegalStateException("DAILY_NEWS_"+found.status());
            partial|=found.status().equals("PARTIAL");
            for(var hit:found.evidence()){
                String[] parts=hit.chunkId().split("-");long job=Long.parseLong(parts[0]);int ordinal=Integer.parseInt(parts[1]);
                var v=repo.version(hit.versionId());long fence=repo.jdbc().queryForObject("SELECT completed_fence FROM news_index_job WHERE id=? AND version_id=? AND contract_sha256=? AND state='SUCCEEDED'",Long.class,job,v.id(),contract.hash());
                String id="ni-"+v.id()+"-"+hit.chunkId();var item=new Item(id,"NEWS",hit.title(),hit.publisher(),hit.url(),"news-version-"+v.id(),v.article().rawSha256(),hit.publishedAt(),hit.fetchedAt(),"문단 "+(ordinal+1),hit.text());
                chosen.putIfAbsent(id,new Stamp(v.id(),job,ordinal,fence,item));
            }
        }
        var filings=new LinkedHashMap<String,Item>();legacy.addFilingBackground(input,filings);
        if(!scope.equals(scope(input.symbol(),from,asOf,contract)))throw new IllegalStateException("DAILY_NEWS_SCOPE_CHANGED_RETRY");
        var frozen=new Frozen(input.inputSha256(),input.symbol(),from,asOf,contract,scope,usage.reference(),partial?"PARTIAL":"READY",List.copyOf(chosen.values()),List.copyOf(filings.values()));
        String payload=store.write(frozen),hash=EligibleEvidenceStore.sha256(payload);
        try {store.jdbc.update("INSERT INTO daily_news_evidence_snapshot(manifest_sha256,input_sha256,scope_sha256,source_policy_reference,payload) VALUES(?,?,?,?,?)",hash,input.inputSha256(),scope,usage.reference(),payload);}
        catch(org.springframework.dao.DuplicateKeyException race){
            hash=store.jdbc.queryForObject("SELECT manifest_sha256 FROM daily_news_evidence_snapshot WHERE input_sha256=? AND scope_sha256=?",String.class,input.inputSha256(),scope);
        }
        return selection(read(hash),hash);
    }
    private String scope(String symbol,Instant from,Instant asOf,NewsIndexContract contract){
        return EligibleEvidenceStore.sha256("daily-incremental-topics-v1|"+contract.hash()+"|"+usage.reference()+"|"+store.write(repo.eligible(symbol,from,asOf,contract))+"|"+repo.restricted(symbol,from,asOf));
    }
    private Frozen read(String hash){
        DailyStore.requireHash(hash);
        String payload=store.jdbc.queryForObject("SELECT payload FROM daily_news_evidence_snapshot WHERE manifest_sha256=?",String.class,hash);
        if(!EligibleEvidenceStore.sha256(payload).equals(hash))throw new IllegalStateException("DAILY_NEWS_SNAPSHOT_CHANGED");
        try {return NewsCaptureMain.JSON.readValue(payload,Frozen.class);}catch(java.io.IOException e){throw new IllegalStateException("DAILY_NEWS_SNAPSHOT_INVALID");}
    }
    private Selection selection(Frozen frozen,String hash){
        validate(frozen.contract().index(),hash);var items=new ArrayList<Item>();frozen.stamps().forEach(s->items.add(s.item()));items.addAll(frozen.filings());
        return new Selection(frozen.contract().index(),hash,items,frozen.status());
    }
    public void validate(String index,String hash){
        if(!index.startsWith("sg-news-v1-"))return;
        var f=read(hash);if(!index.equals(f.contract().index())||!f.policy().equals(usage.reference()))throw new IllegalStateException("DAILY_NEWS_POLICY_CHANGED");
        for(var s:f.stamps()){
            var v=repo.version(s.version());var a=v.article();var texts=DailyStore.chunks(a);var i=s.item();
            if(!repo.linked(v,f.symbol(),f.asOf())||s.ordinal()<0||s.ordinal()>=texts.size()||!texts.get(s.ordinal()).equals(i.text())
                    ||!a.rawSha256().equals(i.rawSha256())||!a.headline().equals(i.title())||!a.publisher().equals(i.publisher())||!a.canonicalUrl().toString().equals(i.url())
                    ||!a.publishedAt().equals(i.publishedAt())||!v.observedAt().equals(i.fetchedAt()))throw new IllegalStateException("DAILY_NEWS_SOURCE_CHANGED");
            int jobs=repo.jdbc().queryForObject("SELECT COUNT(*) FROM news_index_job WHERE id=? AND version_id=? AND contract_sha256=? AND completed_fence=? AND state='SUCCEEDED'",Integer.class,s.job(),s.version(),f.contract().hash(),s.fence());
            if(jobs!=1)throw new IllegalStateException("DAILY_NEWS_INDEX_CHANGED");
        }
    }
    public boolean current(String index,String hash){
        if(!index.startsWith("sg-news-v1-"))return true;
        var f=read(hash);if(!f.scope().equals(scope(f.symbol(),f.from(),f.asOf(),f.contract())))return false;
        // A newly observed correction cannot silently approve an old, formerly valid explanation.
        for(var s:f.stamps())if(repo.jdbc().queryForObject("SELECT COUNT(*) FROM news_article_version newer JOIN news_article_version old ON newer.article_id=old.article_id WHERE old.id=? AND (newer.provider_updated_at>old.provider_updated_at OR (newer.provider_updated_at=old.provider_updated_at AND newer.id>old.id))",Integer.class,s.version())>0)return false;
        return true;
    }
}
