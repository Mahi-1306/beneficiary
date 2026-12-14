package com.example.beneficiary_system_v2.ai;

import java.util.List;

/**
 * Validated response payload returned by POST /api/v1/retrieve.
 */
public record SemanticRetrievalResponse(
        List<SemanticCandidate> results,
        int embeddingCount
) {
}
