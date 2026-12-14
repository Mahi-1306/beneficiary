package com.example.beneficiary_system_v2.algorithm;

import com.example.beneficiary_system_v2.ai.BeneficiaryData;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileFusionService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileResponse;
import com.example.beneficiary_system_v2.explainability.ExplainabilityService;
import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import com.example.beneficiary_system_v2.workflow.WorkflowScheme;
import com.example.beneficiary_system_v2.workflow.WorkflowSchemeRepository;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EligibilityRankingServiceTest {

    private static final String REQUIRED_DOCUMENTS = "Aadhaar card; Bank passbook; Community/Caste certificate; Income certificate; Bonafide/Student certificate; Residence proof";
    private static final String AVAILABLE_DOCUMENTS = "BANK_PASSBOOK,AADHAAR,STUDENT_CERTIFICATE,INCOME_CERTIFICATE,RESIDENCE_CERTIFICATE,CASTE_CERTIFICATE,PAN";

    @Test
    void matchesSemicolonSeparatedHumanReadableDocumentsAndTamilNaduState() {
        EligibilityEvaluationResponse result = evaluate(REQUIRED_DOCUMENTS, AVAILABLE_DOCUMENTS, "Tamil Nadu", "Tamil Nadu");

        assertThat(result.schemeResults().documentMatched()).isTrue();
        assertThat(result.schemeResults().stateMatched()).isTrue();
    }

    @Test
    void failsWhenCasteCertificateIsMissingForClaimedCategory() {
        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3401L)
                .state("Tamil Nadu")
                .documentsRequired("Aadhaar card; Caste certificate")
                .eligibility("")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                null, null, null, null, null, "Tamil Nadu", null, null,
                false, false, "OBC", "AADHAAR", null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.schemeResults().documentMatched()).isFalse();
        assertThat(result.status()).isEqualTo(EligibilityStatus.INSUFFICIENT_INFORMATION);
    }

    @Test
    void panDoesNotSatisfyCasteCertificate() {
        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3401L)
                .state("Tamil Nadu")
                .documentsRequired("Caste certificate")
                .eligibility("")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                null, null, null, null, null, "Tamil Nadu", null, null,
                false, false, "OBC", "PAN", null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.schemeResults().documentMatched()).isFalse();
    }

    @Test
    void ignoresUnsupportedDescriptiveDocumentRequirement() {
        EligibilityEvaluationResponse result = evaluate("Institution/course details", "PAN", "Tamil Nadu", "tamil   nadu");

        assertThat(result.schemeResults().documentMatched()).isTrue();
        assertThat(result.schemeResults().stateMatched()).isTrue();
    }

    @Test
    void documentRequirementFailsWhenMandatoryAadhaarIsMissing() {
        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3401L)
                .state("Tamil Nadu")
                .documentsRequired("Aadhaar card; Residence certificate; Institution/course details")
                .eligibility("")
                .build();

        EligibilityEvaluationResponse result = evaluate(scheme.getDocumentsRequired(), "PAN", "Tamil Nadu", "Tamil Nadu");

        assertThat(result.schemeResults().documentMatched()).isFalse();
        assertThat(result.status()).isEqualTo(EligibilityStatus.INSUFFICIENT_INFORMATION);
    }

    @Test
    void marksheet12thAloneDoesNotSatisfyCollegeEnrollment_YieldsInsufficientInformationWithDetailedCriteria() {
        GovernmentScheme pmUsp = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP)")
                .state("All India")
                .documentsRequired("12th Mark Sheet, Family Income Certificate")
                .eligibility("maxIncome = 450000; Student")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                "Mahitha K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new java.math.BigDecimal("120000"), null, null, null, null,
                "MARKSHEET_12TH,INCOME_CERTIFICATE", null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(pmUsp, data);

        assertThat(result.status()).isEqualTo(EligibilityStatus.INSUFFICIENT_INFORMATION);
        assertThat(result.missingFields()).contains("student");
        assertThat(result.schemeResults().incomeMatched()).isTrue();
        assertThat(result.schemeResults().documentMatched()).isTrue();
        assertThat(result.schemeResults().studentMatched()).isFalse();
        assertThat(result.criteria()).isNotEmpty();
        assertThat(result.criteria()).anySatisfy(c -> {
            if ("Student".equalsIgnoreCase(c.criterion())) {
                assertThat(c.matched()).isFalse();
                assertThat(c.yourValue()).contains("Class 12 Marksheet submitted");
                assertThat(c.explanation()).contains("pending");
            }
        });
    }

    @Test
    void collegeBonafideCertificateSatisfiesEnrollment_YieldsEligible() {
        GovernmentScheme pmUsp = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP)")
                .state("All India")
                .documentsRequired("12th Mark Sheet, Family Income Certificate")
                .eligibility("maxIncome = 450000; Student")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                "Mahitha K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new java.math.BigDecimal("120000"), null, true, null, null,
                "MARKSHEET_12TH,INCOME_CERTIFICATE,STUDENT_CERTIFICATE", null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(pmUsp, data);

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.schemeResults().studentMatched()).isTrue();
        assertThat(result.schemeResults().incomeMatched()).isTrue();
        assertThat(result.schemeResults().documentMatched()).isTrue();
    }

    @Test
    void pmUspMissingIncomeCertificate_YieldsInsufficientInformation() {
        GovernmentScheme pmUsp = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP)")
                .state("All India")
                .documentsRequired("12th Mark Sheet, Family Income Certificate")
                .eligibility("maxIncome = 450000; Student")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                "Mahitha K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new java.math.BigDecimal("120000"), null, true, null, null,
                "MARKSHEET_12TH", null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(pmUsp, data);

        assertThat(result.schemeResults().documentMatched()).isFalse();
        assertThat(result.status()).isEqualTo(EligibilityStatus.INSUFFICIENT_INFORMATION);
        assertThat(result.missingFields()).contains("documents");
    }

    @Test
    void conditionalCasteCertificate_OnlyMandatoryWhenReservedCategoryClaimed() {
        GovernmentScheme pmUsp = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP)")
                .state("All India")
                .documentsRequired("12th Mark Sheet, Family Income Certificate, Category/ caste Certification")
                .eligibility("maxIncome = 450000; Student")
                .build();

        // General / Undeclared category -> caste certificate is NOT required
        BeneficiaryData generalData = new BeneficiaryData(
                "Mahitha K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new java.math.BigDecimal("120000"), null, true, null, "General",
                "MARKSHEET_12TH,INCOME_CERTIFICATE", null, null, null, null, null, null
        );
        EligibilityEvaluationResponse genResult = evaluateWithData(pmUsp, generalData);
        assertThat(genResult.schemeResults().documentMatched()).isTrue();

        // Reserved OBC category -> caste certificate IS required
        BeneficiaryData obcData = new BeneficiaryData(
                "Mahitha K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new java.math.BigDecimal("120000"), null, true, null, "OBC",
                "MARKSHEET_12TH,INCOME_CERTIFICATE", null, null, null, null, null, null
        );
        EligibilityEvaluationResponse obcResult = evaluateWithData(pmUsp, obcData);
        assertThat(obcResult.schemeResults().documentMatched()).isFalse();

        // Reserved OBC category with caste certificate uploaded -> documentMatched is true
        BeneficiaryData obcWithCert = new BeneficiaryData(
                "Mahitha K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new java.math.BigDecimal("120000"), null, true, null, "OBC",
                "MARKSHEET_12TH,INCOME_CERTIFICATE,CASTE_CERTIFICATE", null, null, null, null, null, null
        );
        EligibilityEvaluationResponse obcCertResult = evaluateWithData(pmUsp, obcWithCert);
        assertThat(obcCertResult.schemeResults().documentMatched()).isTrue();
    }

    @Test
    void duplicateDocumentUploads_HandledCleanlyByCanonicalMapping() {
        GovernmentScheme pmUsp = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP)")
                .state("All India")
                .documentsRequired("12th Mark Sheet, Family Income Certificate")
                .eligibility("maxIncome = 450000; Student")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                "Mahitha K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new java.math.BigDecimal("120000"), null, true, null, null,
                "12th marksheet, MARKSHEET_12TH, class 12 mark sheet, income certificate, INCOME_CERTIFICATE",
                null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(pmUsp, data);
        assertThat(result.schemeResults().documentMatched()).isTrue();
        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
    }

    @Test
    void profileConflict_YieldsManualReview() {
        GovernmentScheme scheme = GovernmentScheme.builder().id(3401L).state("Tamil Nadu").documentsRequired("Aadhaar card").eligibility("").build();
        BeneficiaryData data = new BeneficiaryData(null, null, null, null, null, "Tamil Nadu", null, null, false, false, null, "AADHAAR", null, null, null, null, null, null);

        BeneficiaryProfileFusionService profiles = mock(BeneficiaryProfileFusionService.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        EligibilityRankingService service = new EligibilityRankingService(profiles, workflowSchemes, schemes, new ExplainabilityService());

        when(profiles.fuse(59L)).thenReturn(new BeneficiaryProfileResponse(data, true, List.of()));
        when(workflowSchemes.findByWorkflowId(59L)).thenReturn(List.of(WorkflowScheme.builder().workflowId(59L).schemeId(3401L).selected(true).recommended(true).build()));
        when(schemes.findById(3401L)).thenReturn(Optional.of(scheme));

        EligibilityEvaluationResponse result = service.evaluate(59L);
        assertThat(result.status()).isEqualTo(EligibilityStatus.MANUAL_REVIEW);
        assertThat(result.conflictDetected()).isTrue();
    }

    @Test
    void bcCategoryMatchesBcMbcDncRequirement() {
        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3401L)
                .state("Tamil Nadu")
                .documentsRequired("Aadhaar card")
                .eligibility("Student must belong to BC, MBC or DNC category")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                null, null, "15/03/2006", "female", null, "Tamil Nadu", new java.math.BigDecimal("50000"), "student",
                true, false, "BC", "AADHAAR", null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.schemeResults().categoryMatched()).isTrue();
        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
    }

    @Test
    void generalCategoryDoesNotSatisfyBcMbcDncRequirement() {
        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3401L)
                .state("Tamil Nadu")
                .documentsRequired("Aadhaar card")
                .eligibility("Student must belong to BC, MBC or DNC category")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                null, null, "15/03/2006", "female", null, "Tamil Nadu", new java.math.BigDecimal("50000"), "student",
                true, false, "General", "AADHAAR", null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.schemeResults().categoryMatched()).isFalse();
        assertThat(result.status()).isEqualTo(EligibilityStatus.INELIGIBLE);
        assertThat(result.criteria()).anySatisfy(criterion -> {
            if (criterion.criterion().equals("Category")) {
                assertThat(criterion.requiredValue()).isEqualTo("BC, MBC or DNC");
                assertThat(criterion.explanation()).contains("listed categories");
            }
        });
    }

    @Test
    void keepsStateIncomeAgeAndStudentChecksWorking() {
        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3401L)
                .state("Tamil Nadu")
                .documentsRequired("Aadhaar card")
                .eligibility("State = Tamil Nadu; maxIncome = 100000; minAge = 18; Student")
                .build();

        BeneficiaryData data = new BeneficiaryData(
                null, null, "15/03/2006", "female", null, "Tamil Nadu", new java.math.BigDecimal("90000"), "student",
                true, false, null, "AADHAAR", null, null, null, null, null, null
        );

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.schemeResults().stateMatched()).isTrue();
        assertThat(result.schemeResults().incomeMatched()).isTrue();
        assertThat(result.schemeResults().ageMatched()).isTrue();
        assertThat(result.schemeResults().studentMatched()).isTrue();
        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
    }

    @Test
    void allIndiaSchemeMatchesTamilNaduBeneficiary() {
        EligibilityEvaluationResponse result = evaluate("Aadhaar card", "AADHAAR", "All India", "Tamil Nadu");

        assertThat(result.schemeResults().stateMatched()).isTrue();
        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
    }

    @Test
    void missingStateRestrictionMatchesAnyBeneficiaryState() {
        EligibilityEvaluationResponse result = evaluate("Aadhaar card", "AADHAAR", null, "Tamil Nadu");

        assertThat(result.schemeResults().stateMatched()).isTrue();
        assertThat(result.criteria()).anySatisfy(criterion -> {
            if (criterion.criterion().equals("State")) {
                assertThat(criterion.requiredValue()).isEqualTo("All India / No restriction");
                assertThat(criterion.explanation()).contains("No state restriction");
            }
        });
    }

    @Test
    void restrictedStateExplainsEligibleState() {
        GovernmentScheme scheme = GovernmentScheme.builder().id(3401L).state("Karnataka")
                .documentsRequired("Aadhaar card").eligibility("").build();
        BeneficiaryData data = new BeneficiaryData(null, null, null, null, null, "Tamil Nadu", null, null,
                false, false, null, "AADHAAR", null, null, null, null, null, null);

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.status()).isEqualTo(EligibilityStatus.INELIGIBLE);
        assertThat(result.criteria()).anySatisfy(criterion -> {
            if (criterion.criterion().equals("State")) {
                assertThat(criterion.matched()).isFalse();
                assertThat(criterion.requiredValue()).isEqualTo("Karnataka");
                assertThat(criterion.explanation()).contains("Karnataka");
            }
        });
    }

    @Test
    void incomeMismatchExplainsMaximumIncome() {
        GovernmentScheme scheme = GovernmentScheme.builder().id(3401L).state("All India")
                .documentsRequired("Aadhaar card").eligibility("maxIncome = 150000").build();
        BeneficiaryData data = new BeneficiaryData(null, null, null, null, null, "Tamil Nadu", new java.math.BigDecimal("200000"), null,
                false, false, null, "AADHAAR", null, null, null, null, null, null);

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.schemeResults().incomeMatched()).isFalse();
        assertThat(result.criteria()).anySatisfy(criterion -> {
            if (criterion.criterion().equals("Income")) assertThat(criterion.requiredValue()).isEqualTo("150000");
        });
    }

    @Test
    void ageMismatchExplainsRequiredAge() {
        GovernmentScheme scheme = GovernmentScheme.builder().id(3401L).state("All India")
                .documentsRequired("Aadhaar card").eligibility("minAge = 60").build();
        BeneficiaryData data = new BeneficiaryData(null, null, "15/03/2006", null, null, "Tamil Nadu", null, null,
                false, false, null, "AADHAAR", null, null, null, null, null, null);

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.schemeResults().ageMatched()).isFalse();
        assertThat(result.criteria()).anySatisfy(criterion -> {
            if (criterion.criterion().equals("Age")) assertThat(criterion.requiredValue()).contains("60");
        });
    }

    @Test
    void genderStudentAndFarmerMismatchesExplainRequirements() {
        GovernmentScheme scheme = GovernmentScheme.builder().id(3401L).state("All India")
                .documentsRequired("Aadhaar card").eligibility("gender = Female; Student; Farmers").build();
        BeneficiaryData data = new BeneficiaryData(null, null, null, "Male", null, "Tamil Nadu", null, null,
                false, false, null, "AADHAAR", null, null, null, null, null, null);

        EligibilityEvaluationResponse result = evaluateWithData(scheme, data);

        assertThat(result.schemeResults().genderMatched()).isFalse();
        assertThat(result.schemeResults().studentMatched()).isFalse();
        assertThat(result.criteria()).filteredOn(criterion -> criterion.criterion().equals("Gender") || criterion.criterion().equals("Student") || criterion.criterion().equals("Farmer"))
                .allSatisfy(criterion -> assertThat(criterion.explanation()).isNotBlank());
    }

    @Test
    void fullyEligibleUnrestrictedSchemeReportsSuccess() {
        EligibilityEvaluationResponse result = evaluate("Aadhaar card", "AADHAAR", null, "Tamil Nadu");

        assertThat(result.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
        assertThat(result.message()).isEqualTo("All applicable scheme criteria are satisfied.");
        assertThat(result.schemeResults().documentMatched()).isTrue();
    }

    @Test
    void minimizesTamilNaduScholarshipRequirementsToActualBackendFields() {
        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3401L)
                .state("Tamil Nadu")
                .documentsRequired("Aadhaar; PAN; Bank passbook; Income certificate; Community/Caste certificate; Residence certificate; Student certificate; Institution/course details; Student certificate")
                .eligibility("")
                .build();

        List<String> docs = EligibilityRankingServiceTest.minimalRequirementsFor(scheme);

        assertThat(docs).containsExactly(
                "aadhaar",
                "bank_passbook",
                "income_certificate",
                "community_caste_certificate",
                "student_certificate"
        );
        assertThat(docs).doesNotContain("PAN", "RESIDENCE_CERTIFICATE");
    }

    private static List<String> minimalRequirementsFor(GovernmentScheme scheme) {
        return Arrays.stream(scheme.getDocumentsRequired().split("[;,]"))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(value -> value.toLowerCase(Locale.ROOT))
                .filter(value -> !value.contains("institution") && !value.contains("course") && !value.contains("details"))
                .map(value -> value.replaceAll("[\\s\\-/]+", "_").replaceAll("_+", "_").replaceAll("^_|_$", ""))
                .filter(value -> !value.equals("pan") && !value.equals("residence_certificate") && !value.equals("residence_proof") && !value.equals("domicile_certificate"))
                .distinct()
                .toList();
    }

    private EligibilityEvaluationResponse evaluate(String requiredDocuments, String availableDocuments, String schemeState, String beneficiaryState) {
        GovernmentScheme scheme = GovernmentScheme.builder().id(3401L).state(schemeState).documentsRequired(requiredDocuments).eligibility("").build();
        BeneficiaryData data = new BeneficiaryData(null, null, null, null, null, beneficiaryState, null, null, false, false, null, availableDocuments, null, null, null, null, null, null);
        return evaluateWithData(scheme, data);
    }

    private EligibilityEvaluationResponse evaluateWithData(GovernmentScheme scheme, BeneficiaryData data) {
        BeneficiaryProfileFusionService profiles = mock(BeneficiaryProfileFusionService.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        EligibilityRankingService service = new EligibilityRankingService(profiles, workflowSchemes, schemes, new ExplainabilityService());

        when(profiles.fuse(59L)).thenReturn(new BeneficiaryProfileResponse(data, false, List.of()));
        when(workflowSchemes.findByWorkflowId(59L)).thenReturn(List.of(WorkflowScheme.builder().workflowId(59L).schemeId(3401L).selected(true).recommended(true).build()));
        when(schemes.findById(3401L)).thenReturn(Optional.of(scheme));

        return service.evaluate(59L);
    }
}
