package com.example.beneficiary_system_v2.workflow;

public record CreateWorkflowRequest(
        String need,
        String originalNeed,
        String inputMode,
        String spokenLanguage
) {
    public CreateWorkflowRequest(String need) {
        this(need, null, null, null);
    }
}
