package com.fitmeet.briefing.retrieval.opensearch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fitmeet.briefing.retrieval.EligibleEvidenceStore;
import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;
import com.fitmeet.briefing.retrieval.EvidenceSearch;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Frozen, explicitly scoped index generations; no live alias or implicit LIKE fallback. */
public final class OpenSearchEvidenceSearch implements EvidenceSearch {
    private final OpenSearchHttp http;
    private final com.fitmeet.briefing.retrieval.EvidenceSourceStore store;
    private final QueryEmbedding embedding;
    private final String index;
    private final String mode;
    private final int candidates;

    public OpenSearchEvidenceSearch(OpenSearchHttp http, com.fitmeet.briefing.retrieval.EvidenceSourceStore store, QueryEmbedding embedding,
                                    String index, String mode, int candidates) {
        if (index == null || !index.matches("sg-briefing-[a-z0-9-]{1,100}"))
            throw new IllegalArgumentException("Use an explicit sg-briefing- index generation");
        if (!List.of("bm25", "vector", "hybrid").contains(mode) || candidates < 8 || candidates > 100)
            throw new IllegalArgumentException("Invalid search mode or candidate count");
        this.http = http; this.store = store; this.embedding = embedding;
        this.index = index; this.mode = mode; this.candidates = candidates;
    }

    /** A failed build remains unready. Never overwrites or deletes an existing generation. */
    public int build(String symbol, Instant asOf, int days) {
        return build(symbol,asOf,days,List.of());
    }
    public int build(String symbol,Instant asOf,int days,List<FrozenDocumentEmbeddings.Source> previous) {
        asOf = asOf.truncatedTo(ChronoUnit.MICROS);
        var rows = store.load(symbol, asOf, days, null, 20001);
        if (rows.isEmpty() || rows.size() > 20000) throw new IllegalStateException("Snapshot must contain 1..20000 chunks");
        boolean vectors = !mode.equals("bm25");
        var cached=vectors&&!previous.isEmpty()?new FrozenDocumentEmbeddings(http,embedding,symbol,previous):null;
        var meta = new LinkedHashMap<String, Object>();
        meta.put("schema", 1); meta.put("ready", false); meta.put("symbol", symbol);
        meta.put("as_of", asOf.toString()); meta.put("days", days); meta.put("chunks", rows.size());
        meta.put("embedding_model", vectors ? embedding.model() : "none");
        meta.put("dimensions", vectors ? embedding.dimensions() : 0);
        meta.put("manifest_sha256", manifest(rows));
        var properties = new LinkedHashMap<String, Object>();
        for (String field : List.of("symbol", "text_hash", "raw_hash")) properties.put(field, Map.of("type", "keyword"));
        for (String field : List.of("chunk_id", "document_id")) properties.put(field, Map.of("type", "long"));
        for (String field : List.of("accepted_at", "fetched_at")) properties.put(field, Map.of("type", "date_nanos"));
        properties.put("text", Map.of("type", "text", "analyzer", "english", "similarity", "BM25"));
        if (vectors) properties.put("vector", Map.of("type", "knn_vector", "dimension", embedding.dimensions(),
                "method", Map.of("name", "hnsw", "engine", "lucene", "space_type", "cosinesimil")));
        var settings = new LinkedHashMap<String, Object>();
        settings.put("number_of_shards", 1); settings.put("number_of_replicas", 0);
        if (vectors) settings.put("index.knn", true);
        http.request("PUT", "/" + index, Map.of("settings", settings,
                "mappings", Map.of("dynamic", "strict", "_meta", meta, "properties", properties)));
        for (var e : rows) {
            var doc = new LinkedHashMap<String, Object>();
            doc.put("chunk_id", e.chunkId()); doc.put("document_id", e.documentId()); doc.put("symbol", e.symbol());
            doc.put("text", e.text()); doc.put("text_hash", e.textSha256()); doc.put("raw_hash", e.rawSha256());
            doc.put("accepted_at", e.acceptedAt().toString()); doc.put("fetched_at", e.fetchedAt().toString());
            if (vectors) doc.put("vector",cached==null?embedding.embed(e.text(),true):cached.embed(e.text()));
            http.request("PUT", "/" + index + "/_create/" + e.chunkId(), doc);
        }
        http.request("POST", "/" + index + "/_refresh", Map.of());
        if (http.request("GET", "/" + index + "/_count", null).path("count").asInt() != rows.size())
            throw new IllegalStateException("Incomplete search snapshot");
        // Catch a revision or raw-text mutation occurring during the embedding/indexing run.
        if (!manifest(rows).equals(manifest(store.load(symbol, asOf, days, null, 20001))))
            throw new IllegalStateException("Source snapshot changed during indexing");
        if(cached!=null) {
            cached.verifyFrozen();
            System.out.println("DOCUMENT_EMBEDDING_CACHE_V1 reused="+cached.reused()+" generated="+cached.generated());
        }
        meta.put("ready", true);
        http.request("PUT", "/" + index + "/_mapping", Map.of("_meta", meta));
        http.request("PUT", "/" + index + "/_settings", Map.of("index.blocks.write", true));
        return rows.size();
    }

    @Override
    public List<Evidence> search(String symbol, String query, Instant asOf, int days, int topK) {
        return searchScoped(symbol,query,asOf,days,topK,null);
    }
    public List<Evidence> searchDocument(String symbol,String query,Instant asOf,int days,int topK,long documentId) {
        if(documentId<=0)throw new IllegalArgumentException("Invalid source document");
        return searchScoped(symbol,query,asOf,days,topK,documentId);
    }
    private List<Evidence> searchScoped(String symbol,String query,Instant asOf,int days,int topK,Long documentId) {
        EligibleEvidenceStore.validate(symbol, asOf, days);
        if (query == null || query.isBlank() || query.length() > 256 || topK < 1 || topK > 8)
            throw new IllegalArgumentException("Invalid search query");
        asOf = asOf.truncatedTo(ChronoUnit.MICROS);
        var meta = http.request("GET", "/" + index + "/_mapping", null).path(index).path("mappings").path("_meta");
        var settings = http.request("GET", "/" + index + "/_settings?flat_settings=true", null)
                .path(index).path("settings");
        if (!meta.path("ready").asBoolean() || meta.path("schema").asInt() != 1
                || !meta.path("symbol").asText().equals(symbol) || !meta.path("as_of").asText().equals(asOf.toString())
                || meta.path("days").asInt() != days || !settings.path("index.blocks.write").asBoolean())
            throw new IllegalStateException("Search snapshot is not frozen or does not match request scope");
        if (!mode.equals("bm25") && (!meta.path("embedding_model").asText().equals(embedding.model())
                || meta.path("dimensions").asInt() != embedding.dimensions()))
            throw new IllegalStateException("Search embedding version mismatch");
        var filters = new ArrayList<Object>(List.of(Map.of("term", Map.of("symbol", symbol)),
                Map.of("range", Map.of("accepted_at", Map.of("gte", asOf.minusSeconds(days * 86400L).toString(), "lte", asOf.toString()))),
                Map.of("range", Map.of("fetched_at", Map.of("lte", asOf.toString())))));
        if(documentId!=null)filters.add(Map.of("term",Map.of("document_id",documentId)));
        Object filter = Map.of("bool", Map.of("filter", filters));
        var rankings = new ArrayList<List<Long>>();
        var indexed = new HashMap<Long, JsonNode>();
        if (!mode.equals("vector")) rankings.add(hits(Map.of("bool", Map.of("filter", filters,
                "must", Map.of("match", Map.of("text", query)))), indexed));
        if (!mode.equals("bm25")) rankings.add(hits(Map.of("knn", Map.of("vector", Map.of(
                "vector", embedding.embed(query, false), "k", candidates, "filter", filter))), indexed));
        var ranked = mode.equals("hybrid") ? ReciprocalRankFusion.rank(rankings, 60) : rankings.getFirst();
        var current = store.load(symbol, asOf, days, ranked, 200).stream()
                .collect(java.util.stream.Collectors.toMap(Evidence::chunkId, e -> e));
        var result = new ArrayList<Evidence>();
        for (long id : ranked) {
            var e = current.get(id);
            var hit = indexed.get(id);
            // Any stale hit invalidates this generation; silently dropping it could hide coverage loss.
            if (e == null || documentId!=null&&e.documentId()!=documentId || e.documentId() != hit.path("document_id").asLong()
                    || !e.textSha256().equals(hit.path("text_hash").asText())
                    || !e.rawSha256().equals(hit.path("raw_hash").asText()))
                throw new IllegalStateException("Search evidence is stale; rebuild the snapshot");
            if (result.size() < topK) result.add(e);
        }
        return List.copyOf(result);
    }

    private List<Long> hits(Object query, Map<Long, JsonNode> indexed) {
        var response = http.request("POST", "/" + index + "/_search", Map.of("size", candidates,
                "query", query, "_source", List.of("chunk_id", "document_id", "text_hash", "raw_hash")));
        if (response.path("timed_out").asBoolean() || response.path("_shards").path("failed").asInt() != 0)
            throw new IllegalStateException("Incomplete search response");
        var hits = response.path("hits").path("hits");
        if (!hits.isArray()) throw new IllegalStateException("Malformed search response");
        var ids = new ArrayList<Long>();
        for (var hit : hits) {
            var source = hit.path("_source");
            long id = source.path("chunk_id").asLong();
            if (id <= 0) throw new IllegalStateException("Invalid search evidence ID");
            var previous = indexed.putIfAbsent(id, source);
            if (previous != null && !previous.equals(source)) throw new IllegalStateException("Inconsistent search evidence");
            ids.add(id);
        }
        return ids;
    }

    private static String manifest(List<Evidence> evidence) {
        return EligibleEvidenceStore.sha256(evidence.stream().map(Object::toString)
                .collect(java.util.stream.Collectors.joining("\n")));
    }
}
