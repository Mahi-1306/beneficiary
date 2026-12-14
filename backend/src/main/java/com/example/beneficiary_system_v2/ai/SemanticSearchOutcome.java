package com.example.beneficiary_system_v2.ai;

/**
 * Explicit outcome wrapper distinguishing disabled state, downstream failure,
 * and a valid HTTP 200 semantic search response (including legitimate empty results).
 */
public record SemanticSearchOutcome(
        Status status,
        SemanticRetrievalResponse response,
        String detail
) {
    public enum Status {
        DISABLED,
        FAILURE,
        SUCCESS
    }

    public static SemanticSearchOutcome disabled() {
        return new SemanticSearchOutcome(Status.DISABLED, null, "Semantic retrieval is disabled.");
    }

    public static SemanticSearchOutcome failure(String reason) {
        return new SemanticSearchOutcome(Status.FAILURE, null, reason);
    }

    public static SemanticSearchOutcome success(SemanticRetrievalResponse response) {
        return new SemanticSearchOutcome(Status.SUCCESS, response, null);
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS && response != null;
    }

    public boolean requiresFallback() {
        return status == Status.FAILURE || status == Status.DISABLED;
    }
}
