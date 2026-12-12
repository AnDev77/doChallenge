package com.fitmeet.briefing.retrieval;

import com.fitmeet.briefing.retrieval.EvidenceRetriever.Evidence;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** DB eligibility is authoritative; search-engine text is never trusted as evidence. */
public class EligibleEvidenceStore implements EvidenceSourceStore {
    private final JdbcTemplate jdbc;
    public EligibleEvidenceStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Evidence> load(String symbol, Instant asOf, int days, List<Long> ids, int limit) {
        validate(symbol, asOf, days);
        if (limit < 1 || limit > 20001 || (ids != null && ids.size() > 200))
            throw new IllegalArgumentException("Evidence bound exceeded");
        if (ids != null && ids.isEmpty()) return List.of();
        var sql = new StringBuilder("""
            SELECT c.id,c.document_id,c.ordinal_no,c.section_text,c.text_sha256,
                   d.symbol,d.accession,d.source_url,d.raw_sha256,d.accepted_at,d.fetched_at
              FROM rag_chunk c JOIN rag_document d ON d.id=c.document_id
             WHERE d.symbol=? AND d.index_status='KEYWORD_READY'
               AND d.accepted_at>=? AND d.accepted_at<=? AND d.fetched_at<=?
               AND NOT EXISTS (SELECT 1 FROM rag_document newer
                 WHERE newer.symbol=d.symbol AND newer.accession=d.accession
                   AND newer.document_name=d.document_name AND newer.fetched_at<=?
                   AND (newer.fetched_at>d.fetched_at OR
                        (newer.fetched_at=d.fetched_at AND newer.id>d.id)))
            """);
        var cutoff = LocalDateTime.ofInstant(asOf, ZoneOffset.UTC);
        var args = new ArrayList<Object>(List.of(symbol,
                LocalDateTime.ofInstant(asOf.minusSeconds(days * 86400L), ZoneOffset.UTC), cutoff, cutoff, cutoff));
        if (ids != null) {
            sql.append(" AND c.id IN (").append(String.join(",", java.util.Collections.nCopies(ids.size(), "?"))).append(")");
            args.addAll(ids);
        }
        sql.append(" ORDER BY c.id LIMIT ?");
        args.add(limit);
        var result = jdbc.query(sql.toString(), (rs, n) -> new Evidence(rs.getLong(1), rs.getLong(2),
                rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                rs.getString(8), rs.getString(9), rs.getObject(10, LocalDateTime.class).toInstant(ZoneOffset.UTC),
                rs.getObject(11, LocalDateTime.class).toInstant(ZoneOffset.UTC)), args.toArray());
        for (var e : result) if (!sha256(e.text()).equals(e.textSha256()))
            throw new IllegalStateException("Evidence hash mismatch");
        return result;
    }

    public static void validate(String symbol, Instant asOf, int days) {
        if (symbol == null || !symbol.matches("[A-Z][A-Z0-9.]{0,11}") || asOf == null || days < 1 || days > 365)
            throw new IllegalArgumentException("Invalid evidence scope");
    }

    public static String sha256(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
