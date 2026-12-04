package com.fitmeet.briefing.insight;

import java.time.Instant;
import java.util.List;
import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;

public interface InsightEvidenceSource {
    Snapshot select(long documentId);
    record Snapshot(String id,String index,String manifestSha256,Instant asOf,List<Evidence> evidence) {}
}
