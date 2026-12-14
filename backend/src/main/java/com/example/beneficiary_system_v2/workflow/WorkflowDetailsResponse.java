package com.example.beneficiary_system_v2.workflow;

import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowDetailsResponse(
        BeneficiaryWorkflow workflow,
        List<GovernmentScheme> recommendedSchemes,
        GovernmentScheme selectedScheme
) {
    public WorkflowDetailsResponse(BeneficiaryWorkflow workflow, List<GovernmentScheme> recommendedSchemes) {
        this(workflow, recommendedSchemes, null);
    }
}

