package com.example.beneficiary_system_v2.workflow;

import java.util.List;

/**
 * Deterministic pre-eligibility recommendation explanation distinguishing match rationale,
 * official verification status, application availability, and unverified AIBERA conditions.
 */
public record RecommendationExplanation(
        Long schemeId,
        String matchReason,
        List<String> matchedAttributes,
        List<String> keyConditions,
        List<String> unknownAttributesRequiringVerification,
        String officialSourceUrl,
        String jurisdictionStatus,
        String verificationStatus,
        String availabilityStatus,
        String recommendationTier,
        String tierLabel
) {
    public RecommendationExplanation(
            Long schemeId,
            String matchReason,
            List<String> matchedAttributes,
            List<String> keyConditions,
            List<String> unknownAttributesRequiringVerification,
            String officialSourceUrl,
            String jurisdictionStatus,
            String verificationStatus,
            String availabilityStatus
    ) {
        this(
                schemeId,
                matchReason,
                matchedAttributes,
                keyConditions,
                unknownAttributesRequiringVerification,
                officialSourceUrl,
                jurisdictionStatus,
                verificationStatus,
                availabilityStatus,
                "PRIMARY",
                "Primary Recommendation"
        );
    }

    public RecommendationExplanation(
            Long schemeId,
            String matchReason,
            List<String> matchedAttributes,
            List<String> keyConditions,
            List<String> unknownAttributesRequiringVerification,
            String officialSourceUrl,
            String jurisdictionStatus
    ) {
        this(
                schemeId,
                matchReason,
                matchedAttributes,
                keyConditions,
                unknownAttributesRequiringVerification,
                officialSourceUrl,
                jurisdictionStatus,
                "UNVERIFIED",
                "UNVERIFIED_AVAILABILITY",
                "PRIMARY",
                "Primary Recommendation"
        );
    }
}
