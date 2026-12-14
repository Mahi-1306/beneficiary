package com.example.beneficiary_system_v2.workflow;

import com.example.beneficiary_system_v2.ai.BeneficiaryData;
import com.example.beneficiary_system_v2.ai.GeminiIntentService;
import com.example.beneficiary_system_v2.algorithm.EligibilityRankingService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileFusionService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileResponse;
import com.example.beneficiary_system_v2.document.DocumentClassification;
import com.example.beneficiary_system_v2.document.DocumentClassificationService;
import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PmUspDocumentRequirementsTest {

    @Mock
    private BeneficiaryWorkflowRepository beneficiaryWorkflowRepository;

    @Mock
    private WorkflowSchemeRepository workflowSchemeRepository;

    @Mock
    private GovernmentSchemeRepository governmentSchemeRepository;

    @Mock
    private DeterministicIntentService deterministicIntentService;

    @Mock
    private GeminiIntentService geminiIntentService;

    @Mock
    private SchemeRecommendationService schemeRecommendationService;

    @Mock
    private SchemeSelectionService schemeSelectionService;

    @Mock
    private BeneficiaryProfileFusionService beneficiaryProfileFusionService;

    @Mock
    private EligibilityRankingService eligibilityRankingService;

    private BeneficiaryWorkflowController controller;
    private GovernmentScheme pmUspScheme;

    private static final String PM_USP_DOCS_RAW = "The following documents need to be uploaded on the Portal at the time of application:\n" +
            "a. FRESH: 12th Mark Sheet, Family Income Certificate, Category/ caste Certification for reserved category students, Disability Certificate (if applicable)\n" +
            "b. RENEWAL: Previous Year Mark Sheet\n" +
            "The copy of above-mentioned documents must be provided to the institutes at the time of verification, if sought for by the Institute Nodal Officer (INO).";

    @BeforeEach
    void setUp() {
        controller = new BeneficiaryWorkflowController(
                beneficiaryWorkflowRepository,
                workflowSchemeRepository,
                governmentSchemeRepository,
                deterministicIntentService,
                geminiIntentService,
                schemeRecommendationService,
                schemeSelectionService,
                beneficiaryProfileFusionService,
                eligibilityRankingService
        );

        pmUspScheme = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP) Central Sector Scheme of Scholarship for College and University students")
                .category("Education")
                .documentsRequired(PM_USP_DOCS_RAW)
                .disabilityRequired(false)
                .casteCriteria("[]")
                .build();
    }

    private void mockWorkflow(Long workflowId, String rawNeed) {
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder()
                .id(workflowId)
                .rawNeed(rawNeed)
                .status(WorkflowStatus.SCHEME_SELECTED)
                .build();
        when(beneficiaryWorkflowRepository.findById(workflowId)).thenReturn(Optional.of(workflow));
    }

    @Test
    @DisplayName("Scenario 1: Fresh applicant without disability (Category undeclared)")
    void testFreshApplicantWithoutDisability() {
        mockWorkflow(1L, "I am a fresh applicant college student from a low-income family looking for scholarship support");

        List<DocumentRequirement> reqs = controller.resolveDocumentRequirements(1L, pmUspScheme);
        assertNotNull(reqs);

        Map<String, DocumentRequirement> reqMap = reqs.stream()
                .collect(java.util.stream.Collectors.toMap(DocumentRequirement::documentType, r -> r));

        // 1. Class 12 Marksheet must be MANDATORY
        assertTrue(reqMap.containsKey("MARKSHEET_12TH"), "Must contain Class 12 Marksheet");
        assertTrue(reqMap.get("MARKSHEET_12TH").mandatory(), "Class 12 Marksheet must be mandatory");
        assertEquals("MANDATORY", reqMap.get("MARKSHEET_12TH").requirementType());

        // 2. Income Certificate must be MANDATORY
        assertTrue(reqMap.containsKey("INCOME_CERTIFICATE"), "Must contain Income Certificate");
        assertTrue(reqMap.get("INCOME_CERTIFICATE").mandatory(), "Income certificate must be mandatory");
        assertEquals("MANDATORY", reqMap.get("INCOME_CERTIFICATE").requirementType());

        // 3. Disability Certificate must be CONDITIONAL (mandatory = false)
        assertTrue(reqMap.containsKey("DISABILITY_CERTIFICATE"), "Must contain Disability Certificate");
        assertFalse(reqMap.get("DISABILITY_CERTIFICATE").mandatory(), "Disability certificate must NOT be mandatory");
        assertEquals("CONDITIONAL", reqMap.get("DISABILITY_CERTIFICATE").requirementType());
        assertTrue(reqMap.get("DISABILITY_CERTIFICATE").conditionDescription().contains("If applicable"));

        // 4. Category Certificate must be CONDITIONAL (since undeclared)
        assertTrue(reqMap.containsKey("CASTE_CERTIFICATE"), "Must contain Category Certificate");
        assertFalse(reqMap.get("CASTE_CERTIFICATE").mandatory(), "Category certificate must NOT be mandatory");
        assertEquals("CONDITIONAL", reqMap.get("CASTE_CERTIFICATE").requirementType());

        // 5. Previous Year Marksheet must NOT be present for fresh applicants
        assertFalse(reqMap.containsKey("PREVIOUS_YEAR_MARKSHEET"), "Previous Year Marksheet must NOT appear for fresh applicants");
    }

    @Test
    @DisplayName("Scenario 2: Fresh applicant with declared qualifying disability")
    void testFreshApplicantWithDisability() {
        mockWorkflow(2L, "I am a disabled student with 45% locomotor disability seeking college scholarship");

        List<DocumentRequirement> reqs = controller.resolveDocumentRequirements(2L, pmUspScheme);
        assertNotNull(reqs);

        Map<String, DocumentRequirement> reqMap = reqs.stream()
                .collect(java.util.stream.Collectors.toMap(DocumentRequirement::documentType, r -> r));

        // Disability Certificate must now be MANDATORY based on declared profile
        assertTrue(reqMap.containsKey("DISABILITY_CERTIFICATE"));
        assertTrue(reqMap.get("DISABILITY_CERTIFICATE").mandatory(), "Disability certificate must be mandatory when declared");
        assertEquals("MANDATORY", reqMap.get("DISABILITY_CERTIFICATE").requirementType());
        assertTrue(reqMap.get("DISABILITY_CERTIFICATE").conditionDescription().contains("Mandatory based on declared disability status"));

        // Class 12 Marksheet and Income Certificate remain MANDATORY
        assertTrue(reqMap.get("MARKSHEET_12TH").mandatory());
        assertTrue(reqMap.get("INCOME_CERTIFICATE").mandatory());

        // Previous Year Marksheet must NOT be present
        assertFalse(reqMap.containsKey("PREVIOUS_YEAR_MARKSHEET"));
    }

    @Test
    @DisplayName("Scenario 3: Applicant belonging to a reserved category (OBC)")
    void testApplicantBelongingToReservedCategory() {
        mockWorkflow(3L, "I am an OBC category student from Karnataka looking for PM-USP scholarship");

        List<DocumentRequirement> reqs = controller.resolveDocumentRequirements(3L, pmUspScheme);
        assertNotNull(reqs);

        Map<String, DocumentRequirement> reqMap = reqs.stream()
                .collect(java.util.stream.Collectors.toMap(DocumentRequirement::documentType, r -> r));

        // Category / Caste Certificate must be MANDATORY
        assertTrue(reqMap.containsKey("CASTE_CERTIFICATE"));
        assertTrue(reqMap.get("CASTE_CERTIFICATE").mandatory(), "Caste certificate must be mandatory for reserved category");
        assertEquals("MANDATORY", reqMap.get("CASTE_CERTIFICATE").requirementType());

        // Disability Certificate remains CONDITIONAL
        assertTrue(reqMap.containsKey("DISABILITY_CERTIFICATE"));
        assertFalse(reqMap.get("DISABILITY_CERTIFICATE").mandatory());
        assertEquals("CONDITIONAL", reqMap.get("DISABILITY_CERTIFICATE").requirementType());

        // Previous Year Marksheet must NOT be present
        assertFalse(reqMap.containsKey("PREVIOUS_YEAR_MARKSHEET"));
    }

    @Test
    @DisplayName("Scenario 4: Renewal applicant")
    void testRenewalApplicant() {
        mockWorkflow(4L, "I want to apply for renewal of my PM-USP scholarship in second year college");

        List<DocumentRequirement> reqs = controller.resolveDocumentRequirements(4L, pmUspScheme);
        assertNotNull(reqs);

        Map<String, DocumentRequirement> reqMap = reqs.stream()
                .collect(java.util.stream.Collectors.toMap(DocumentRequirement::documentType, r -> r));

        // 1. Previous Year Marksheet must be MANDATORY
        assertTrue(reqMap.containsKey("PREVIOUS_YEAR_MARKSHEET"), "Renewal must require Previous Year Marksheet");
        assertTrue(reqMap.get("PREVIOUS_YEAR_MARKSHEET").mandatory(), "Previous Year Marksheet must be mandatory");
        assertEquals("MANDATORY", reqMap.get("PREVIOUS_YEAR_MARKSHEET").requirementType());

        // 2. Income Certificate is MANDATORY for renewal
        assertTrue(reqMap.containsKey("INCOME_CERTIFICATE"));
        assertTrue(reqMap.get("INCOME_CERTIFICATE").mandatory());

        // 3. Class 12 Marksheet must NOT be required for renewal
        assertFalse(reqMap.containsKey("MARKSHEET_12TH"), "Class 12 Marksheet must NOT be required for renewal");

        // 4. Disability Certificate remains CONDITIONAL
        assertTrue(reqMap.containsKey("DISABILITY_CERTIFICATE"));
        assertFalse(reqMap.get("DISABILITY_CERTIFICATE").mandatory());
        assertEquals("CONDITIONAL", reqMap.get("DISABILITY_CERTIFICATE").requirementType());
    }

    @Test
    @DisplayName("Scenario 5: Applicant without reserved category (General) and without disability")
    void testGeneralApplicantWithoutDisability() {
        mockWorkflow(5L, "I am a general category student looking for PM-USP scholarship for college");

        List<DocumentRequirement> reqs = controller.resolveDocumentRequirements(5L, pmUspScheme);
        assertNotNull(reqs);

        Map<String, DocumentRequirement> reqMap = reqs.stream()
                .collect(java.util.stream.Collectors.toMap(DocumentRequirement::documentType, r -> r));

        // 1. Class 12 Marksheet must be MANDATORY
        assertTrue(reqMap.get("MARKSHEET_12TH").mandatory());

        // 2. Income Certificate must be MANDATORY
        assertTrue(reqMap.get("INCOME_CERTIFICATE").mandatory());

        // 3. Disability Certificate must be CONDITIONAL
        assertTrue(reqMap.containsKey("DISABILITY_CERTIFICATE"));
        assertFalse(reqMap.get("DISABILITY_CERTIFICATE").mandatory());
        assertEquals("CONDITIONAL", reqMap.get("DISABILITY_CERTIFICATE").requirementType());

        // 4. Caste Certificate must NOT be shown for General category per Rule 7
        assertFalse(reqMap.containsKey("CASTE_CERTIFICATE"), "Caste certificate must NOT be shown for General category applicants");

        // 5. Previous Year Marksheet must NOT be present
        assertFalse(reqMap.containsKey("PREVIOUS_YEAR_MARKSHEET"));
    }

    @Test
    @DisplayName("Backward Compatibility: DocumentRequirement 2-arg constructor & minimalRequiredDocuments")
    void testBackwardCompatibility() {
        DocumentRequirement legacyReq = new DocumentRequirement("AADHAAR", true);
        assertEquals("AADHAAR", legacyReq.documentType());
        assertTrue(legacyReq.mandatory());
        assertEquals("MANDATORY", legacyReq.requirementType());
        assertEquals("AADHAAR", legacyReq.label());

        DocumentRequirement optionalReq = new DocumentRequirement("PAN", false);
        assertEquals("PAN", optionalReq.documentType());
        assertFalse(optionalReq.mandatory());
        assertEquals("OPTIONAL", optionalReq.requirementType());

        List<String> staticParsed = BeneficiaryWorkflowController.minimalRequiredDocuments(PM_USP_DOCS_RAW);
        assertNotNull(staticParsed);
        assertTrue(staticParsed.contains("MARKSHEET_12TH"), "Must recognize 12th Mark Sheet as MARKSHEET_12TH");
        assertTrue(staticParsed.contains("INCOME_CERTIFICATE"));
        assertTrue(staticParsed.contains("CASTE_CERTIFICATE"), "Must recognize Category/ caste Certification as CASTE_CERTIFICATE");
        assertTrue(staticParsed.contains("DISABILITY_CERTIFICATE"));
        assertFalse(staticParsed.contains("STUDENT_CERTIFICATE"), "Must NOT conflate 12th Marksheet with STUDENT_CERTIFICATE");
    }

    @Test
    @DisplayName("Document Classification: Class 12 Marksheet and Previous Year Marksheet")
    void testDocumentClassificationService() {
        DocumentClassificationService classifier = new DocumentClassificationService();

        assertEquals(DocumentClassification.MARKSHEET_12TH,
                classifier.classify("CENTRAL BOARD OF SECONDARY EDUCATION\nSENIOR SCHOOL CERTIFICATE EXAMINATION 2024\nCLASS 12 MARKSHEET\nNAME: RAHUL KUMAR"));

        assertEquals(DocumentClassification.PREVIOUS_YEAR_MARKSHEET,
                classifier.classify("BANGALORE UNIVERSITY\nBACHELOR OF COMMERCE\nPREVIOUS YEAR MARK SHEET\nSEMESTER 2 MARKS: 85%"));

        assertEquals(DocumentClassification.STUDENT_CERTIFICATE,
                classifier.classify("BONAFIDE CERTIFICATE\nThis is to certify that Rahul Kumar is a bonafide student of ABC College enrolled in 2024"));

        assertEquals(DocumentClassification.DISABILITY_CERTIFICATE,
                classifier.classify("GOVERNMENT OF INDIA\nUNIQUE DISABILITY ID (UDID)\nPERSON WITH DISABILITY CERTIFICATE\nDISABILITY: 45%"));
    }
}
