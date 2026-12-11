package com.fitmeet.daily;

import java.time.Instant;
import java.util.List;

public interface DailyEvidenceSource {
    record Item(String id,String kind,String title,String publisher,String url,String sourceVersionId,String rawSha256,
            Instant publishedAt,Instant fetchedAt,String location,String text) {}
    record Selection(String index,String manifestSha256,List<Item> items,String status) {
        public Selection{items=List.copyOf(items);}
        public Selection(String index,String manifestSha256,List<Item> items){this(index,manifestSha256,items,"READY");}
    }
    Selection select(DailyStore.Snapshot input);
    default String identity(DailyStore.Snapshot input) {return "";}
    /** Recheck stored source rights/integrity without search or model calls. */
    default void validate(String index,String manifestSha256) {}
    default boolean current(String index,String manifestSha256) {return true;}
}
