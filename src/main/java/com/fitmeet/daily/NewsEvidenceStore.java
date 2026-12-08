package com.fitmeet.daily;

import com.fitmeet.briefing.retrieval.*;
import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** News eligibility remains in MySQL and is pinned to one immutable capture, separate from SEC tables. */
public final class NewsEvidenceStore implements EvidenceSourceStore {
    private final DailyStore store;
    private final String input;
    public NewsEvidenceStore(DailyStore store,String input){DailyStore.requireHash(input);this.store=store;this.input=input;}
    public List<Evidence> load(String symbol,Instant asOf,int days,List<Long> ids,int limit){
        EligibleEvidenceStore.validate(symbol,asOf,days);
        if(limit<1||limit>20001||(ids!=null&&ids.size()>200))throw new IllegalArgumentException("News evidence bound");
        if(ids!=null&&ids.isEmpty())return List.of();
        var snapshot=store.load(input);
        if(!snapshot.symbol().equals(symbol)||!snapshot.asOf().truncatedTo(java.time.temporal.ChronoUnit.MICROS).equals(asOf.truncatedTo(java.time.temporal.ChronoUnit.MICROS)))
            throw new IllegalArgumentException("News snapshot scope mismatch");
        var sql=new StringBuilder("SELECT c.id,d.id,c.ordinal_no,c.section_text,c.text_sha256,d.source_id,d.canonical_url,s.raw_sha256,d.published_at,s.fetched_at,d.source_payload FROM news_chunk c JOIN news_document d ON d.id=c.document_id JOIN daily_snapshot_news s ON s.document_id=d.id WHERE s.input_sha256=? AND d.published_at>=? AND d.published_at<=? AND s.fetched_at<=?");
        var args=new ArrayList<Object>(List.of(input,DailyStore.utc(asOf.minusSeconds(days*86400L)),DailyStore.utc(asOf),DailyStore.utc(asOf)));
        if(ids!=null){sql.append(" AND c.id IN (").append(String.join(",",Collections.nCopies(ids.size(),"?"))).append(")");args.addAll(ids);}
        sql.append(" ORDER BY c.id LIMIT ?");args.add(limit);
        return store.jdbc.query(sql.toString(),(rs,n)->{
            try {
                var article=NewsCaptureMain.JSON.readValue(rs.getString(11),NewsArticle.class); // constructor verifies semantic content hash
                var chunks=DailyStore.chunks(article);int ordinal=rs.getInt(3);String text=rs.getString(4);
                if(ordinal<0||ordinal>=chunks.size()||!chunks.get(ordinal).equals(text)||!EligibleEvidenceStore.sha256(text).equals(rs.getString(5)))
                    throw new IllegalStateException("News source/chunk changed");
                var source=snapshot.capture().news().stream().filter(a->a.sourceId().equals(article.sourceId())&&a.contentSha256().equals(article.contentSha256()))
                    .findFirst().orElseThrow(()->new IllegalStateException("News version outside input"));
                if(!article.sourceId().equals(rs.getString(6))||!article.canonicalUrl().toString().equals(rs.getString(7))||!source.rawSha256().equals(rs.getString(8))
                        ||!DailyStore.utc(article.publishedAt()).equals(rs.getObject(9,LocalDateTime.class))||!DailyStore.utc(source.fetchedAt()).equals(rs.getObject(10,LocalDateTime.class)))
                    throw new IllegalStateException("News source metadata changed");
                return new Evidence(rs.getLong(1),rs.getLong(2),ordinal,text,rs.getString(5),symbol,"alpaca:"+rs.getString(6),rs.getString(7),rs.getString(8),
                    rs.getObject(9,LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getObject(10,LocalDateTime.class).toInstant(ZoneOffset.UTC));
            }catch(java.io.IOException error){throw new IllegalStateException("News source invalid");}
        },args.toArray());
    }
}
