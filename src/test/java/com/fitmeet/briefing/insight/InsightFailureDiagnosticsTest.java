package com.fitmeet.briefing.insight;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class InsightFailureDiagnosticsTest {
    @Test void identifiesStrictValidationFailureWithoutRejectedContent() {
        assertEquals("CLAIM_EVIDENCE",InsightFailureDiagnostics.code(new IllegalStateException(
            "Invalid model claim: evidence IDs must come from supplied evidence catalog")));
        assertEquals("NUMBER_GROUNDING",InsightFailureDiagnostics.code(new IllegalStateException(
            "Number not grounded in referenced facts or verified calculation; use number catalog")));
        assertEquals("EXPLICIT_RETRY_REQUIRED",InsightFailureDiagnostics.code(new IllegalStateException(
            "Previous generation failed or was interrupted; inspect run before explicit retry")));
    }
    @Test void neverLogsArbitraryProviderMessagesNestedCausesOrPrefixSpoofing() {
        for(Throwable error:new Throwable[]{
            new IllegalStateException("Invalid model JSON private response key=secret"),
            new IllegalStateException("provider private response",new RuntimeException("secret")),
            new IllegalArgumentException("Invalid model JSON"),new IllegalStateException()})
            assertEquals("UNCLASSIFIED",InsightFailureDiagnostics.code(error));
    }
}
