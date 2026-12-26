package com.example.beneficiary_system_v2.workflow;

import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowDetailsResponse(
        BeneficiaryWorkflow workflow,
        List<GovernmentScheme> recommendedSchemes,
        GovernmentScheme selectedScheme,
        List<RecommendationExplanation> recommendationExplanations,
        String retrievalStatus,
        List<GovernmentScheme> primarySchemes,
        List<GovernmentScheme> alternativeSchemes,
        List<String> clarificationQuestions
) {
    public WorkflowDetailsResponse(BeneficiaryWorkflow workflow, List<GovernmentScheme> recommendedSchemes) {
        this(workflow, recommendedSchemes, null, null, null, null, null, null);
    }

    public WorkflowDetailsResponse(
            BeneficiaryWorkflow workflow,
            List<GovernmentScheme> recommendedSchemes,
            GovernmentScheme selectedScheme
    ) {
        this(workflow, recommendedSchemes, selectedScheme, null, null, null, null, null);
    }

    public WorkflowDetailsResponse(
            BeneficiaryWorkflow workflow,
            List<GovernmentScheme> recommendedSchemes,
            GovernmentScheme selectedScheme,
            List<RecommendationExplanation> recommendationExplanations
    ) {
        this(workflow, recommendedSchemes, selectedScheme, recommendationExplanations, null, null, null, null);
    }
}
