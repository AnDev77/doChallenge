package com.fitmeet.briefing.retrieval.opensearch;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.List;

/** Explicit text-only embedding API, independent of the briefing chat model. */
public final class GeminiQueryEmbedding implements QueryEmbedding {
    private final String key;
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    public GeminiQueryEmbedding(String key, ObjectMapper mapper) { this.key = key; this.mapper = mapper; }
    public String model() { return "gemini-embedding-001"; }
    public int dimensions() { return 768; }
    public float[] embed(String text, boolean document) {
        if (key == null || key.isBlank()) throw new IllegalStateException("Gemini embedding key is missing");
        if (text == null || text.isBlank() || text.length() > 1600) throw new IllegalArgumentException("Invalid embedding input");
        try {
            var body = Map.of("model", "models/" + model(), "content", Map.of("parts", List.of(Map.of("text", text))),
                    "taskType", document ? "RETRIEVAL_DOCUMENT" : "RETRIEVAL_QUERY", "outputDimensionality", dimensions());
            var request = HttpRequest.newBuilder(URI.create("https://generativelanguage.googleapis.com/v1beta/models/"
                    + model() + ":embedContent")).timeout(Duration.ofSeconds(30))
                    .header("x-goog-api-key", key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body))).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] bytes;
            try (var input = response.body()) { bytes = input.readNBytes(131073); }
            if (response.statusCode() != 200) throw new IllegalStateException("Gemini embedding HTTP " + response.statusCode());
            if (bytes.length > 131072) throw new IllegalStateException("Embedding response too large");
            var values = mapper.readTree(bytes).path("embedding").path("values");
            if (!values.isArray() || values.size() != dimensions()) throw new IllegalStateException("Embedding dimension mismatch");
            float[] vector = new float[dimensions()];
            double norm = 0;
            for (int i = 0; i < vector.length; i++) {
                if (!values.get(i).isNumber()) throw new IllegalStateException("Invalid embedding value");
                vector[i] = values.get(i).floatValue();
                if (!Float.isFinite(vector[i])) throw new IllegalStateException("Non-finite embedding");
                norm += (double) vector[i] * vector[i];
            }
            if (norm <= 0 || !Double.isFinite(norm)) throw new IllegalStateException("Invalid embedding norm");
            for (int i = 0; i < vector.length; i++) vector[i] /= (float) Math.sqrt(norm);
            return vector;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt(); throw new IllegalStateException("Embedding interrupted");
        } catch (java.io.IOException error) { throw new IllegalStateException("Embedding transport or JSON failure"); }
    }
}
