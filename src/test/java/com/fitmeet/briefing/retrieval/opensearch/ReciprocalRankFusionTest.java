package com.fitmeet.briefing.retrieval.opensearch;

import static org.assertj.core.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReciprocalRankFusionTest {
    @Test void combinesIndependentRanksWithoutDoubleCountingDuplicates() {
        assertThat(ReciprocalRankFusion.rank(List.of(List.of(1L, 2L), List.of(2L, 3L)), 60))
                .containsExactly(2L, 1L, 3L);
        assertThat(ReciprocalRankFusion.rank(List.of(List.of(2L, 1L, 1L), List.of(2L)), 60))
                .containsExactly(2L, 1L);
        assertThat(ReciprocalRankFusion.rank(List.of(List.of(2L), List.of(1L)), 60))
                .containsExactly(1L, 2L);
    }
    @Test void rejectsUnsafeEndpointsAndMissingEmbeddingKeys() {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        assertThatThrownBy(() -> new OpenSearchHttp("http://search.example.com", "", "", mapper))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OpenSearchHttp("https://user:secret@example.com", "", "", mapper))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GeminiQueryEmbedding("", mapper).embed("매출", false))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("http");
    }
}
