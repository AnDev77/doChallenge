package com.fitmeet.daily;

import java.time.Instant;
import java.util.List;

public interface DailyEvidenceSource {
    record Item(String id,String kind,String title,String publisher,String url,String sourceVersionId,String rawSha256,
            Instant publishedAt,Instant fetchedAt,String location,String text) {}
    record Selection(String index,String manifestSha256,List<Item> items) {public Selection{items=List.copyOf(items);}}
    Selection select(DailyStore.Snapshot input);
}
