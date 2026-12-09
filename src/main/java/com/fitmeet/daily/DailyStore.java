package com.fitmeet.daily;

import com.fasterxml.jackson.databind.*;
import java.nio.file.Path;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Component;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;

@Component
public class DailyStore {
    final JdbcTemplate jdbc;
    final ObjectMapper json;
    private final DailyUsagePolicy usage;
    public DailyStore(JdbcTemplate jdbc,ObjectMapper json,DailyUsagePolicy usage){this.jdbc=jdbc;this.json=json;this.usage=usage;}
    public String importCapture(Path directory,String manifestSha256) throws Exception {
        usage.require("storage");return persist(VerifiedNewsCapture.read(directory,manifestSha256,false));
    }
    String persist(VerifiedNewsCapture verified) throws Exception {
        usage.require("storage");
        // Retry only rolled-back uniqueness/lock races, with a fresh transaction and no external calls.
        for(int attempt=0;attempt<3;attempt++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException("Daily import interrupted");
            try {return persistOnce(verified);}
            catch(org.springframework.dao.DuplicateKeyException|org.springframework.dao.CannotAcquireLockException race){
                if(attempt==2)throw race;
            }
        }
        throw new IllegalStateException("Daily import retry exhausted");
    }
    private String persistOnce(VerifiedNewsCapture verified) {
        var tx=new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        return tx.execute(status->{
            var prior=jdbc.queryForList("SELECT input_sha256 FROM daily_input_snapshot WHERE input_sha256=?",String.class,verified.inputSha256());
            if(prior.isEmpty()){
                jdbc.update("INSERT INTO daily_input_snapshot(input_sha256,symbol,session_date,manifest_sha256,manifest_payload,fixture,as_of,imported_at) VALUES(?,?,?,?,?,?,?,?)",
                    verified.inputSha256(),verified.scope().symbol(),verified.scope().end(),verified.manifestSha256(),verified.manifestJson(),verified.fixture(),utc(verified.asOf()),utc(Instant.now()));
                for(var bar:verified.capture().bars())jdbc.update("INSERT INTO market_bar(input_sha256,session_date,asset_id,feed,adjustment,close_value,volume_value,raw_sha256,fetched_at) VALUES(?,?,?,?,?,?,?,?,?)",
                    verified.inputSha256(),bar.sessionDate(),bar.assetId(),bar.feed(),bar.adjustment(),bar.close(),bar.volume(),bar.rawSha256(),utc(bar.fetchedAt()));
                for(var article:verified.capture().news()){
                    var ids=jdbc.queryForList("SELECT id FROM news_document WHERE provider=? AND source_id=? AND content_sha256=?",Long.class,article.provider(),article.sourceId(),article.contentSha256());
                    long id;
                    if(ids.isEmpty()){
                        jdbc.update("INSERT INTO news_document(provider,source_id,content_sha256,publisher,canonical_url,headline,source_payload,published_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?)",
                            article.provider(),article.sourceId(),article.contentSha256(),article.publisher(),article.canonicalUrl().toString(),article.headline(),write(article),utc(article.publishedAt()),utc(article.updatedAt()));
                        id=jdbc.queryForObject("SELECT id FROM news_document WHERE provider=? AND source_id=? AND content_sha256=?",Long.class,article.provider(),article.sourceId(),article.contentSha256());
                        var chunks=chunks(article);for(int n=0;n<chunks.size();n++)jdbc.update("INSERT INTO news_chunk(document_id,ordinal_no,section_text,text_sha256) VALUES(?,?,?,?)",
                            id,n,chunks.get(n),EligibleEvidenceStore.sha256(chunks.get(n)));
                    }else id=ids.getFirst();
                    jdbc.update("INSERT INTO daily_snapshot_news(input_sha256,document_id,raw_sha256,fetched_at) VALUES(?,?,?,?)",verified.inputSha256(),id,article.rawSha256(),utc(article.fetchedAt()));
                }
            }else load(verified.inputSha256()); // Existing rows must still have intact canonical payloads.
            if(jdbc.queryForObject("SELECT COUNT(*) FROM daily_capture_observation WHERE manifest_sha256=?",Integer.class,verified.manifestSha256())==0)
                jdbc.update("INSERT INTO daily_capture_observation(manifest_sha256,input_sha256,checked_at) VALUES(?,?,?)",verified.manifestSha256(),verified.inputSha256(),utc(verified.asOf()));
            return verified.inputSha256();
        });
    }
    public record Snapshot(String inputSha256,String symbol,LocalDate sessionDate,Instant asOf,boolean fixture,
            NewsCaptureMain.Scope scope,AlpacaDataClient.Capture capture) {}
    public Snapshot load(String input){
        requireHash(input);
        var rows=jdbc.query("SELECT symbol,session_date,as_of,fixture,manifest_sha256,manifest_payload FROM daily_input_snapshot WHERE input_sha256=?",(rs,n)->{
            String payload=rs.getString(6);if(!EligibleEvidenceStore.sha256(payload).equals(rs.getString(5)))throw new IllegalStateException("Stored daily manifest hash mismatch");
            try {
                var root=NewsCaptureMain.JSON.readTree(payload);var scope=NewsCaptureMain.JSON.treeToValue(root.path("scope"),NewsCaptureMain.Scope.class);
                var capture=new AlpacaDataClient.Capture(List.of(NewsCaptureMain.JSON.treeToValue(root.path("calendar"),MarketSession[].class)),
                    List.of(NewsCaptureMain.JSON.treeToValue(root.path("bars"),MarketBar[].class)),List.of(NewsCaptureMain.JSON.treeToValue(root.path("news"),NewsArticle[].class)),List.of());
                if(!root.path("inputSha256").asText().equals(input)||!scope.symbol().equals(rs.getString(1))||!scope.end().equals(rs.getObject(2,LocalDate.class)))
                    throw new IllegalStateException("Stored daily scope mismatch");
                Instant asOf=Instant.EPOCH;for(var page:root.path("pages")){var fetched=Instant.parse(page.path("fetchedAt").asText());if(fetched.isAfter(asOf))asOf=fetched;}
                if(!utc(asOf).equals(rs.getObject(3,LocalDateTime.class)))throw new IllegalStateException("Stored daily cutoff mismatch");
                return new Snapshot(input,rs.getString(1),rs.getObject(2,LocalDate.class),asOf,rs.getBoolean(4),scope,capture);
            }catch(java.io.IOException error){throw new IllegalStateException("Stored daily payload invalid");}
        },input);
        if(rows.size()!=1)throw new IllegalArgumentException("Daily input not found");
        var snapshot=rows.getFirst();
        var storedBars=jdbc.query("SELECT session_date,close_value,volume_value,asset_id,feed,adjustment,raw_sha256 FROM market_bar WHERE input_sha256=?",(rs,n)->{
            var day=rs.getObject(1,LocalDate.class);
            var expected=snapshot.capture().bars().stream().filter(b->b.sessionDate().equals(day)).findFirst().orElseThrow();
            if(expected.close().compareTo(rs.getBigDecimal(2))!=0||expected.volume().compareTo(rs.getBigDecimal(3))!=0||!expected.assetId().equals(rs.getString(4))
                    ||!expected.feed().equals(rs.getString(5))||!expected.adjustment().equals(rs.getString(6))||!expected.rawSha256().equals(rs.getString(7)))
                throw new IllegalStateException("Stored market fact mismatch");return expected;
        },input);
        if(storedBars.size()!=snapshot.capture().bars().size())throw new IllegalStateException("Stored market fact missing");
        return snapshot;
    }
    public static List<String> chunks(NewsArticle article){
        String text=article.headline()+"\n"+article.summary()+"\n"+article.body();var result=new ArrayList<String>();
        for(int offset=0;offset<text.length();){int end=Math.min(text.length(),offset+1200);
            if(end<text.length()){int boundary=text.lastIndexOf(' ',end);if(boundary>offset+600)end=boundary;}
            String chunk=text.substring(offset,end).strip();if(!chunk.isEmpty())result.add(chunk);
            if(end==text.length())break;offset=Math.max(offset+1,end-120);
        }return List.copyOf(result);
    }
    String write(Object value){try{return NewsCaptureMain.JSON.writeValueAsString(value);}catch(Exception error){throw new IllegalStateException("Daily serialization failed");}}
    static LocalDateTime utc(Instant value){return LocalDateTime.ofInstant(value.truncatedTo(ChronoUnit.MICROS),ZoneOffset.UTC);}
    static void requireHash(String hash){if(hash==null||!hash.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid daily digest");}
}
