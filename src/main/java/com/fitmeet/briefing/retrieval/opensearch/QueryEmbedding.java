package com.fitmeet.briefing.retrieval.opensearch;

public interface QueryEmbedding {
    String model();
    int dimensions();
    float[] embed(String text, boolean document);
}
