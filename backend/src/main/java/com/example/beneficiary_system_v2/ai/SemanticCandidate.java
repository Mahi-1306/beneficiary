package com.example.beneficiary_system_v2.ai;

/**
 * Single candidate returned by the isolated semantic retrieval service.
 */
public record SemanticCandidate(
        Long schemeId,
        double semanticSimilarity
) {
}
