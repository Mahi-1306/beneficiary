package com.example.beneficiary_system_v2.algorithm;

public record EligibilityCriterion(
        String criterion,
        String yourValue,
        String requiredValue,
        boolean matched,
        String explanation
) {
}