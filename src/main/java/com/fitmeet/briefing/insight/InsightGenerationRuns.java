package com.fitmeet.briefing.insight;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Persistent input idempotency and one leased writer across operator processes. No model call inside a transaction. */
final class InsightGenerationRuns {
    private final JdbcTemplate jdbc;
    InsightGenerationRuns(JdbcTemplate jdbc){this.jdbc=jdbc;}
    record Lease(String key,String owner,String existingPublication){}
    Lease start(String key,long documentId,String snapshotId,boolean retry) {
        return new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource())).execute(tx->{
            var now=LocalDateTime.now(ZoneOffset.UTC); String owner=UUID.randomUUID().toString();
            if(jdbc.update("UPDATE insight_generation_lock SET owner=?,leased_until=? WHERE id=1 AND (owner IS NULL OR leased_until<?)",owner,now.plusMinutes(15),now)!=1)
                throw new IllegalStateException("Another insight generation is running");
            var rows=jdbc.query("SELECT status,publication_id FROM insight_generation_run WHERE input_sha256=?",(rs,n)->List.of(rs.getString(1),Objects.toString(rs.getString(2),"")),key);
            if(!rows.isEmpty()&&rows.getFirst().getFirst().equals("SUCCEEDED")) {
                jdbc.update("UPDATE insight_generation_lock SET owner=NULL,leased_until=NULL WHERE id=1 AND owner=?",owner);
                return new Lease(key,owner,rows.getFirst().get(1));
            }
            if(!rows.isEmpty()&&!retry) throw new IllegalStateException("Previous generation failed or was interrupted; inspect run before explicit retry");
            if(rows.isEmpty()) jdbc.update("INSERT INTO insight_generation_run(input_sha256,document_id,snapshot_id,status,stage,attempts,started_at) VALUES(?,?,?,'RUNNING','MODEL',1,?)",key,documentId,snapshotId,now);
            else jdbc.update("UPDATE insight_generation_run SET status='RUNNING',stage='MODEL',attempts=attempts+1,started_at=?,finished_at=NULL WHERE input_sha256=?",now,key);
            return new Lease(key,owner,null);
        });
    }
    void assertOwner(Lease lease){if(jdbc.update("UPDATE insight_generation_lock SET owner=owner WHERE id=1 AND owner=? AND leased_until>?",lease.owner(),LocalDateTime.now(ZoneOffset.UTC))!=1)
        throw new IllegalStateException("Generation lease lost; result not stored");}
    void finish(Lease lease,String publication){assertOwner(lease);jdbc.update("UPDATE insight_generation_run SET status='SUCCEEDED',stage='STORED',publication_id=?,finished_at=? WHERE input_sha256=?",publication,LocalDateTime.now(ZoneOffset.UTC),lease.key());}
    void stage(Lease lease,String stage){assertOwner(lease);jdbc.update("UPDATE insight_generation_run SET stage=? WHERE input_sha256=? AND status='RUNNING'",stage,lease.key());}
    void failed(Lease lease){jdbc.update("UPDATE insight_generation_run SET status='FAILED',finished_at=? WHERE input_sha256=? AND status='RUNNING' AND EXISTS(SELECT 1 FROM insight_generation_lock WHERE id=1 AND owner=?)",LocalDateTime.now(ZoneOffset.UTC),lease.key(),lease.owner());}
    void release(Lease lease){jdbc.update("UPDATE insight_generation_lock SET owner=NULL,leased_until=NULL WHERE id=1 AND owner=?",lease.owner());}
}
