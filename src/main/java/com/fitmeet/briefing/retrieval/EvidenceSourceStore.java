package com.fitmeet.briefing.retrieval;

import java.time.Instant;
import java.util.List;
import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;

/** Authoritative, already eligible source rows. SEC and news have distinct stores and identities. */
public interface EvidenceSourceStore {
    List<Evidence> load(String symbol,Instant asOf,int days,List<Long> ids,int limit);
}
