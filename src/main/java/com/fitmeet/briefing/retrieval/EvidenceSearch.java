package com.fitmeet.briefing.retrieval;

import java.time.Instant;
import java.util.List;
import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;

public interface EvidenceSearch {
    List<Evidence> search(String symbol, String query, Instant asOf, int lookbackDays, int topK);
}
