package com.fitmeet.briefing.insight;

import java.util.Map;

/** Fixed diagnostic codes only. Never copy provider responses or rejected prose into logs. */
final class InsightFailureDiagnostics {
    private static final Map<String,String> CODES=Map.ofEntries(
        Map.entry("Invalid model JSON","MODEL_JSON"),
        Map.entry("Oversized model output","MODEL_OUTPUT_SIZE"),
        Map.entry("Invalid model sections","MODEL_SECTIONS"),
        Map.entry("Invalid model section","MODEL_SECTION"),
        Map.entry("Invalid model claim: exactly id,text,kind,factIds,evidenceIds required","CLAIM_FIELDS"),
        Map.entry("Invalid model claim: unique valid claim ID required","CLAIM_ID"),
        Map.entry("Invalid model claim: text must contain 1..1000 characters; split long claims","CLAIM_LENGTH"),
        Map.entry("Invalid model claim: unsupported kind","CLAIM_KIND"),
        Map.entry("Invalid model claim: evidence IDs must come from supplied evidence catalog","CLAIM_EVIDENCE"),
        Map.entry("Invalid model claim: non-UNKNOWN claims require evidence IDs","CLAIM_EVIDENCE_MISSING"),
        Map.entry("Unknown or duplicate fact reference","FACT_REFERENCE"),
        Map.entry("UNKNOWN claim must not assert financial facts","UNKNOWN_FINANCIAL_ASSERTION"),
        Map.entry("Guidance presented as actual fact or interpretation","GUIDANCE_KIND"),
        Map.entry("Number expression lacks referenced source facts","NUMBER_REFERENCE"),
        Map.entry("Invalid number expression","NUMBER_EXPRESSION"),
        Map.entry("Number not grounded in referenced facts or verified calculation; use number catalog","NUMBER_GROUNDING"),
        Map.entry("Guidance amount, qualifier or period omitted","GUIDANCE_QUALIFIER_PERIOD"),
        Map.entry("Rendered claim too long","RENDERED_CLAIM_LENGTH"),
        Map.entry("Rendered section title too long","RENDERED_SECTION_LENGTH"),
        Map.entry("Rendered title too long","RENDERED_TITLE_LENGTH"),
        Map.entry("Sales pipeline translation rejected","PIPELINE_TRANSLATION"),
        Map.entry("Latest quarterly revenue amount missing from highlights prose","REVENUE_COVERAGE"),
        Map.entry("Previous generation failed or was interrupted; inspect run before explicit retry","EXPLICIT_RETRY_REQUIRED")
    );
    static String code(Throwable error) {
        if(!(error instanceof IllegalStateException)||error.getMessage()==null) return "UNCLASSIFIED";
        return CODES.getOrDefault(error.getMessage(),"UNCLASSIFIED");
    }
    private InsightFailureDiagnostics() {}
}
