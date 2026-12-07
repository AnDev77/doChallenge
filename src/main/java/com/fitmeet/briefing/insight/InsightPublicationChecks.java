package com.fitmeet.briefing.insight;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

/** Release coverage gates are separate from model JSON validity and human semantic review. */
final class InsightPublicationChecks {
    static List<String> findings(JsonNode body) {
        var findings=new ArrayList<String>(); String end=body.path("reportPeriod").path("end").asText();
        var current=new ArrayList<JsonNode>();
        for(var fact:body.path("facts")) if(fact.path("kind").asText().equals("ACTUAL")&&fact.path("periodEnd").asText().equals(end)) current.add(fact);
        var required=requiredKeys(body.path("symbol").asText());
        for(String key:required) if(current.stream().noneMatch(f->(f.path("metric").asText()+":"+f.path("basis").asText()+":"+f.path("segment").asText()).equals(key))) findings.add("MISSING_CORE_FACT:"+key);
        var mentioned=new HashSet<String>();
        for(var section:body.path("sections")) for(var claim:section.path("claims")) claim.path("factIds").forEach(id->mentioned.add(id.asText()));
        for(var fact:current) {
            String key=fact.path("metric").asText()+":"+fact.path("basis").asText()+":"+fact.path("segment").asText();
            if(required.contains(key)&&!mentioned.contains(fact.path("id").asText())) findings.add("UNDISCUSSED_CORE_FACT:"+key);
        }
        for(var fact:body.path("facts")) if(fact.path("kind").asText().equals("GUIDANCE")&&!mentioned.contains(fact.path("id").asText())) findings.add("UNDISCUSSED_GUIDANCE:"+fact.path("id").asText());
        boolean specificRisk=false;
        for(var section:body.path("sections")) if(section.path("id").asText().equals("risks")) for(var claim:section.path("claims"))
            if(!claim.path("kind").asText().equals("UNKNOWN")&&!claim.path("evidenceIds").isEmpty()) specificRisk=true;
        if(!specificRisk) findings.add("SOURCE_SPECIFIC_RISK_MISSING");
        return List.copyOf(findings);
    }

    static Set<String> requiredFactIds(JsonNode body) {
        var keys=requiredKeys(body.path("symbol").asText());var result=new LinkedHashSet<String>();
        for(var fact:body.path("facts")) {
            String key=fact.path("metric").asText()+":"+fact.path("basis").asText()+":"+fact.path("segment").asText();
            if(fact.path("kind").asText().equals("GUIDANCE") || fact.path("kind").asText().equals("ACTUAL")
                    &&fact.path("periodEnd").asText().equals(body.path("reportPeriod").path("end").asText())&&keys.contains(key))
                result.add(fact.path("id").asText());
        }
        return Collections.unmodifiableSet(result);
    }
    private static List<String> requiredKeys(String symbol) {
        var required=new ArrayList<String>(List.of("revenue:GAAP:CONSOLIDATED","operating_income:GAAP:CONSOLIDATED","net_income:GAAP:CONSOLIDATED","operating_cash_flow:GAAP:CONSOLIDATED"));
        if(symbol.equals("CAMT")) required.addAll(List.of("gross_margin:GAAP:CONSOLIDATED","gross_margin:NON_GAAP:CONSOLIDATED","eps_diluted:GAAP:CONSOLIDATED","eps_diluted:NON_GAAP:CONSOLIDATED"));
        else required.addAll(List.of("capital_expenditure:GAAP:CONSOLIDATED","revenue:GAAP:SPACE","revenue:GAAP:CONNECTIVITY","revenue:GAAP:SI","consumer_service_lines:OPERATIONAL:CONNECTIVITY","monthly_consumer_arpu:OPERATIONAL:CONNECTIVITY"));
        return required;
    }
}
