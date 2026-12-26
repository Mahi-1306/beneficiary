package com.example.beneficiary_system_v2.workflow;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Locale;

/**
 * Structured multi-attribute intent representation separating broad domain,
 * fine-grained sub-intent, home domicile, target activity, explicit requirements,
 * negative constraints, and unspecified attributes requiring later verification.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WorkflowIntent(
        String category,
        String subIntent,
        String beneficiaryType,
        String applicantType,
        String beneficiaryCategory,
        String benefitType,
        String homeState,
        String occupation,
        String educationLevel,
        String targetActivity,
        String queryClarity,
        List<String> keywords,
        List<String> explicitRequirements,
        List<String> negativeConstraints,
        List<String> unknownAttributes,
        List<String> clarificationQuestions
) {

    public WorkflowIntent {
        category = (category == null || category.isBlank()) ? "GENERAL" : category;
        subIntent = (subIntent == null || subIntent.isBlank()) ? "GENERAL" : subIntent;
        beneficiaryType = (beneficiaryType == null || beneficiaryType.isBlank()) ? "GENERAL" : beneficiaryType;
        applicantType = (applicantType == null || applicantType.isBlank()) ? deriveDefaultApplicantType(beneficiaryType) : applicantType;
        beneficiaryCategory = (beneficiaryCategory == null || beneficiaryCategory.isBlank()) ? "UNSPECIFIED" : beneficiaryCategory;
        benefitType = (benefitType == null || benefitType.isBlank()) ? "GENERAL_SUPPORT" : benefitType;
        homeState = (homeState == null || homeState.isBlank()) ? "UNSPECIFIED" : homeState;
        occupation = (occupation == null || occupation.isBlank()) ? "UNSPECIFIED" : occupation;
        educationLevel = (educationLevel == null || educationLevel.isBlank()) ? "UNSPECIFIED" : educationLevel;
        targetActivity = (targetActivity == null || targetActivity.isBlank()) ? "UNSPECIFIED" : targetActivity;
        queryClarity = (queryClarity == null || queryClarity.isBlank()) ? "CLEAR" : queryClarity;
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
        explicitRequirements = explicitRequirements == null ? List.of() : List.copyOf(explicitRequirements);
        negativeConstraints = negativeConstraints == null ? List.of() : List.copyOf(negativeConstraints);
        unknownAttributes = unknownAttributes == null ? List.of() : List.copyOf(unknownAttributes);
        clarificationQuestions = clarificationQuestions == null ? List.of() : List.copyOf(clarificationQuestions);
    }

    /** Backwards-compatible 13-arg constructor preserving existing callers. */
    public WorkflowIntent(
            String category,
            String subIntent,
            String beneficiaryType,
            String beneficiaryCategory,
            String benefitType,
            String homeState,
            String occupation,
            String educationLevel,
            String targetActivity,
            List<String> keywords,
            List<String> explicitRequirements,
            List<String> negativeConstraints,
            List<String> unknownAttributes
    ) {
        this(
                category,
                subIntent,
                beneficiaryType,
                deriveDefaultApplicantType(beneficiaryType),
                beneficiaryCategory,
                benefitType,
                homeState,
                occupation,
                educationLevel,
                targetActivity,
                "CLEAR",
                keywords,
                explicitRequirements,
                negativeConstraints,
                unknownAttributes,
                List.of()
        );
    }

    /** Backwards-compatible constructor for existing callers and tests. */
    public WorkflowIntent(
            String category,
            String beneficiaryType,
            String benefitType,
            List<String> keywords
    ) {
        this(
                category,
                "GENERAL",
                beneficiaryType,
                deriveDefaultApplicantType(beneficiaryType),
                "UNSPECIFIED",
                benefitType,
                "UNSPECIFIED",
                "GENERAL".equalsIgnoreCase(beneficiaryType) ? "UNSPECIFIED" : beneficiaryType,
                "UNSPECIFIED",
                "UNSPECIFIED",
                "CLEAR",
                keywords,
                List.of(),
                List.of(),
                List.of(),
                List.of()
        );
    }

    private static String deriveDefaultApplicantType(String beneficiaryType) {
        if (beneficiaryType == null || beneficiaryType.isBlank() || "GENERAL".equalsIgnoreCase(beneficiaryType)) {
            return "GENERAL";
        }
        return switch (beneficiaryType.trim().toUpperCase(Locale.ROOT)) {
            case "STUDENT" -> "STUDENT";
            case "FARMER" -> "FARMER";
            case "RESEARCHER" -> "RESEARCHER";
            case "EMPLOYEE" -> "EMPLOYEE";
            case "EDUCATIONAL_INSTITUTION" -> "EDUCATIONAL_INSTITUTION";
            case "NGO_ORGANIZATION" -> "NGO_ORGANIZATION";
            case "BUSINESS_ENTERPRISE" -> "BUSINESS_ENTERPRISE";
            default -> "INDIVIDUAL_CITIZEN";
        };
    }
}
