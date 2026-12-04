package com.fitmeet.briefing.insight;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class RetrievalMetricsTest {
    @Test void scoresRecallRankingAndFirstRelevantResultAgainstFixedLabels(){
        var result=RetrievalMetrics.score(List.of(99L,1L,2L),Map.of(1L,3,2L,1,3L,1),3);
        assertThat(result.recall()).isCloseTo(2.0/3,within(1e-12));assertThat(result.mrr()).isEqualTo(.5);
        assertThat(result.ndcg()).isBetween(.5,.7);
        assertThat(RetrievalMetrics.score(List.of(1L,2L,3L),Map.of(1L,3,2L,1,3L,1),3).ndcg()).isEqualTo(1);
    }
    @Test void missingAndDuplicateGroundTruthCannotMasqueradeAsSuccess(){
        assertThatThrownBy(()->RetrievalMetrics.score(List.of(1L,1L),Map.of(1L,1),2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->RetrievalMetrics.score(List.of(),Map.of(1L,0),2)).isInstanceOf(IllegalArgumentException.class);
        assertThat(RetrievalMetrics.score(List.of(),Map.of(1L,1),2).recall()).isZero();
    }
}
