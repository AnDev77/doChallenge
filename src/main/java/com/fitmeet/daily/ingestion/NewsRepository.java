package com.fitmeet.daily.ingestion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitmeet.daily.*;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import java.time.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Repository;

/** Short MySQL transactions only. No provider, embedding or search HTTP calls in this class. */
@Repository
public class NewsRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final DailyUsagePolicy usage;
    public NewsRepository(JdbcTemplate jdbc,ObjectMapper json,DailyUsagePolicy usage){this.jdbc=jdbc;this.json=json;this.usage=usage;}
    // Repository beans can be CGLIB proxies: field access bypasses their target entirely.
    public JdbcTemplate jdbc(){return jdbc;}
    public ObjectMapper json(){return json;}
    public record Lease(String symbol,String scope,String token,long revision,long fence,long providerFence,Instant upper) {}
    public record Job(long id,long versionId,String token,int attempt,long fence,String contract) {}
    public record Version(long id,long articleId,String hash,NewsArticle article,Instant observedAt,String rights) {}
    public record Chunk(int ordinal,String text,String hash,float[] vector) {}
    public record Eligible(long versionId,long articleId,String state,long completedFence) {}
    private <T>T tx(java.util.function.Supplier<T> action){
        for(int attempt=0;attempt<4;attempt++){
            var tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
            tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
            tx.setTimeout(30);
            try{return tx.execute(s->action.get());}
            catch(org.springframework.dao.CannotAcquireLockException race){if(attempt==3)throw race;}
        }
        throw new IllegalStateException("NEWS_DATABASE_RETRY_EXHAUSTED");
    }
    public Instant now(){return jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)",LocalDateTime.class).toInstant(ZoneOffset.UTC);}
    public static LocalDateTime utc(Instant time){return LocalDateTime.ofInstant(time.truncatedTo(java.time.temporal.ChronoUnit.MICROS),ZoneOffset.UTC);}
    public static void symbol(String symbol){if(!Set.of("CAMT","SPCX","AVGO","QQQ","SPY").contains(symbol))throw new IllegalArgumentException("Unsupported news symbol");}
    public Optional<Lease> acquire(String symbol,Instant initialUpper,Duration ttl){
        symbol(symbol);String scope="news-v1:"+symbol,token=UUID.randomUUID().toString();
        return tx(()->{
            jdbc.update("INSERT INTO news_provider_budget(provider) VALUES('alpaca') ON DUPLICATE KEY UPDATE provider=VALUES(provider)");
            var provider=jdbc.queryForMap("SELECT fence,lease_token,lease_until,next_allowed_at FROM news_provider_budget WHERE provider='alpaca' FOR UPDATE");
            Instant now=now();
            if(future(provider.get("lease_until"),now)||future(provider.get("next_allowed_at"),now))return Optional.empty();
            jdbc.update("INSERT INTO news_collection_checkpoint(provider,scope_key,symbol,upper_bound) VALUES('alpaca',?,?,?) ON DUPLICATE KEY UPDATE scope_key=VALUES(scope_key)",scope,symbol,utc(initialUpper));
            var cp=jdbc.queryForMap("SELECT revision,fence,upper_bound,lease_until FROM news_collection_checkpoint WHERE provider='alpaca' AND scope_key=? FOR UPDATE",scope);
            if(future(cp.get("lease_until"),now))return Optional.empty();
            long pf=((Number)provider.get("fence")).longValue()+1,f=((Number)cp.get("fence")).longValue()+1;
            jdbc.update("UPDATE news_provider_budget SET fence=?,lease_token=?,lease_until=? WHERE provider='alpaca'",pf,token,utc(now.plus(ttl)));
            jdbc.update("UPDATE news_collection_checkpoint SET fence=?,lease_token=?,lease_until=? WHERE provider='alpaca' AND scope_key=?",f,token,utc(now.plus(ttl)),scope);
            return Optional.of(new Lease(symbol,scope,token,((Number)cp.get("revision")).longValue(),f,pf,instant(cp.get("upper_bound"))));
        });
    }
    private static Instant instant(Object value){return value instanceof java.sql.Timestamp t?t.toInstant():((LocalDateTime)value).toInstant(ZoneOffset.UTC);}
    private static boolean future(Object value,Instant now){return value!=null&&instant(value).isAfter(now);}
    public void requireOwned(Lease lease){
        int count=jdbc.queryForObject("SELECT COUNT(*) FROM news_collection_checkpoint c JOIN news_provider_budget p ON p.provider=c.provider WHERE c.provider='alpaca' AND c.scope_key=? AND c.lease_token=? AND c.fence=? AND c.revision=? AND c.lease_until>UTC_TIMESTAMP(6) AND p.lease_token=? AND p.fence=? AND p.lease_until>UTC_TIMESTAMP(6)",Integer.class,
                lease.scope(),lease.token(),lease.fence(),lease.revision(),lease.token(),lease.providerFence());
        if(count!=1)throw new IllegalStateException("NEWS_COLLECTION_OWNERSHIP_LOST");
    }
    private void lockOwned(Lease lease){
        jdbc.queryForList("SELECT provider FROM news_provider_budget WHERE provider='alpaca' FOR UPDATE");
        jdbc.queryForList("SELECT scope_key FROM news_collection_checkpoint WHERE provider='alpaca' AND scope_key=? FOR UPDATE",lease.scope());
        requireOwned(lease);
    }
    public void finish(Lease lease,Instant to,boolean advance){tx(()->{
        lockOwned(lease);
        if(advance&&to.isAfter(lease.upper()))jdbc.update("UPDATE news_collection_checkpoint SET upper_bound=?,revision=revision+1,last_success_at=UTC_TIMESTAMP(6),last_error=NULL WHERE provider='alpaca' AND scope_key=?",utc(to),lease.scope());
        return null;
    });}
    public void release(Lease lease,String error,Instant retryAt){tx(()->{
        jdbc.update("UPDATE news_collection_checkpoint SET lease_token=NULL,lease_until=NULL,last_error=? WHERE provider='alpaca' AND scope_key=? AND lease_token=? AND fence=?",error,lease.scope(),lease.token(),lease.fence());
        jdbc.update("UPDATE news_provider_budget SET lease_token=NULL,lease_until=NULL,next_allowed_at=COALESCE(?,next_allowed_at) WHERE provider='alpaca' AND lease_token=? AND fence=?",retryAt==null?null:utc(retryAt),lease.token(),lease.providerFence());return null;
    });}
    public static String versionHash(NewsArticle a){
        // Related tickers are links, not new content; raw/fetch metadata cannot rewrite first observation.
        return EligibleEvidenceStore.sha256(String.join("",List.of(a.provider(),a.sourceId(),a.publisher(),a.canonicalUrl().toString(),a.headline(),a.summary(),a.body(),a.publishedAt().toString(),a.updatedAt().toString()).stream().map(s->s.length()+":"+s).toList()));
    }
    public int savePage(Lease lease,Instant from,Instant to,String cursor,NewsProvider.Page page,NewsIndexContract contract){
        usage.require("storage");
        return tx(()->{
            lockOwned(lease);
            String rawHash=sha(page.raw()),pageId=EligibleEvidenceStore.sha256(lease.scope()+"|"+from+"|"+to+"|"+cursor+"|"+rawHash);
            jdbc.update("INSERT INTO news_ingest_page(id,provider,scope_key,range_from,range_to,raw_sha256,raw_body,observed_at) VALUES(?,'alpaca',?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=VALUES(id)",pageId,lease.scope(),utc(from),utc(to),rawHash,page.raw(),utc(page.fetchedAt()));
            int inserted=0;
            for(var a:page.articles()){
                if(!rawHash.equals(a.rawSha256()))throw new IllegalStateException("NEWS_RAW_HASH_MISMATCH");
                jdbc.update("INSERT INTO news_article(provider,external_id,source_status,rights_reference) VALUES('alpaca',?,'ACTIVE',?) ON DUPLICATE KEY UPDATE external_id=VALUES(external_id)",a.sourceId(),usage.reference());
                long article=jdbc.queryForObject("SELECT id FROM news_article WHERE provider='alpaca' AND external_id=?",Long.class,a.sourceId());
                // Restriction or a changed source policy is never undone by a later collection.
                int allowed=jdbc.queryForObject("SELECT COUNT(*) FROM news_article WHERE id=? AND source_status='ACTIVE' AND rights_reference=?",Integer.class,article,usage.reference());
                if(allowed!=1)continue;
                String hash=versionHash(a);
                boolean known=jdbc.queryForObject("SELECT COUNT(*) FROM news_article_version WHERE article_id=? AND content_sha256=?",Integer.class,article,hash)>0;
                jdbc.update("INSERT INTO news_article_version(article_id,content_sha256,source_payload,page_id,published_at,provider_updated_at,first_observed_at) VALUES(?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE article_id=VALUES(article_id)",article,hash,write(a),pageId,utc(a.publishedAt()),utc(a.updatedAt()),utc(a.fetchedAt()));
                if(!known)inserted++;
                long version=jdbc.queryForObject("SELECT id FROM news_article_version WHERE article_id=? AND content_sha256=?",Long.class,article,hash);
                for(String ticker:a.symbols())if(Set.of("CAMT","SPCX","AVGO","QQQ","SPY").contains(ticker))
                    jdbc.update("INSERT INTO news_article_symbol(article_id,symbol,first_observed_at) VALUES(?,?,?) ON DUPLICATE KEY UPDATE article_id=VALUES(article_id)",article,ticker,utc(a.fetchedAt()));
                jdbc.update("INSERT INTO news_index_job(version_id,contract_sha256,state,next_attempt_at,created_at) VALUES(?,?,'PENDING',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)) ON DUPLICATE KEY UPDATE version_id=VALUES(version_id)",version,contract.hash());
            }
            return inserted;
        });
    }
    public Version version(long id){
        usage.require("storage");
        return jdbc.queryForObject("SELECT v.*,a.rights_reference,a.source_status,a.external_id,p.raw_sha256,p.raw_body FROM news_article_version v JOIN news_article a ON a.id=v.article_id JOIN news_ingest_page p ON p.id=v.page_id WHERE v.id=?",(rs,n)->{
            try {
                if(!"ACTIVE".equals(rs.getString("source_status"))||!usage.reference().equals(rs.getString("rights_reference")))throw new IllegalStateException("NEWS_SOURCE_RESTRICTED");
                var a=json.readValue(rs.getString("source_payload"),NewsArticle.class);
                if(!versionHash(a).equals(rs.getString("content_sha256"))||!a.sourceId().equals(rs.getString("external_id"))||!a.rawSha256().equals(rs.getString("raw_sha256"))
                        ||!sha(rs.getBytes("raw_body")).equals(a.rawSha256())||!utc(a.publishedAt()).equals(rs.getObject("published_at",LocalDateTime.class))
                        ||!utc(a.updatedAt()).equals(rs.getObject("provider_updated_at",LocalDateTime.class))||!utc(a.fetchedAt()).equals(rs.getObject("first_observed_at",LocalDateTime.class)))
                    throw new IllegalStateException("NEWS_SOURCE_CHANGED");
                var parsed=AlpacaNewsProvider.decode(rs.getBytes("raw_body"),a.fetchedAt());
                if(parsed.articles().stream().noneMatch(p->versionHash(p).equals(versionHash(a))))throw new IllegalStateException("NEWS_RAW_ARTICLE_MISMATCH");
                return new Version(id,rs.getLong("article_id"),rs.getString("content_sha256"),a,a.fetchedAt(),rs.getString("rights_reference"));
            }catch(java.io.IOException e){throw new IllegalStateException("NEWS_SOURCE_INVALID");}
        },id);
    }
    public Optional<Job> claim(NewsIndexContract contract,Duration ttl,int maxAttempts){return tx(()->{
        var ids=jdbc.queryForList("SELECT id FROM news_index_job WHERE contract_sha256=? AND attempt<? AND ((state IN ('PENDING','RETRY_WAIT') AND next_attempt_at<=UTC_TIMESTAMP(6)) OR (state='RUNNING' AND lease_until<=UTC_TIMESTAMP(6))) ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED",Long.class,contract.hash(),maxAttempts);
        // Exhausted crashed owners cannot leave RUNNING forever.
        jdbc.update("UPDATE news_index_job SET state='FAILED',last_error='ATTEMPT_LIMIT',lease_token=NULL,lease_until=NULL WHERE contract_sha256=? AND attempt>=? AND state='RUNNING' AND lease_until<=UTC_TIMESTAMP(6)",contract.hash(),maxAttempts);
        if(ids.isEmpty())return Optional.empty();long id=ids.getFirst();String token=UUID.randomUUID().toString();
        jdbc.update("UPDATE news_index_job SET state='RUNNING',attempt=attempt+1,write_fence=write_fence+1,lease_token=?,lease_until=?,last_error=NULL WHERE id=?",token,utc(now().plus(ttl)),id);
        return Optional.of(jdbc.queryForObject("SELECT version_id,attempt,write_fence FROM news_index_job WHERE id=?",(rs,n)->new Job(id,rs.getLong(1),token,rs.getInt(2),rs.getLong(3),contract.hash()),id));
    });}
    public void owned(Job job){if(jdbc.queryForObject("SELECT COUNT(*) FROM news_index_job WHERE id=? AND state='RUNNING' AND lease_token=? AND attempt=? AND lease_until>UTC_TIMESTAMP(6)",Integer.class,job.id(),job.token(),job.attempt())!=1)throw new IllegalStateException("NEWS_INDEX_OWNERSHIP_LOST");}
    private void lock(Job job){jdbc.queryForList("SELECT id FROM news_index_job WHERE id=? FOR UPDATE",job.id());owned(job);}
    public void renew(Job job,Duration ttl){tx(()->{lock(job);jdbc.update("UPDATE news_index_job SET lease_until=? WHERE id=?",utc(now().plus(ttl)),job.id());return null;});}
    public void reserveEmbedding(Job job,int budget){tx(()->{
        lock(job);jdbc.update("INSERT INTO news_embedding_budget(day_utc,contract_sha256) VALUES(UTC_DATE(),?) ON DUPLICATE KEY UPDATE contract_sha256=VALUES(contract_sha256)",job.contract());
        int daily=jdbc.queryForObject("SELECT calls FROM news_embedding_budget WHERE day_utc=UTC_DATE() AND contract_sha256=? FOR UPDATE",Integer.class,job.contract());
        int calls=jdbc.queryForObject("SELECT embedding_calls FROM news_index_job WHERE id=?",Integer.class,job.id());
        if(calls>=budget||daily>=budget)throw new IllegalStateException("NEWS_EMBEDDING_BUDGET");
        jdbc.update("UPDATE news_embedding_budget SET calls=calls+1 WHERE day_utc=UTC_DATE() AND contract_sha256=?",job.contract());
        jdbc.update("UPDATE news_index_job SET embedding_calls=embedding_calls+1 WHERE id=?",job.id());return null;
    });}
    public Optional<Chunk> cached(Job job,int ordinal,String text,int dimensions){
        var rows=jdbc.query("SELECT text_body,text_sha256,vector_payload,vector_sha256 FROM news_index_chunk WHERE job_id=? AND ordinal_no=?",(rs,n)->{
            String payload=rs.getString(3);if(!text.equals(rs.getString(1))||!EligibleEvidenceStore.sha256(text).equals(rs.getString(2))||!EligibleEvidenceStore.sha256(payload).equals(rs.getString(4)))throw new IllegalStateException("NEWS_EMBEDDING_CACHE_CHANGED");
            try {float[] vector=json.readValue(payload,float[].class);vector(vector,dimensions);return new Chunk(ordinal,text,rs.getString(2),vector);}catch(java.io.IOException e){throw new IllegalStateException("NEWS_EMBEDDING_CACHE_INVALID");}
        },job.id(),ordinal);return rows.stream().findFirst();
    }
    public void cache(Job job,Chunk chunk){tx(()->{lock(job);String payload=write(chunk.vector());jdbc.update("INSERT INTO news_index_chunk(job_id,ordinal_no,text_body,text_sha256,vector_payload,vector_sha256) VALUES(?,?,?,?,?,?)",job.id(),chunk.ordinal(),chunk.text(),chunk.hash(),payload,EligibleEvidenceStore.sha256(payload));return null;});}
    public void complete(Job job){tx(()->{lock(job);version(job.versionId());jdbc.update("UPDATE news_index_job SET state='SUCCEEDED',completed_fence=?,completed_at=UTC_TIMESTAMP(6),lease_token=NULL,lease_until=NULL WHERE id=?",job.fence(),job.id());return null;});}
    public void fail(Job job,String code,boolean retryable,int maxAttempts){
        if(!code.matches("[A-Z_]{1,64}"))throw new IllegalArgumentException("Invalid news failure code");
        jdbc.update("UPDATE news_index_job SET state=?,last_error=?,next_attempt_at=?,lease_token=NULL,lease_until=NULL WHERE id=? AND state='RUNNING' AND lease_token=? AND attempt=? AND lease_until>UTC_TIMESTAMP(6)",retryable&&job.attempt()<maxAttempts?"RETRY_WAIT":"FAILED",code,utc(now().plusSeconds(Math.min(300,1L<<Math.min(job.attempt(),8)))),job.id(),job.token(),job.attempt());
    }
    public void requeue(long id){if(jdbc.update("UPDATE news_index_job SET state='PENDING',attempt=0,next_attempt_at=UTC_TIMESTAMP(6),last_error=NULL WHERE id=? AND state='FAILED'",id)!=1)throw new IllegalStateException("NEWS_REQUEUE_REQUIRES_FAILED_JOB");}
    public void restrict(long articleId){jdbc.update("UPDATE news_article SET source_status='RESTRICTED' WHERE id=?",articleId);}
    public List<Eligible> eligible(String symbol,Instant from,Instant asOf,NewsIndexContract contract){
        symbol(symbol);
        var rows=jdbc.query("SELECT v.id,v.article_id,j.state,j.completed_fence FROM news_article_version v JOIN news_article a ON a.id=v.article_id JOIN news_article_symbol s ON s.article_id=a.id LEFT JOIN news_index_job j ON j.version_id=v.id AND j.contract_sha256=? WHERE s.symbol=? AND s.first_observed_at<=? AND a.source_status='ACTIVE' AND a.rights_reference=? AND v.published_at>=? AND v.published_at<=? AND v.first_observed_at<=? AND NOT EXISTS (SELECT 1 FROM news_article_version newer WHERE newer.article_id=v.article_id AND newer.first_observed_at<=? AND (newer.provider_updated_at>v.provider_updated_at OR (newer.provider_updated_at=v.provider_updated_at AND newer.id>v.id))) ORDER BY v.id LIMIT 5001",
            (rs,n)->new Eligible(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getLong(4)),contract.hash(),symbol,utc(asOf),usage.reference(),utc(from),utc(asOf),utc(asOf),utc(asOf));
        if(rows.size()>5000)throw new IllegalStateException("NEWS_SEARCH_SCOPE_TOO_LARGE");return rows;
    }
    public boolean linked(Version version,String symbol,Instant asOf){
        var times=jdbc.queryForList("SELECT first_observed_at FROM news_article_symbol WHERE article_id=? AND symbol=? AND first_observed_at<=?",LocalDateTime.class,version.articleId(),symbol,utc(asOf));
        if(times.isEmpty())return false;
        if(version.article().symbols().contains(symbol))return true;
        // A later ticker association may reuse the content version. Verify its original raw observation too.
        var pages=jdbc.queryForList("SELECT raw_body,raw_sha256 FROM news_ingest_page WHERE provider='alpaca' AND observed_at=? LIMIT 101",times.getFirst());
        if(pages.size()>100)throw new IllegalStateException("NEWS_SYMBOL_PROOF_BOUND");long bytes=0;
        for(var page:pages){byte[] raw=(byte[])page.get("raw_body");bytes+=raw.length;if(bytes>20_000_000)throw new IllegalStateException("NEWS_SYMBOL_PROOF_BOUND");
            if(!sha(raw).equals(page.get("raw_sha256")))throw new IllegalStateException("NEWS_SOURCE_CHANGED");
            try{if(AlpacaNewsProvider.decode(raw,times.getFirst().toInstant(ZoneOffset.UTC).plusNanos(999)).articles().stream().anyMatch(a->versionHash(a).equals(version.hash())&&a.symbols().contains(symbol)))return true;}
            catch(java.io.IOException e){throw new IllegalStateException("NEWS_SOURCE_INVALID");}
        }
        return false;
    }
    public int restricted(String symbol,Instant from,Instant asOf){return jdbc.queryForObject("SELECT COUNT(DISTINCT a.id) FROM news_article a JOIN news_article_symbol s ON s.article_id=a.id JOIN news_article_version v ON v.article_id=a.id WHERE s.symbol=? AND s.first_observed_at<=? AND v.published_at>=? AND v.published_at<=? AND v.first_observed_at<=? AND (a.source_status<>'ACTIVE' OR a.rights_reference<>?)",Integer.class,symbol,utc(asOf),utc(from),utc(asOf),utc(asOf),usage.reference());}
    public Map<String,Object> metrics(){
        var result=new LinkedHashMap<String,Object>();
        result.put("jobs",jdbc.queryForList("SELECT state,COUNT(*) AS job_count FROM news_index_job GROUP BY state"));
        result.put("oldestPendingSeconds",jdbc.queryForObject("SELECT COALESCE(MAX(TIMESTAMPDIFF(SECOND,created_at,UTC_TIMESTAMP(6))),0) FROM news_index_job WHERE state IN ('PENDING','RETRY_WAIT','RUNNING')",Long.class));
        result.put("checkpoint",jdbc.queryForList("SELECT scope_key,upper_bound,revision,last_success_at,last_error,TIMESTAMPDIFF(SECOND,upper_bound,UTC_TIMESTAMP(6)) AS lag_seconds FROM news_collection_checkpoint"));
        result.put("embeddingCallsToday",jdbc.queryForObject("SELECT COALESCE(SUM(calls),0) FROM news_embedding_budget WHERE day_utc=UTC_DATE()",Long.class));return result;
    }
    public static void vector(float[] vector,int dimensions){if(vector==null||vector.length!=dimensions)throw new IllegalStateException("NEWS_VECTOR_DIMENSION");double norm=0;for(float value:vector){if(!Float.isFinite(value))throw new IllegalStateException("NEWS_VECTOR_INVALID");norm+=(double)value*value;}if(norm<0.0001||!Double.isFinite(norm))throw new IllegalStateException("NEWS_VECTOR_INVALID");}
    public String write(Object value){try{return json.writeValueAsString(value);}catch(java.io.IOException e){throw new IllegalStateException("NEWS_JSON_INVALID");}}
    public static String sha(byte[] value){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(value));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
