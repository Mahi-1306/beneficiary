package com.example.beneficiary_system_v2.scheme;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record SchemeRequest(
        @NotBlank @Size(max = 500) String schemeName,
        String category,
        String description,
        String benefits,
        String eligibility,
        String documentsRequired,
        String officialLink,
        String applicationLink,
        String applicationUrl,
        String state,
        String department,
        String ministry,
        String beneficiaryType,
        Integer ageMin,
        Integer ageMax,
        Long incomeMax,
        String genderCriteria,
        String casteCriteria,
        Boolean bplRequired,
        Boolean disabilityRequired,
        String residenceCriteria,
        String keywords,
        String status,
        LocalDate launchDate,
        Integer eligibilityScore,
        Boolean active,
        Long recommendationCount
) {}
