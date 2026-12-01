package com.fitmeet.briefing.retrieval.opensearch;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

public final class ReciprocalRankFusion {
    private ReciprocalRankFusion() {}
    public static List<Long> rank(List<List<Long>> lists, int constant) {
        if (constant < 1) throw new IllegalArgumentException("Invalid rank constant");
        var scores = new HashMap<Long, Double>();
        for (var list : lists) {
            var seen = new HashSet<Long>();
            for (int i = 0; i < list.size(); i++) {
                long id = list.get(i);
                if (seen.add(id)) scores.merge(id, 1.0 / (constant + i + 1), Double::sum);
            }
        }
        return scores.keySet().stream().sorted(Comparator.<Long>comparingDouble(scores::get).reversed()
                .thenComparingLong(Long::longValue)).toList();
    }
}
