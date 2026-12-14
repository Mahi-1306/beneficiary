package com.example.beneficiary_system_v2.workflow;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DocumentRequirement(
        String documentType,
        boolean mandatory,
        String requirementType,
        String conditionDescription,
        String label
) {
    public DocumentRequirement(String documentType, boolean mandatory) {
        this(
                documentType,
                mandatory,
                mandatory ? "MANDATORY" : "OPTIONAL",
                null,
                documentType
        );
    }
}
