package com.fitmeet.briefing.insight;

import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.math.BigDecimal;

/** Separate real-source acceptance, not an LLM-quality test or part of the synthetic regression count. */
public final class LiveFilingFactAudit {
    public static void main(String[] args) throws Exception {
        if(args.length!=3||!Set.of("CAMT","SPCX").contains(args[0])||!args[2].matches("[a-f0-9]{64}"))
            throw new IllegalArgumentException("symbol raw-file expected-sha256 required");
        byte[] raw=Files.readAllBytes(Path.of(args[1]));
        String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
        if(!sha.equals(args[2])) throw new IllegalStateException("Original source hash differs");
        var facts=new FinancialFactExtractor().extract(raw,args[0],args[0].equals("CAMT")?"0001109138":"0001181412");
        var expected=args[0].equals("SPCX")?List.of(
            "revenue|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|14575000000",
            "revenue|GAAP|CONSOLIDATED|2025-07-01|2025-09-30|5576000000",
            "operating_income|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|2791000000",
            "net_income|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|4404000000",
            "net_income|GAAP|CONSOLIDATED|2026-01-01|2026-09-30|-413000000",
            "eps_diluted|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|0.35",
            "operating_cash_flow|GAAP|CONSOLIDATED|2026-01-01|2026-09-30|13097000000",
            "ppe_cash_outflow|GAAP|CONSOLIDATED|2026-01-01|2026-09-30|-48069000000",
            "capital_expenditure|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|19593000000",
            "revenue|GAAP|SPACE|2026-07-01|2026-09-30|1767000000",
            "revenue|GAAP|CONNECTIVITY|2026-07-01|2026-09-30|5248000000",
            "revenue|GAAP|SI|2026-07-01|2026-09-30|7560000000",
            "consumer_service_lines|OPERATIONAL|CONNECTIVITY|null|2026-09-30|13600000",
            "monthly_consumer_arpu|OPERATIONAL|CONNECTIVITY|2026-07-01|2026-09-30|69"
        ):List.of(
            "revenue|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|161300000",
            "revenue|GAAP|CONSOLIDATED|2025-07-01|2025-09-30|126000000",
            "gross_margin|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|50.0",
            "gross_margin|NON_GAAP|CONSOLIDATED|2026-07-01|2026-09-30|51.1",
            "operating_income|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|39800000",
            "net_income|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|42800000",
            "eps_diluted|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|0.84",
            "operating_cash_flow|GAAP|CONSOLIDATED|2026-07-01|2026-09-30|71100000",
            "revenue|GAAP|CONSOLIDATED|2026-10-01|2026-12-31|180000000",
            "revenue|GAAP|CONSOLIDATED|2026-01-01|2026-12-31|595000000",
            "revenue|GAAP|CONSOLIDATED|2027-01-01|2027-12-31|800000000");
        for(String entry:expected) {
            String[] p=entry.split("\\|");
            if(facts.stream().noneMatch(f->(f.metric()+"|"+f.basis()+"|"+f.segment()+"|"+f.start()+"|"+f.end()).equals(String.join("|",Arrays.copyOf(p,5)))&&f.value().compareTo(new BigDecimal(p[5]))==0))
                throw new IllegalStateException("Expected original financial fact missing: "+entry);
        }
        if(facts.stream().anyMatch(f->f.location().isBlank()||f.excerpt().isBlank())) throw new IllegalStateException("Missing traceability");
        if(args[0].equals("CAMT")&&(facts.stream().filter(f->f.kind().equals("GUIDANCE")).count()!=3
                || facts.stream().noneMatch(f->f.kind().equals("GUIDANCE")&&f.end().getYear()==2027&&f.qualifier().equals("GREATER_THAN"))))
            throw new IllegalStateException("Original guidance qualifiers missing");
        System.out.println("LIVE_FILING_FACTS_PASSED symbol="+args[0]+" rawSha256="+sha+" bytes="+raw.length+" facts="+facts.size()+" originalChecks="+expected.size());
        for(var f:facts) System.out.println(f.metric()+"|"+f.basis()+"|"+f.segment()+"|"+f.start()+"|"+f.end()+"|"+f.value()+"|"+f.unit()+"|"+f.kind()+"|"+f.qualifier());
    }
}
