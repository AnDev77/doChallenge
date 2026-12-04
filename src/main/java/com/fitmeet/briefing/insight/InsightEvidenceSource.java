package com.fitmeet.briefing.insight;

import java.time.Instant;
import java.util.List;
import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;

public interface InsightEvidenceSource {
    Snapshot select(long documentId);
    default Snapshot select(long documentId, String snapshotId) {
        throw new UnsupportedOperationException("Explicit registered snapshot selection is unavailable");
    }
    record Snapshot(String id,String index,String manifestSha256,Instant asOf,List<Evidence> evidence) {}
}
