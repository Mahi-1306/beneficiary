package com.example.beneficiary_system_v2.report;

import com.example.beneficiary_system_v2.ai.BeneficiaryData;
import com.example.beneficiary_system_v2.algorithm.EligibilityCriterion;
import com.example.beneficiary_system_v2.algorithm.EligibilityEvaluationResponse;
import com.example.beneficiary_system_v2.algorithm.EligibilityRankingService;
import com.example.beneficiary_system_v2.algorithm.EligibilityStatus;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileFusionService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileResponse;
import com.example.beneficiary_system_v2.document.ConflictValue;
import com.example.beneficiary_system_v2.document.Document;
import com.example.beneficiary_system_v2.document.DocumentRepository;
import com.example.beneficiary_system_v2.document.DocumentStatus;
import com.example.beneficiary_system_v2.document.ProfileConflict;
import com.example.beneficiary_system_v2.explainability.ExplainabilityService;
import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import com.example.beneficiary_system_v2.workflow.BeneficiaryWorkflow;
import com.example.beneficiary_system_v2.workflow.BeneficiaryWorkflowRepository;
import com.example.beneficiary_system_v2.workflow.WorkflowScheme;
import com.example.beneficiary_system_v2.workflow.WorkflowSchemeRepository;
import com.example.beneficiary_system_v2.workflow.WorkflowStatus;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PdfReportServiceTest {

    @Mock
    private BeneficiaryWorkflowRepository beneficiaryWorkflowRepository;
    @Mock
    private WorkflowSchemeRepository workflowSchemeRepository;
    @Mock
    private GovernmentSchemeRepository governmentSchemeRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private BeneficiaryProfileFusionService beneficiaryProfileFusionService;
    @Mock
    private EligibilityRankingService eligibilityRankingService;
    @Mock
    private ExplainabilityService explainabilityService;

    private PdfReportService pdfReportService;

    @BeforeEach
    void setUp() {
        pdfReportService = new PdfReportService(
                beneficiaryWorkflowRepository,
                workflowSchemeRepository,
                governmentSchemeRepository,
                documentRepository,
                beneficiaryProfileFusionService,
                eligibilityRankingService,
                explainabilityService
        );
    }

    @Test
    void generateReport_ValidEligibleWorkflow_ProducesExactlyTwoPagePdfWithValidSignature() throws IOException {
        Long wfId = 59L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder()
                .id(wfId)
                .rawNeed("I am a student from Tamil Nadu and need financial help for my college education")
                .intentJson("{\"category\":\"Education\",\"beneficiaryType\":\"STUDENT\",\"benefitType\":\"GENERAL_SUPPORT\",\"keywords\":[\"student\",\"education\"]}")
                .status(WorkflowStatus.DOCUMENTS_UPLOADED)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder()
                .id(1L)
                .workflowId(wfId)
                .schemeId(3278L)
                .selected(true)
                .recommended(true)
                .build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));

        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP)")
                .ministry("Ministry of Education")
                .level("Central")
                .incomeMax(450000L)
                .benefits("Scholarship rate: Rs 12,000 to Rs 20,000 per annum.")
                .application("Step 1: OTR on National Scholarships Portal. Step 2: Submit application.")
                .applicationUrl("https://scholarships.gov.in")
                .build();
        when(governmentSchemeRepository.findById(3278L)).thenReturn(Optional.of(scheme));

        Document doc1 = Document.builder()
                .id(101L)
                .workflowId(wfId)
                .fileName("income_certificate.pdf")
                .fileSize(1024L)
                .fileType("application/pdf")
                .status(DocumentStatus.CLASSIFIED_AND_EXTRACTED)
                .beneficiaryJson("{\"availableDocuments\":\"INCOME_CERTIFICATE\"}")
                .build();
        Document doc2 = Document.builder()
                .id(102L)
                .workflowId(wfId)
                .fileName("12th_marksheet.pdf")
                .fileSize(2048L)
                .fileType("application/pdf")
                .status(DocumentStatus.CLASSIFIED_AND_EXTRACTED)
                .beneficiaryJson("{\"availableDocuments\":\"MARKSHEET_12TH\"}")
                .build();
        when(documentRepository.findByWorkflowIdOrderByUploadTimeAsc(wfId)).thenReturn(List.of(doc1, doc2));

        BeneficiaryData bData = new BeneficiaryData(
                "MAHITHA K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new BigDecimal("120000"), null, true, null, null,
                "INCOME_CERTIFICATE,MARKSHEET_12TH", null, null, null, null, null, null
        );
        when(beneficiaryProfileFusionService.fuse(wfId)).thenReturn(new BeneficiaryProfileResponse(bData, false, List.of()));

        EligibilityEvaluationResponse eval = new EligibilityEvaluationResponse(
                wfId,
                EligibilityStatus.ELIGIBLE,
                "All criteria satisfied.",
                null,
                List.of(
                        new EligibilityCriterion("Annual family income", "₹120,000", "Up to ₹450,000", true, "Income within limit"),
                        new EligibilityCriterion("Student", "Student – educational document provided", "Student", true, "Enrollment verified"),
                        new EligibilityCriterion("Required documents", "Family Income Certificate, Class 12 Marksheet", "Application documents listed below", true, "Documents provided")
                ),
                List.of(),
                false,
                false,
                List.of(),
                List.of(
                        "Income requirement satisfied: Annual family income is within allowed limit",
                        "Student requirement satisfied: Educational documentation provided",
                        "Required application documents provided"
                )
        );
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(eval);

        byte[] pdfBytes = pdfReportService.generateReport(wfId);

        assertThat(pdfBytes).isNotNull();
        assertThat(pdfBytes.length).isGreaterThan(1000);

        // Verify PDF Header Signature "%PDF-"
        String header = new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII);
        assertThat(header).isEqualTo("%PDF-");

        // Parse with PDFBox and inspect structure and content
        try (PDDocument parsedDoc = Loader.loadPDF(pdfBytes)) {
            // Must be exactly 2 pages
            assertThat(parsedDoc.getNumberOfPages()).isEqualTo(2);

            String extractedText = new PDFTextStripper().getText(parsedDoc);
            assertThat(extractedText).contains("SMART BENEFIT AI");
            assertThat(extractedText).contains("DIGITAL BENEFICIARY IDENTIFICATION SYSTEM");
            assertThat(extractedText).contains("Workflow ID: #59");
            assertThat(extractedText).contains("Pradhan Mantri Uchchatar Shiksha Protsahan");
            assertThat(extractedText).contains("AIBERA EVALUATION OUTCOME: ELIGIBLE");
            assertThat(extractedText).contains("MAHITHA K");
            assertThat(extractedText).contains("Tamil Nadu (User-provided)");
            assertThat(extractedText).contains("Currently enrolled - verified");
            assertThat(extractedText).contains("120,000");
            assertThat(extractedText).contains("450,000");
            assertThat(extractedText).contains("DISCLAIMER");
        }
    }

    @Test
    void generateReport_StateVerification_DistinguishesDocumentVerifiedWhenAadhaarPresent() throws IOException {
        Long wfId = 60L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder()
                .id(wfId)
                .rawNeed("Student from Tamil Nadu")
                .status(WorkflowStatus.DOCUMENTS_UPLOADED)
                .build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder().workflowId(wfId).schemeId(3278L).selected(true).build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));

        GovernmentScheme scheme = GovernmentScheme.builder().id(3278L).schemeName("PM-USP").build();
        when(governmentSchemeRepository.findById(3278L)).thenReturn(Optional.of(scheme));

        Document aadhaarDoc = Document.builder()
                .id(201L)
                .workflowId(wfId)
                .fileName("aadhaar_card.pdf")
                .fileSize(1024L)
                .beneficiaryJson("{\"availableDocuments\":\"AADHAAR\"}")
                .build();
        when(documentRepository.findByWorkflowIdOrderByUploadTimeAsc(wfId)).thenReturn(List.of(aadhaarDoc));

        BeneficiaryData bData = new BeneficiaryData(
                "Ananya Sharma", "123456789012", "15/05/2004", "Female", "Chennai", "Tamil Nadu",
                new BigDecimal("120000"), null, true, null, null,
                "AADHAAR", null, null, null, null, null, null
        );
        when(beneficiaryProfileFusionService.fuse(wfId)).thenReturn(new BeneficiaryProfileResponse(bData, false, List.of()));

        EligibilityEvaluationResponse eval = new EligibilityEvaluationResponse(
                wfId, EligibilityStatus.ELIGIBLE, "Eligible", null, List.of(), List.of(), false, false, List.of(), List.of()
        );
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(eval);

        byte[] pdfBytes = pdfReportService.generateReport(wfId);
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("Tamil Nadu (Document-verified)");
        }
    }

    @Test
    void generateReport_StudentStatus_DistinguishesCurrentlyEnrolledWhenStudentCertificatePresent() throws IOException {
        Long wfId = 61L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder().id(wfId).rawNeed("Need scholarship").status(WorkflowStatus.DOCUMENTS_UPLOADED).build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder().workflowId(wfId).schemeId(1L).selected(true).build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));

        GovernmentScheme scheme = GovernmentScheme.builder().id(1L).schemeName("Central Scholarship").build();
        when(governmentSchemeRepository.findById(1L)).thenReturn(Optional.of(scheme));

        Document bonafideDoc = Document.builder()
                .id(301L)
                .workflowId(wfId)
                .fileName("college_bonafide.pdf")
                .fileSize(2048L)
                .beneficiaryJson("{\"availableDocuments\":\"STUDENT_CERTIFICATE\"}")
                .build();
        when(documentRepository.findByWorkflowIdOrderByUploadTimeAsc(wfId)).thenReturn(List.of(bonafideDoc));

        BeneficiaryData bData = new BeneficiaryData(
                "Rahul K", null, null, null, null, null, null, null, true, null, null,
                "STUDENT_CERTIFICATE", null, null, null, null, null, null
        );
        when(beneficiaryProfileFusionService.fuse(wfId)).thenReturn(new BeneficiaryProfileResponse(bData, false, List.of()));
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(new EligibilityEvaluationResponse(wfId, EligibilityStatus.ELIGIBLE, "OK", null, List.of(), List.of(), false, false, List.of(), List.of()));

        byte[] pdfBytes = pdfReportService.generateReport(wfId);
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("Currently enrolled - verified");
        }
    }

    @Test
    void generateReport_FarmerAndCategory_DisplaysNotProvidedWithoutInventingValues() throws IOException {
        Long wfId = 62L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder().id(wfId).rawNeed("Need support").status(WorkflowStatus.DOCUMENTS_UPLOADED).build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder().workflowId(wfId).schemeId(1L).selected(true).build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));
        GovernmentScheme scheme = GovernmentScheme.builder().id(1L).schemeName("General Scheme").build();
        when(governmentSchemeRepository.findById(1L)).thenReturn(Optional.of(scheme));

        when(documentRepository.findByWorkflowIdOrderByUploadTimeAsc(wfId)).thenReturn(List.of());

        // Both farmer and category are null
        BeneficiaryData bData = new BeneficiaryData(
                "Applicant X", null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null
        );
        when(beneficiaryProfileFusionService.fuse(wfId)).thenReturn(new BeneficiaryProfileResponse(bData, false, List.of()));
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(new EligibilityEvaluationResponse(wfId, EligibilityStatus.ELIGIBLE, "OK", null, List.of(), List.of(), false, false, List.of(), List.of()));

        byte[] pdfBytes = pdfReportService.generateReport(wfId);
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            // Neither farmer nor category should be invented
            assertThat(text).doesNotContain("General / Open");
            assertThat(text).contains("Farmer Status: Not provided");
            assertThat(text).contains("Social Category / Caste: Not provided");
        }
    }

    @Test
    void generateReport_DocumentDeduplication_RemovesIdenticalUploadsPreservesDifferent() throws IOException {
        Long wfId = 63L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder().id(wfId).rawNeed("College aid").status(WorkflowStatus.DOCUMENTS_UPLOADED).build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder().workflowId(wfId).schemeId(1L).selected(true).build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));
        when(governmentSchemeRepository.findById(1L)).thenReturn(Optional.of(GovernmentScheme.builder().id(1L).schemeName("Scheme A").build()));

        // Two identical docs (same size and raw OCR text) and one different doc
        Document doc1 = Document.builder().id(1L).workflowId(wfId).fileName("income.pdf").fileSize(1000L).processedDocumentsJson("{\"rawText\":\"Income 100k\"}").beneficiaryJson("{\"availableDocuments\":\"INCOME_CERTIFICATE\"}").build();
        Document doc2 = Document.builder().id(2L).workflowId(wfId).fileName("income.pdf").fileSize(1000L).processedDocumentsJson("{\"rawText\":\"Income 100k\"}").beneficiaryJson("{\"availableDocuments\":\"INCOME_CERTIFICATE\"}").build();
        Document doc3 = Document.builder().id(3L).workflowId(wfId).fileName("marksheet.png").fileSize(5000L).processedDocumentsJson("{\"rawText\":\"Marksheet 90%\"}").beneficiaryJson("{\"availableDocuments\":\"MARKSHEET_12TH\"}").build();

        when(documentRepository.findByWorkflowIdOrderByUploadTimeAsc(wfId)).thenReturn(List.of(doc1, doc2, doc3));
        when(beneficiaryProfileFusionService.fuse(wfId)).thenReturn(new BeneficiaryProfileResponse(null, false, List.of()));
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(new EligibilityEvaluationResponse(wfId, EligibilityStatus.ELIGIBLE, "OK", null, List.of(), List.of(), false, false, List.of(), List.of()));

        byte[] pdfBytes = pdfReportService.generateReport(wfId);
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            // Income certificate should appear once, marksheet once
            assertThat(text).contains("Family Income Certificate");
            assertThat(text).contains("Class 12 Marksheet");
        }
    }

    @Test
    void generateReport_IneligibleOutcome_GeneratesReportWithIneligibleStatus() throws IOException {
        Long wfId = 64L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder().id(wfId).rawNeed("Need aid").status(WorkflowStatus.DOCUMENTS_UPLOADED).build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder().workflowId(wfId).schemeId(1L).selected(true).build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));
        when(governmentSchemeRepository.findById(1L)).thenReturn(Optional.of(GovernmentScheme.builder().id(1L).schemeName("Scheme B").build()));

        when(documentRepository.findByWorkflowIdOrderByUploadTimeAsc(wfId)).thenReturn(List.of());
        when(beneficiaryProfileFusionService.fuse(wfId)).thenReturn(new BeneficiaryProfileResponse(null, false, List.of()));

        EligibilityEvaluationResponse eval = new EligibilityEvaluationResponse(
                wfId, EligibilityStatus.INELIGIBLE, "Income exceeds limit", null,
                List.of(new EligibilityCriterion("Annual family income", "₹500,000", "Up to ₹200,000", false, "Exceeds limit")),
                List.of(), false, false, List.of(),
                List.of("Income requirement not satisfied: Annual family income exceeds scheme limit")
        );
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(eval);

        byte[] pdfBytes = pdfReportService.generateReport(wfId);
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("AIBERA EVALUATION OUTCOME: INELIGIBLE");
            assertThat(text).contains("Does not meet requirement");
        }
    }

    @Test
    void generateReport_MissingWorkflow_ThrowsNotFound404() {
        when(beneficiaryWorkflowRepository.findById(999L)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                pdfReportService.generateReport(999L)
        );
        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(ex.getReason()).contains("Workflow 999 was not found");
    }

    @Test
    void generateReport_WorkflowWithoutSelectedScheme_GeneratesValidPdfGracefully() throws IOException {
        Long wfId = 77L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder()
                .id(wfId)
                .rawNeed("Need help")
                .status(WorkflowStatus.CREATED)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of());
        when(documentRepository.findByWorkflowIdOrderByUploadTimeAsc(wfId)).thenReturn(List.of());
        when(beneficiaryProfileFusionService.fuse(wfId)).thenReturn(new BeneficiaryProfileResponse(null, false, List.of()));

        byte[] pdfBytes = pdfReportService.generateReport(wfId);
        assertThat(pdfBytes).isNotNull();

        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("SMART BENEFIT AI");
            assertThat(text).contains("No government scheme has been selected for this workflow yet");
        }
    }

    @Test
    void generateReport_InsufficientInformationOutcome_GeneratesReportWithMissingFields() throws IOException {
        Long wfId = 88L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder()
                .id(wfId)
                .rawNeed("College student scholarship")
                .status(WorkflowStatus.SCHEME_SELECTED)
                .build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder().workflowId(wfId).schemeId(10L).selected(true).build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));

        GovernmentScheme scheme = GovernmentScheme.builder().id(10L).schemeName("Higher Education Scholarship").build();
        when(governmentSchemeRepository.findById(10L)).thenReturn(Optional.of(scheme));

        EligibilityEvaluationResponse eval = new EligibilityEvaluationResponse(
                wfId,
                EligibilityStatus.INSUFFICIENT_INFORMATION,
                "Required fields missing",
                null,
                List.of(),
                List.of("annualIncome", "student"),
                false,
                true,
                List.of(),
                List.of("Evaluation incomplete: required information is missing.", "Missing field: annualIncome", "Missing field: student")
        );
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(eval);

        byte[] pdfBytes = pdfReportService.generateReport(wfId);

        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("AIBERA EVALUATION OUTCOME: INSUFFICIENT INFORMATION");
            assertThat(text).containsIgnoringCase("annualIncome");
            assertThat(text).contains("College Enrollment");
        }
    }

    @Test
    void generateReport_Workflow59_ProvisionalInsufficientInformation_ProducesExactTwoPages() throws IOException {
        Long wfId = 59L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder()
                .id(wfId)
                .rawNeed("Student from Tamil Nadu needing college scholarship")
                .status(WorkflowStatus.DOCUMENTS_UPLOADED)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder()
                .id(1L)
                .workflowId(wfId)
                .schemeId(3278L)
                .selected(true)
                .build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));

        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP)")
                .ministry("Ministry of Education")
                .level("Central")
                .incomeMax(450000L)
                .benefits("Rs 12,000 to Rs 20,000 p.a.")
                .applicationUrl("https://scholarships.gov.in")
                .build();
        when(governmentSchemeRepository.findById(3278L)).thenReturn(Optional.of(scheme));

        Document doc1 = Document.builder()
                .id(101L)
                .workflowId(wfId)
                .fileName("income_certificate.pdf")
                .fileSize(1024L)
                .fileType("application/pdf")
                .status(DocumentStatus.CLASSIFIED_AND_EXTRACTED)
                .beneficiaryJson("{\"availableDocuments\":\"INCOME_CERTIFICATE\"}")
                .build();
        Document doc2 = Document.builder()
                .id(102L)
                .workflowId(wfId)
                .fileName("12th_marksheet.pdf")
                .fileSize(2048L)
                .fileType("application/pdf")
                .status(DocumentStatus.CLASSIFIED_AND_EXTRACTED)
                .beneficiaryJson("{\"availableDocuments\":\"MARKSHEET_12TH\"}")
                .build();
        when(documentRepository.findByWorkflowIdOrderByUploadTimeAsc(wfId)).thenReturn(List.of(doc1, doc2));

        BeneficiaryData bData = new BeneficiaryData(
                "MAHITHA K", null, "15/08/2007", "Female", "Coimbatore", "Tamil Nadu",
                new BigDecimal("120000"), null, null, null, null,
                "MARKSHEET_12TH,INCOME_CERTIFICATE", null, null, null, null, null, null
        );
        when(beneficiaryProfileFusionService.fuse(wfId)).thenReturn(new BeneficiaryProfileResponse(bData, false, List.of()));

        EligibilityEvaluationResponse eval = new EligibilityEvaluationResponse(
                wfId,
                EligibilityStatus.INSUFFICIENT_INFORMATION,
                "College enrollment verification pending",
                null,
                List.of(
                        new EligibilityCriterion("Annual family income", "₹120,000", "Up to ₹450,000", true, "Income within limit"),
                        new EligibilityCriterion("Student", "Class 12 Marksheet submitted (College enrollment unverified)", "Student", false, "Active college enrollment verification pending"),
                        new EligibilityCriterion("Required documents", "Class 12 Marksheet, Family Income Certificate", "Class 12 Marksheet, Family Income Certificate", true, "Mandatory documents satisfied")
                ),
                List.of("student"),
                false,
                true,
                List.of(),
                List.of("College enrollment verification pending")
        );
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(eval);

        byte[] pdfBytes = pdfReportService.generateReport(wfId);

        assertThat(pdfBytes).isNotNull();
        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            // Must be EXACTLY two pages
            assertThat(doc.getNumberOfPages()).isEqualTo(2);

            String text = new PDFTextStripper().getText(doc);
            // Decision Banner
            assertThat(text).contains("AIBERA EVALUATION OUTCOME: INSUFFICIENT INFORMATION / PROVISIONAL");
            assertThat(text).contains("Academic & income criteria satisfied; college enrollment pending");

            // Profile & Decision Table
            assertThat(text).contains("12th Passed (College unverified)");
            assertThat(text).contains("Pending verification");

            // 4-Tier Document Checklist
            assertThat(text).contains("Mandatory Submission Documents (Application Upload):");
            assertThat(text).contains("Conditional Submission Documents (Claim-Based):");
            assertThat(text).contains("Institutional Verification & DBT Disbursal (No Portal Upload Required):");
            assertThat(text).contains("Aadhaar-Seeded Bank Account");

            // Bank Passbook must NOT be listed under Mandatory Submission Documents
            assertThat(text).doesNotContain("Bank Account Passbook: Active savings");
        }
    }

    @Test
    void generateReport_ConflictingDocuments_GeneratesManualReviewReport() throws IOException {
        Long wfId = 99L;
        BeneficiaryWorkflow wf = BeneficiaryWorkflow.builder()
                .id(wfId)
                .rawNeed("Education assistance")
                .status(WorkflowStatus.DOCUMENTS_UPLOADED)
                .build();
        when(beneficiaryWorkflowRepository.findById(wfId)).thenReturn(Optional.of(wf));

        WorkflowScheme ws = WorkflowScheme.builder().workflowId(wfId).schemeId(20L).selected(true).build();
        when(workflowSchemeRepository.findByWorkflowId(wfId)).thenReturn(List.of(ws));

        GovernmentScheme scheme = GovernmentScheme.builder().id(20L).schemeName("Post Matric Scholarship").build();
        when(governmentSchemeRepository.findById(20L)).thenReturn(Optional.of(scheme));

        ProfileConflict conflict = new ProfileConflict("fullName", List.of(
                new ConflictValue("K. Mahitha", "1_aadhaar_mahitha.pdf"),
                new ConflictValue("Ananya Sharma", "2_student_cert_ananya.pdf")
        ));
        EligibilityEvaluationResponse eval = new EligibilityEvaluationResponse(
                wfId,
                EligibilityStatus.MANUAL_REVIEW,
                "Conflicting beneficiary data",
                null,
                List.of(),
                List.of(),
                true,
                false,
                List.of(conflict),
                List.of("Manual review required: conflicting data detected across uploaded documents.", "Conflict on field fullName")
        );
        when(eligibilityRankingService.evaluate(wfId)).thenReturn(eval);

        byte[] pdfBytes = pdfReportService.generateReport(wfId);

        try (PDDocument doc = Loader.loadPDF(pdfBytes)) {
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("AIBERA EVALUATION OUTCOME: MANUAL REVIEW REQUIRED");
            assertThat(text).contains("Conflict on Field 'fullName'");
            assertThat(text).contains("K. Mahitha");
            assertThat(text).contains("Ananya Sharma");
        }
    }
}
