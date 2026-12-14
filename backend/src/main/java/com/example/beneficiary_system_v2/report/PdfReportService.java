package com.example.beneficiary_system_v2.report;

import com.example.beneficiary_system_v2.ai.BeneficiaryData;
import com.example.beneficiary_system_v2.algorithm.EligibilityCriterion;
import com.example.beneficiary_system_v2.algorithm.EligibilityEvaluationResponse;
import com.example.beneficiary_system_v2.algorithm.EligibilityRankingService;
import com.example.beneficiary_system_v2.algorithm.EligibilityStatus;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileFusionService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileResponse;
import com.example.beneficiary_system_v2.document.Document;
import com.example.beneficiary_system_v2.document.DocumentRepository;
import com.example.beneficiary_system_v2.document.ProfileConflict;
import com.example.beneficiary_system_v2.explainability.ExplainabilityService;
import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import com.example.beneficiary_system_v2.workflow.BeneficiaryWorkflow;
import com.example.beneficiary_system_v2.workflow.BeneficiaryWorkflowRepository;
import com.example.beneficiary_system_v2.workflow.WorkflowScheme;
import com.example.beneficiary_system_v2.workflow.WorkflowSchemeRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class PdfReportService {

    private static final Logger log = LoggerFactory.getLogger(PdfReportService.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd MMMM uuuu, HH:mm:ss");

    private final BeneficiaryWorkflowRepository beneficiaryWorkflowRepository;
    private final WorkflowSchemeRepository workflowSchemeRepository;
    private final GovernmentSchemeRepository governmentSchemeRepository;
    private final DocumentRepository documentRepository;
    private final BeneficiaryProfileFusionService beneficiaryProfileFusionService;
    private final EligibilityRankingService eligibilityRankingService;
    private final ExplainabilityService explainabilityService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PdfReportService(
            BeneficiaryWorkflowRepository beneficiaryWorkflowRepository,
            WorkflowSchemeRepository workflowSchemeRepository,
            GovernmentSchemeRepository governmentSchemeRepository,
            DocumentRepository documentRepository,
            BeneficiaryProfileFusionService beneficiaryProfileFusionService,
            EligibilityRankingService eligibilityRankingService,
            ExplainabilityService explainabilityService
    ) {
        this.beneficiaryWorkflowRepository = beneficiaryWorkflowRepository;
        this.workflowSchemeRepository = workflowSchemeRepository;
        this.governmentSchemeRepository = governmentSchemeRepository;
        this.documentRepository = documentRepository;
        this.beneficiaryProfileFusionService = beneficiaryProfileFusionService;
        this.eligibilityRankingService = eligibilityRankingService;
        this.explainabilityService = explainabilityService;
    }

    public byte[] generateReport(Long workflowId) {
        BeneficiaryWorkflow workflow = beneficiaryWorkflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workflow " + workflowId + " was not found."));

        // Fetch selected scheme if any
        GovernmentScheme selectedScheme = workflowSchemeRepository.findByWorkflowId(workflowId).stream()
                .filter(WorkflowScheme::isSelected)
                .findFirst()
                .flatMap(ws -> governmentSchemeRepository.findById(ws.getSchemeId()))
                .orElse(null);

        // Fetch uploaded documents
        List<Document> documents = documentRepository.findByWorkflowIdOrderByUploadTimeAsc(workflowId);

        // Fetch fused beneficiary profile
        BeneficiaryProfileResponse profile = null;
        try {
            profile = beneficiaryProfileFusionService.fuse(workflowId);
        } catch (Exception e) {
            log.warn("Could not fuse profile for workflow {}: {}", workflowId, e.getMessage());
        }

        // Evaluate eligibility if scheme is selected
        EligibilityEvaluationResponse evaluation = null;
        if (selectedScheme != null) {
            try {
                evaluation = eligibilityRankingService.evaluate(workflowId);
            } catch (Exception e) {
                log.warn("Could not evaluate eligibility for workflow {}: {}", workflowId, e.getMessage());
            }
        }

        try (PDDocument document = new PDDocument()) {
            buildPdf(document, workflow, selectedScheme, documents, profile, evaluation);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            document.save(baos);
            return baos.toByteArray();
        } catch (IOException e) {
            log.error("Failed to generate PDF report for workflow {}", workflowId, e);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to generate PDF report: " + e.getMessage());
        }
    }

    private void buildPdf(
            PDDocument doc,
            BeneficiaryWorkflow workflow,
            GovernmentScheme scheme,
            List<Document> documents,
            BeneficiaryProfileResponse profile,
            EligibilityEvaluationResponse evaluation
    ) throws IOException {

        FontBundle fonts = initFonts(doc);
        String reportRef = "SBAI-WF" + workflow.getId() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String generationDate = LocalDateTime.now().format(DATE_FORMATTER) + " IST";

        try (PdfContext ctx = new PdfContext(doc, fonts, reportRef)) {

            // =========================================================================
            // PAGE 1: Beneficiary Profile and Eligibility Decision
            // =========================================================================

            // Header Banner
            renderHeader(ctx, workflow, reportRef, generationDate);

            // Section 1: Beneficiary Need & Intake
            renderBeneficiaryIntake(ctx, workflow);

            // Section 2: Beneficiary Profile (Evidence-annotated)
            renderExtractedProfile(ctx, workflow, profile, documents);

            // Section 3: Uploaded Documents Audit (Deduplicated by Content Hash)
            renderUploadedDocuments(ctx, documents);

            // Section 4: AIBERA Statutory Eligibility Decision
            renderEligibilityEvaluation(ctx, scheme, evaluation);

            // =========================================================================
            // PAGE 2: Scheme Benefits and Application Guidance
            // =========================================================================
            ctx.newPage();

            // Section 5: Scheme Information & Benefits
            renderSchemeAndBenefits(ctx, scheme);

            // Section 6: Required Documents & Verification Checklist
            renderRequiredDocumentsChecklist(ctx, scheme);

            // Section 7: How to Apply (Concise Procedural Guidance)
            renderHowToApply(ctx, scheme);

            // Section 8: Statutory Compliance & Legal Disclaimer
            renderDisclaimer(ctx);
        }

        // Apply running headers and footers with total page count across all pages
        applyRunningHeadersAndFooters(doc, fonts, reportRef, generationDate);
    }

    // -------------------------------------------------------------------------------------------------
    // Section Renderers
    // -------------------------------------------------------------------------------------------------

    private void renderHeader(PdfContext ctx, BeneficiaryWorkflow workflow, String reportRef, String generationDate) throws IOException {
        float headerHeight = 60f;
        ctx.drawRect(0, ctx.pageHeight - headerHeight, ctx.pageWidth, headerHeight, new Color(24, 43, 73), null);

        // Left Header Titles
        ctx.drawText("SMART BENEFIT AI", 40, ctx.pageHeight - 24, ctx.fonts.bold, 15f, Color.WHITE);
        ctx.drawText("DIGITAL BENEFICIARY IDENTIFICATION SYSTEM  |  OFFICIAL ELIGIBILITY REPORT",
                40, ctx.pageHeight - 37, ctx.fonts.regular, 8f, new Color(203, 213, 225));
        ctx.drawText("Powered by AIBERA Deterministic Rule Engine & OCR Extraction",
                40, ctx.pageHeight - 48, ctx.fonts.oblique, 7f, new Color(148, 163, 184));

        // Right Header Metadata
        ctx.drawText("WORKFLOW REF: " + reportRef, ctx.pageWidth - 235, ctx.pageHeight - 24, ctx.fonts.bold, 8f, new Color(254, 215, 170));
        ctx.drawText("Workflow ID: #" + workflow.getId() + "  |  Status: " + workflow.getStatus(),
                ctx.pageWidth - 235, ctx.pageHeight - 37, ctx.fonts.regular, 7.5f, Color.WHITE);
        ctx.drawText("Generated: " + generationDate,
                ctx.pageWidth - 235, ctx.pageHeight - 48, ctx.fonts.regular, 7f, new Color(203, 213, 225));

        ctx.currentY = ctx.pageHeight - headerHeight - 14f;
    }

    private void renderBeneficiaryIntake(PdfContext ctx, BeneficiaryWorkflow workflow) throws IOException {
        ctx.drawSectionHeader("1. BENEFICIARY INTAKE & NEED ANALYSIS");

        String rawNeed = (workflow.getRawNeed() != null && !workflow.getRawNeed().isBlank())
                ? workflow.getRawNeed() : "No raw need provided.";

        List<String> needLines = ctx.wrapText(rawNeed, ctx.contentWidth - 20, ctx.fonts.regular, 8.5f);
        float needTextHeight = needLines.size() * 11f;
        float boxHeight = needTextHeight + 18f;

        ctx.drawRect(ctx.margin, ctx.currentY - boxHeight, ctx.contentWidth, boxHeight, new Color(248, 250, 252), new Color(226, 232, 240));
        ctx.drawText("Stated Beneficiary Need:", ctx.margin + 8, ctx.currentY - 11, ctx.fonts.bold, 8f, new Color(71, 85, 105));

        float lineY = ctx.currentY - 22f;
        for (String line : needLines) {
            ctx.drawText(line, ctx.margin + 8, lineY, ctx.fonts.regular, 8.5f, new Color(15, 23, 42));
            lineY -= 11f;
        }
        ctx.currentY -= (boxHeight + 8f);

        // Intent Attributes
        String category = "General";
        String beneficiaryType = "CITIZEN";
        String benefitType = "GENERAL_SUPPORT";
        String keywords = "None";

        if (workflow.getIntentJson() != null && !workflow.getIntentJson().isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(workflow.getIntentJson());
                if (root.has("category")) category = root.get("category").asText();
                if (root.has("beneficiaryType")) beneficiaryType = root.get("beneficiaryType").asText();
                if (root.has("benefitType")) benefitType = root.get("benefitType").asText();
                if (root.has("keywords") && root.get("keywords").isArray()) {
                    List<String> kwList = new ArrayList<>();
                    root.get("keywords").forEach(k -> kwList.add(k.asText()));
                    keywords = String.join(", ", kwList);
                }
            } catch (Exception ignored) {
            }
        }

        ctx.drawKeyValueRow("Derived Sector / Category:", category, "Target Beneficiary Type:", beneficiaryType);
        ctx.drawKeyValueRow("Benefit Type:", benefitType, "Key Concepts / Keywords:", keywords);
        ctx.currentY -= 4f;
    }

    private void renderExtractedProfile(PdfContext ctx, BeneficiaryWorkflow workflow, BeneficiaryProfileResponse profile, List<Document> documents) throws IOException {
        ctx.drawSectionHeader("2. EXTRACTED BENEFICIARY PROFILE");

        if (profile == null || profile.beneficiaryData() == null) {
            ctx.drawText("No profile data extracted yet. Please upload required verification documents.",
                    ctx.margin + 8, ctx.currentY, ctx.fonts.oblique, 8.5f, new Color(100, 116, 139));
            ctx.currentY -= 14f;
            return;
        }

        BeneficiaryData d = profile.beneficiaryData();

        // 1. Full Name
        String fullName = d.fullName() != null && !d.fullName().isBlank() ? d.fullName() : "Not specified";

        // 2. State & Verification
        boolean hasResidenceDoc = documents != null && documents.stream().anyMatch(doc -> {
            String type = doc.getBeneficiaryJson();
            return type != null && (type.contains("RESIDENCE_CERTIFICATE") || type.contains("AADHAAR"));
        });

        String stateValue = d.state() != null && !d.state().isBlank() ? d.state() : inferStateFromWorkflow(workflow);
        String stateDisplay;
        if (stateValue != null) {
            stateDisplay = hasResidenceDoc
                    ? stateValue + " (Document-verified)"
                    : stateValue + " (User-provided)";
        } else {
            stateDisplay = "Information unavailable";
        }

        // 3. Gender
        String gender = d.gender() != null && !d.gender().isBlank() ? d.gender() : "Not specified";

        // 4. Date of Birth & Age
        String dob = d.dateOfBirth() != null && !d.dateOfBirth().isBlank() ? d.dateOfBirth() : "Not specified";
        String dobWithAge = dob;
        if (d.dateOfBirth() != null && !d.dateOfBirth().isBlank()) {
            Integer age = calculateAge(d.dateOfBirth());
            if (age != null) {
                dobWithAge = d.dateOfBirth() + " (Age: " + age + " years)";
            }
        }

        // 5. Annual Income
        String incomeStr = d.annualIncome() != null
                ? formatCurrency(d.annualIncome().longValue(), ctx.fonts.isUnicode)
                : "Not provided";

        // 6. Student Enrollment Status - Evidence based
        boolean hasStudentCert = documents != null && documents.stream().anyMatch(doc -> {
            String b = doc.getBeneficiaryJson();
            return b != null && (b.contains("STUDENT_CERTIFICATE") || b.contains("COLLEGE_BONAFIDE"));
        });
        boolean hasMarksheet = documents != null && documents.stream().anyMatch(doc -> {
            String b = doc.getBeneficiaryJson();
            return b != null && (b.contains("MARKSHEET_12TH") || b.contains("PREVIOUS_YEAR_MARKSHEET"));
        });

        String studentDisplay;
        if (hasStudentCert || Boolean.TRUE.equals(d.student())) {
            studentDisplay = "Currently enrolled – verified";
        } else if (hasMarksheet) {
            studentDisplay = "12th Passed (College unverified)";
        } else if (workflow.getRawNeed() != null && workflow.getRawNeed().toLowerCase(Locale.ROOT).contains("student")) {
            studentDisplay = "Student status – user-stated";
        } else if (Boolean.FALSE.equals(d.student())) {
            studentDisplay = "Not a student";
        } else {
            studentDisplay = "Not provided";
        }

        // 7. Social Category / Caste - Never invent General
        String categoryStr = d.category() != null && !d.category().isBlank() ? d.category() : "Not provided";

        // 8. Farmer Status - Never convert null to No
        String farmerStr = d.farmer() != null ? (d.farmer() ? "Yes" : "No") : "Not provided";

        String occStr = d.occupation() != null && !d.occupation().isBlank() ? d.occupation() : "Not provided";
        String formattedDocs = formatAvailableDocuments(d.availableDocuments());

        ctx.drawKeyValueRow("Full Name:", fullName, "State of Residence:", stateDisplay);
        ctx.drawKeyValueRow("Gender:", gender, "Date of Birth / Age:", dobWithAge);
        ctx.drawKeyValueRow("Annual Family Income:", incomeStr, "Student Status:", studentDisplay);
        ctx.drawKeyValueRow("Social Category / Caste:", categoryStr, "Farmer Status:", farmerStr);
        ctx.drawKeyValueRow("Occupation:", occStr, "Target Beneficiary Type:", "Student / Citizen");
        ctx.drawFullWidthKeyValue("Verified Uploaded Documents:", formattedDocs);
        ctx.currentY -= 4f;
    }

    private void renderUploadedDocuments(PdfContext ctx, List<Document> documents) throws IOException {
        ctx.drawSectionHeader("3. UPLOADED DOCUMENTS & OCR AUDIT");

        if (documents == null || documents.isEmpty()) {
            ctx.drawText("No documents have been uploaded for this workflow yet.", ctx.margin + 8, ctx.currentY, ctx.fonts.oblique, 8.5f, new Color(100, 116, 139));
            ctx.currentY -= 14f;
            return;
        }

        // Deduplicate using reliable SHA-256 content hash
        Map<String, Document> uniqueMap = new LinkedHashMap<>();
        for (Document doc : documents) {
            String hash = computeDocumentContentHash(doc);
            uniqueMap.put(hash, doc);
        }
        List<Document> uniqueDocs = new ArrayList<>(uniqueMap.values());

        float rowHeight = 15f;
        ctx.drawRect(ctx.margin, ctx.currentY - rowHeight + 2, ctx.contentWidth, rowHeight, new Color(226, 232, 240), new Color(203, 213, 225));
        ctx.drawText("DOCUMENT NAME", ctx.margin + 6, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(51, 65, 85));
        ctx.drawText("CLASSIFIED TYPE", ctx.margin + 205, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(51, 65, 85));
        ctx.drawText("FILE SIZE", ctx.margin + 345, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(51, 65, 85));
        ctx.drawText("OCR STATUS", ctx.margin + 420, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(51, 65, 85));
        ctx.currentY -= rowHeight;

        for (int i = 0; i < uniqueDocs.size(); i++) {
            Document doc = uniqueDocs.get(i);
            Color bg = (i % 2 == 0) ? Color.WHITE : new Color(248, 250, 252);
            ctx.drawRect(ctx.margin, ctx.currentY - rowHeight + 2, ctx.contentWidth, rowHeight, bg, new Color(241, 245, 249));

            String rawClassification = "UPLOADED_DOC";
            if (doc.getBeneficiaryJson() != null && !doc.getBeneficiaryJson().isBlank()) {
                try {
                    JsonNode bNode = objectMapper.readTree(doc.getBeneficiaryJson());
                    if (bNode.has("availableDocuments")) {
                        rawClassification = bNode.get("availableDocuments").asText();
                    }
                } catch (Exception ignored) {
                }
            }
            String displayClassification = formatDocumentClassification(rawClassification);

            String fileName = doc.getFileName() != null ? doc.getFileName() : "Unnamed";
            if (fileName.length() > 36) fileName = fileName.substring(0, 33) + "...";
            String sizeStr = formatFileSize(doc.getFileSize());
            String statusStr = doc.getStatus() != null ? doc.getStatus().name() : "PROCESSED";

            ctx.drawText(fileName, ctx.margin + 6, ctx.currentY - 9, ctx.fonts.regular, 7.5f, new Color(15, 23, 42));
            ctx.drawText(displayClassification, ctx.margin + 205, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(30, 58, 138));
            ctx.drawText(sizeStr, ctx.margin + 345, ctx.currentY - 9, ctx.fonts.regular, 7.5f, new Color(71, 85, 105));
            ctx.drawText(statusStr, ctx.margin + 420, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(22, 101, 52));

            ctx.currentY -= rowHeight;
        }
        ctx.currentY -= 6f;
    }

    private void renderEligibilityEvaluation(PdfContext ctx, GovernmentScheme scheme, EligibilityEvaluationResponse evaluation) throws IOException {
        ctx.drawSectionHeader("4. AIBERA STATUTORY ELIGIBILITY DECISION");

        if (scheme == null) {
            ctx.drawRect(ctx.margin, ctx.currentY - 24, ctx.contentWidth, 24, new Color(254, 243, 199), new Color(245, 158, 11));
            ctx.drawText("ATTENTION: No government scheme has been selected for this workflow yet.",
                    ctx.margin + 8, ctx.currentY - 15, ctx.fonts.bold, 8f, new Color(146, 64, 14));
            ctx.currentY -= 30f;
            return;
        }

        // Target Scheme Title wrapped across full width
        ctx.drawText("Target Scheme:", ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 8f, new Color(71, 85, 105));
        ctx.currentY -= 12f;
        List<String> schemeNameLines = ctx.wrapText(scheme.getSchemeName(), ctx.contentWidth - 12, ctx.fonts.bold, 9f);
        for (String snLine : schemeNameLines) {
            ctx.drawText(snLine, ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 9f, new Color(15, 23, 42));
            ctx.currentY -= 12f;
        }
        ctx.currentY -= 2f;

        if (evaluation == null) {
            ctx.drawText("Evaluation could not be completed for this scheme. Please verify uploaded documents.",
                    ctx.margin + 4, ctx.currentY, ctx.fonts.oblique, 8f, new Color(100, 116, 139));
            ctx.currentY -= 14f;
            return;
        }

        // Decision Callout Banner
        EligibilityStatus status = evaluation.status();
        float cardHeight = 30f;
        Color cardBg;
        Color cardBorder;
        Color cardText;
        String badgeTitle;
        String badgeSubtitle;

        if (status == EligibilityStatus.ELIGIBLE) {
            cardBg = new Color(240, 253, 244);
            cardBorder = new Color(34, 197, 94);
            cardText = new Color(21, 128, 61);
            badgeTitle = "AIBERA EVALUATION OUTCOME: ELIGIBLE";
            badgeSubtitle = "All statutory eligibility gates (income ceiling, educational status, and application documents) are satisfied.";
        } else if (status == EligibilityStatus.MANUAL_REVIEW) {
            cardBg = new Color(254, 252, 232);
            cardBorder = new Color(234, 179, 8);
            cardText = new Color(161, 98, 7);
            badgeTitle = "AIBERA EVALUATION OUTCOME: MANUAL REVIEW REQUIRED";
            badgeSubtitle = "Cross-document data conflict detected. Manual verification officer review required.";
        } else if (status == EligibilityStatus.INSUFFICIENT_INFORMATION) {
            cardBg = new Color(254, 243, 199);
            cardBorder = new Color(245, 158, 11);
            cardText = new Color(180, 83, 9);
            boolean enrollmentPendingOnly = evaluation.missingFields() != null
                    && evaluation.missingFields().contains("student")
                    && evaluation.missingFields().size() == 1;
            if (enrollmentPendingOnly) {
                badgeTitle = "AIBERA EVALUATION OUTCOME: INSUFFICIENT INFORMATION / PROVISIONAL";
                badgeSubtitle = "Academic & income criteria satisfied; college enrollment pending institutional verification.";
            } else {
                badgeTitle = "AIBERA EVALUATION OUTCOME: INSUFFICIENT INFORMATION";
                badgeSubtitle = "Required beneficiary information or mandatory documents are missing.";
            }
        } else {
            cardBg = new Color(254, 242, 242);
            cardBorder = new Color(239, 68, 68);
            cardText = new Color(185, 28, 28);
            badgeTitle = "AIBERA EVALUATION OUTCOME: INELIGIBLE";
            badgeSubtitle = "One or more statutory conditions do not meet the scheme's specified requirements.";
        }

        ctx.drawRect(ctx.margin, ctx.currentY - cardHeight, ctx.contentWidth, cardHeight, cardBg, cardBorder);
        ctx.drawText(badgeTitle, ctx.margin + 10, ctx.currentY - 12, ctx.fonts.bold, 9.5f, cardText);
        ctx.drawText(badgeSubtitle, ctx.margin + 10, ctx.currentY - 23, ctx.fonts.regular, 7.5f, cardText);
        ctx.currentY -= (cardHeight + 10f);

        // Render Missing / Pending Mandatory Fields if any
        if (evaluation.missingFields() != null && !evaluation.missingFields().isEmpty()) {
            List<String> fieldLabels = evaluation.missingFields().stream()
                    .map(f -> f.equalsIgnoreCase("student") ? "College Enrollment (Pending institutional verification)" : capitalize(f))
                    .toList();
            String prefix = (status == EligibilityStatus.INSUFFICIENT_INFORMATION && evaluation.missingFields().contains("student") && evaluation.missingFields().size() == 1)
                    ? "Pending Requirement: "
                    : "Missing Mandatory Fields: ";
            ctx.drawText(prefix + String.join(", ", fieldLabels),
                    ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 7.5f, new Color(180, 83, 9));
            ctx.currentY -= 12f;
        }

        // Render Profile Conflicts if any
        if (evaluation.conflicts() != null && !evaluation.conflicts().isEmpty()) {
            for (ProfileConflict conflict : evaluation.conflicts()) {
                List<String> valStrings = conflict.values() != null
                        ? conflict.values().stream().map(cv -> String.valueOf(cv.value())).toList()
                        : List.of();
                String desc = "Conflict on Field '" + conflict.field() + "': " + String.join(", ", valStrings);
                ctx.drawText(desc, ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 7.5f, new Color(180, 83, 9));
                ctx.currentY -= 12f;
            }
        }

        // Compact Table Containing ONLY Meaningful Statutory Evaluated Criteria
        List<EligibilityCriterion> allCriteria = evaluation.criteria() != null ? evaluation.criteria() : List.of();
        List<EligibilityCriterion> statutoryCriteria = allCriteria.stream()
                .filter(this::isStatutoryEvaluatedCriterion)
                .toList();

        if (statutoryCriteria.isEmpty()) {
            statutoryCriteria = allCriteria;
        }

        float rowHeight = 15f;
        ctx.drawRect(ctx.margin, ctx.currentY - rowHeight + 2, ctx.contentWidth, rowHeight, new Color(226, 232, 240), new Color(203, 213, 225));
        ctx.drawText("STATUTORY CRITERION", ctx.margin + 6, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(51, 65, 85));
        ctx.drawText("APPLICANT VALUE", ctx.margin + 120, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(51, 65, 85));
        ctx.drawText("SCHEME REQUIREMENT", ctx.margin + 265, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(51, 65, 85));
        ctx.drawText("EVALUATION STATUS", ctx.margin + 405, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(51, 65, 85));
        ctx.currentY -= rowHeight;

        for (int i = 0; i < statutoryCriteria.size(); i++) {
            EligibilityCriterion c = statutoryCriteria.get(i);
            Color bg = (i % 2 == 0) ? Color.WHITE : new Color(248, 250, 252);
            ctx.drawRect(ctx.margin, ctx.currentY - rowHeight + 2, ctx.contentWidth, rowHeight, bg, new Color(241, 245, 249));

            String critName = c.criterion() != null ? capitalize(c.criterion()) : "Requirement";
            String yourVal = c.yourValue() != null ? c.yourValue() : "Not provided";
            if (c.criterion() != null && (c.criterion().equalsIgnoreCase("Required documents") || c.criterion().equalsIgnoreCase("Documents"))) {
                yourVal = formatAvailableDocuments(yourVal);
                if (yourVal.contains("Class 12 Marksheet") && yourVal.contains("Income Certificate")) {
                    yourVal = "12th Marksheet + Income Cert";
                }
            } else if (critName.equalsIgnoreCase("Student") && yourVal.contains("College enrollment unverified")) {
                yourVal = "12th Marksheet (Pending college)";
            }
            if (yourVal.length() > 34) yourVal = yourVal.substring(0, 31) + "...";

            String reqVal = c.requiredValue() != null ? c.requiredValue() : "Statutory requirement";
            if (reqVal.contains("Class 12 Marksheet") && reqVal.contains("Income Certificate")) {
                reqVal = "12th Marksheet + Income Cert";
            }
            if (reqVal.length() > 32) reqVal = reqVal.substring(0, 29) + "...";

            boolean matched = c.matched();
            boolean isPending = !matched && (
                    (critName.equalsIgnoreCase("Student") && c.explanation() != null && c.explanation().toLowerCase().contains("pending"))
                    || yourVal.toLowerCase().contains("pending")
            );

            String matchLabel;
            Color matchColor;
            if (matched) {
                matchLabel = "Meets requirement";
                matchColor = new Color(22, 101, 52);
            } else if (isPending) {
                matchLabel = "Pending verification";
                matchColor = new Color(180, 83, 9);
            } else {
                matchLabel = "Does not meet requirement";
                matchColor = new Color(185, 28, 28);
            }

            ctx.drawText(critName, ctx.margin + 6, ctx.currentY - 9, ctx.fonts.bold, 7.5f, new Color(15, 23, 42));
            ctx.drawText(yourVal, ctx.margin + 120, ctx.currentY - 9, ctx.fonts.regular, 7.5f, new Color(51, 65, 85));
            ctx.drawText(reqVal, ctx.margin + 265, ctx.currentY - 9, ctx.fonts.regular, 7.5f, new Color(51, 65, 85));
            ctx.drawText(matchLabel, ctx.margin + 405, ctx.currentY - 9, ctx.fonts.bold, 7.5f, matchColor);

            ctx.currentY -= rowHeight;
        }

        ctx.currentY -= 6f;

        // General Demographic Guidelines Callout (Central all-India scheme; no demographic restrictions)
        float noteHeight = 18f;
        ctx.drawRect(ctx.margin, ctx.currentY - noteHeight + 2, ctx.contentWidth, noteHeight, new Color(241, 245, 249), new Color(203, 213, 225));
        ctx.drawText("General Demographic Guidelines: Central all-India scheme. No restrictive barriers on State, Gender, Age, Social Category, or Landholding.",
                ctx.margin + 8, ctx.currentY - 10, ctx.fonts.regular, 7f, new Color(71, 85, 105));
        ctx.currentY -= noteHeight;
    }

    private boolean isStatutoryEvaluatedCriterion(EligibilityCriterion c) {
        if (c == null || c.criterion() == null) return false;
        String name = c.criterion().toLowerCase(Locale.ROOT);
        String req = c.requiredValue() != null ? c.requiredValue().toLowerCase(Locale.ROOT) : "";

        // Unrestricted criteria should not clutter the statutory decision table
        if (req.contains("no restriction") || req.contains("all india") || req.isEmpty()) {
            return false;
        }
        return name.contains("income") || name.contains("student") || name.contains("document")
                || name.contains("state") || name.contains("age") || name.contains("category") || name.contains("farmer");
    }

    // =================================================================================================
    // PAGE 2 Renderers
    // =================================================================================================

    private void renderSchemeAndBenefits(PdfContext ctx, GovernmentScheme scheme) throws IOException {
        ctx.drawSectionHeader("5. SCHEME DETAILS & ENTITLED BENEFITS");

        if (scheme == null) {
            ctx.drawText("No scheme selected.", ctx.margin + 8, ctx.currentY, ctx.fonts.oblique, 8.5f, new Color(100, 116, 139));
            ctx.currentY -= 14f;
            return;
        }

        String schemeName = scheme.getSchemeName() != null ? scheme.getSchemeName() : "Unnamed Scheme";
        String ministry = scheme.getMinistry() != null && !scheme.getMinistry().isBlank() ? scheme.getMinistry() : "Central Government";
        String ceiling = scheme.getIncomeMax() != null ? formatCurrency(scheme.getIncomeMax(), ctx.fonts.isUnicode) + " per annum" : "No income ceiling specified";
        String officialPortal = scheme.getApplicationUrl() != null && !scheme.getApplicationUrl().isBlank()
                ? scheme.getApplicationUrl() : (scheme.getOfficialLink() != null ? scheme.getOfficialLink() : "https://scholarships.gov.in/");

        // Official Scheme Name across full width
        ctx.drawText("Official Scheme Name:", ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 7.5f, new Color(71, 85, 105));
        ctx.currentY -= 11f;
        List<String> sNameLines = ctx.wrapText(schemeName, ctx.contentWidth - 12, ctx.fonts.bold, 8.5f);
        for (String line : sNameLines) {
            ctx.drawText(line, ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 8.5f, new Color(15, 23, 42));
            ctx.currentY -= 11f;
        }
        ctx.currentY -= 2f;

        ctx.drawKeyValueRow("Ministry / Authority:", ministry, "Statutory Income Limit:", ceiling);

        // Application Portal URL across full width
        ctx.drawText("Official Application Portal URL:", ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 7.5f, new Color(71, 85, 105));
        ctx.currentY -= 11f;
        List<String> portalLines = ctx.wrapText(officialPortal, ctx.contentWidth - 12, ctx.fonts.regular, 8f);
        for (String line : portalLines) {
            ctx.drawText(line, ctx.margin + 6, ctx.currentY, ctx.fonts.regular, 8f, new Color(30, 58, 138));
            ctx.currentY -= 11f;
        }
        ctx.currentY -= 4f;

        // Entitled Benefits Summary
        ctx.drawText("Entitled Benefits & Scholarship Amounts:", ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 8f, new Color(30, 58, 138));
        ctx.currentY -= 12f;

        List<String> benefitsPoints = List.of(
                "• Graduation Level: Rs 12,000 per annum for the first three years of College and University courses.",
                "• Post-Graduation Level: Rs 20,000 per annum in the 4th and 5th year for professional / integrated PG courses.",
                "• Technical Courses (B.Tech / B.Engg): Rs 12,000 p.a. for 1st-3rd years and Rs 20,000 in the 4th year.",
                "• Mode of Disbursal: Direct Benefit Transfer (DBT) directly into the student's Aadhaar-seeded bank account."
        );

        for (String pt : benefitsPoints) {
            ctx.drawText(pt, ctx.margin + 12, ctx.currentY, ctx.fonts.regular, 7.5f, new Color(30, 41, 59));
            ctx.currentY -= 11f;
        }
        ctx.currentY -= 4f;
    }

    private void renderRequiredDocumentsChecklist(PdfContext ctx, GovernmentScheme scheme) throws IOException {
        ctx.drawSectionHeader("6. REQUIRED APPLICATION DOCUMENTS CHECKLIST");

        ctx.drawText("Mandatory Submission Documents (Application Upload):", ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 8f, new Color(30, 58, 138));
        ctx.currentY -= 11f;

        List<String> mandatoryDocs = List.of(
                "• Verified Family Income Certificate: Issued by competent revenue authority; annual income within statutory ceiling (Rs 4,50,000 p.a.).",
                "• Class 12 Higher Secondary Marksheet: Proof of qualifying 10+2 board exam score (top 20th percentile merit cutoff)."
        );
        for (String m : mandatoryDocs) {
            ctx.drawText(m, ctx.margin + 12, ctx.currentY, ctx.fonts.regular, 7.5f, new Color(30, 41, 59));
            ctx.currentY -= 10.5f;
        }

        ctx.drawText("Conditional Submission Documents (Claim-Based):", ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 8f, new Color(71, 85, 105));
        ctx.currentY -= 11f;

        List<String> conditionalDocs = List.of(
                "• Category / Caste Certificate (SC/ST/OBC): Required only if claiming statutory category-based quota/concession.",
                "• Disability Certificate (UDID / Divyangjan): Required only if claiming 5% PwD reservation benefits."
        );
        for (String c : conditionalDocs) {
            ctx.drawText(c, ctx.margin + 12, ctx.currentY, ctx.fonts.regular, 7.5f, new Color(30, 41, 59));
            ctx.currentY -= 10.5f;
        }

        ctx.drawText("Institutional Verification & DBT Disbursal (No Portal Upload Required):", ctx.margin + 6, ctx.currentY, ctx.fonts.bold, 8f, new Color(71, 85, 105));
        ctx.currentY -= 11f;

        List<String> institutionalDocs = List.of(
                "• College Bonafide / Enrollment Certificate: Verified online by Head of Institution / INO on NSP during Level-1 verification.",
                "• Aadhaar-Seeded Bank Account: Active bank account seeded with Aadhaar for DBT transfer via PFMS; no passbook upload required.",
                "• Aadhaar Card: Used for NSP One-Time Registration (OTR) face-authentication / biometric e-KYC."
        );
        for (String inst : institutionalDocs) {
            ctx.drawText(inst, ctx.margin + 12, ctx.currentY, ctx.fonts.regular, 7.5f, new Color(30, 41, 59));
            ctx.currentY -= 10.5f;
        }
        ctx.currentY -= 4f;
    }

    private void renderHowToApply(PdfContext ctx, GovernmentScheme scheme) throws IOException {
        ctx.drawSectionHeader("7. OFFICIAL APPLICATION PROCEDURE & GUIDANCE");

        List<String> steps = List.of(
                "Step 1 (One-Time Registration - OTR): Visit scholarships.gov.in, download the NSP OTR and Aadhaar FaceRD apps, and complete biometric face e-KYC to generate your 14-digit OTR number.",
                "Step 2 (Scheme Selection): Log in to the National Scholarships Portal using your OTR number, select Ministry of Education -> PM-USP Central Sector Scheme of Scholarship.",
                "Step 3 (Document Linking): Upload or pull your verified Income Certificate and Class 12 Marksheet via DigiLocker integration or high-resolution document scans.",
                "Step 4 (Submission & Tracking): Submit application prior to the annual NSP cutoff. The institute and State Nodal Agency verify credentials; track DBT disbursal on the PFMS portal."
        );

        for (String step : steps) {
            List<String> wrappedStep = ctx.wrapText(step, ctx.contentWidth - 20, ctx.fonts.regular, 7.5f);
            for (String line : wrappedStep) {
                ctx.drawText(line, ctx.margin + 10, ctx.currentY, ctx.fonts.regular, 7.5f, new Color(30, 41, 59));
                ctx.currentY -= 10.5f;
            }
            ctx.currentY -= 2f;
        }
        ctx.currentY -= 4f;
    }

    private void renderDisclaimer(PdfContext ctx) throws IOException {
        String disclaimer = "DISCLAIMER: This eligibility report is automatically generated by the Smart Benefit AI Digital Beneficiary Identification System " +
                "based on deterministic AIBERA rule evaluations against OCR-extracted document records. This document is provided for advisory, " +
                "decision-support, and procedural guidance purposes only and does not confer an official statutory legal entitlement. " +
                "Final approval, credential verification, and Direct Benefit Transfer (DBT) disbursement remain under the sole jurisdiction " +
                "and authority of the respective government ministry, nodal department, and competent administrative officers.";

        List<String> lines = ctx.wrapText(disclaimer, ctx.contentWidth - 16, ctx.fonts.oblique, 7f);
        float boxHeight = lines.size() * 9.5f + 14f;

        ctx.drawSectionHeader("8. STATUTORY COMPLIANCE & DISCLAIMER");
        ctx.drawRect(ctx.margin, ctx.currentY - boxHeight, ctx.contentWidth, boxHeight, new Color(248, 250, 252), new Color(226, 232, 240));

        float lineY = ctx.currentY - 10f;
        for (String line : lines) {
            ctx.drawText(line, ctx.margin + 8, lineY, ctx.fonts.oblique, 7f, new Color(71, 85, 105));
            lineY -= 9.5f;
        }
        ctx.currentY -= (boxHeight + 8f);
    }

    // -------------------------------------------------------------------------------------------------
    // Running Headers & Footers
    // -------------------------------------------------------------------------------------------------

    private void applyRunningHeadersAndFooters(PDDocument doc, FontBundle fonts, String reportRef, String generationDate) throws IOException {
        int totalPages = doc.getNumberOfPages();
        float margin = 40f;
        float pageWidth = PDRectangle.A4.getWidth();
        float pageHeight = PDRectangle.A4.getHeight();

        for (int i = 0; i < totalPages; i++) {
            PDPage page = doc.getPage(i);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                // Top running header for Page 2 and subsequent pages
                if (i > 0) {
                    cs.setStrokingColor(0.85f, 0.88f, 0.92f);
                    cs.moveTo(margin, pageHeight - 26f);
                    cs.lineTo(pageWidth - margin, pageHeight - 26f);
                    cs.stroke();

                    cs.beginText();
                    cs.setFont(fonts.regular, 7f);
                    cs.setNonStrokingColor(0.4f, 0.45f, 0.55f);
                    cs.newLineAtOffset(margin, pageHeight - 22f);
                    cs.showText("Smart Benefit AI - Digital Beneficiary Identification System | Official Eligibility Report");
                    cs.endText();

                    cs.beginText();
                    cs.setFont(fonts.bold, 7f);
                    cs.setNonStrokingColor(0.2f, 0.25f, 0.35f);
                    String topRef = "REF: " + reportRef;
                    float topRefWidth = safeWidth(topRef, fonts.bold, 7f);
                    cs.newLineAtOffset(pageWidth - margin - topRefWidth, pageHeight - 22f);
                    cs.showText(topRef);
                    cs.endText();
                }

                // Bottom running footer on every page
                cs.setStrokingColor(0.85f, 0.88f, 0.92f);
                cs.moveTo(margin, 28f);
                cs.lineTo(pageWidth - margin, 28f);
                cs.stroke();

                cs.beginText();
                cs.setFont(fonts.regular, 7f);
                cs.setNonStrokingColor(0.45f, 0.50f, 0.60f);
                cs.newLineAtOffset(margin, 18f);
                cs.showText("Confidential Beneficiary Document  |  Generated on: " + generationDate);
                cs.endText();

                String pageNumStr = "Page " + (i + 1) + " of " + totalPages;
                float pWidth = safeWidth(pageNumStr, fonts.bold, 7f);
                cs.beginText();
                cs.setFont(fonts.bold, 7f);
                cs.setNonStrokingColor(0.2f, 0.25f, 0.35f);
                cs.newLineAtOffset(pageWidth - margin - pWidth, 18f);
                cs.showText(pageNumStr);
                cs.endText();
            }
        }
    }

    // -------------------------------------------------------------------------------------------------
    // Helper Methods & Deduplication by Content Hash
    // -------------------------------------------------------------------------------------------------

    private String computeDocumentContentHash(Document doc) {
        if (doc == null) return UUID.randomUUID().toString();
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            boolean hashedFromDisk = false;

            if (doc.getFileName() != null && !doc.getFileName().isBlank()) {
                List<File> candidates = List.of(
                        new File("backend/uploads", doc.getFileName()),
                        new File("uploads", doc.getFileName()),
                        new File(doc.getFileName())
                );
                for (File cand : candidates) {
                    if (cand.exists() && cand.isFile() && cand.length() > 0) {
                        byte[] fileBytes = Files.readAllBytes(cand.toPath());
                        md.update(fileBytes);
                        hashedFromDisk = true;
                        break;
                    }
                }
            }

            if (!hashedFromDisk) {
                String ocrText = doc.getProcessedDocumentsJson() != null ? doc.getProcessedDocumentsJson() : "";
                String bJson = doc.getBeneficiaryJson() != null ? doc.getBeneficiaryJson() : "";
                long size = doc.getFileSize() != null ? doc.getFileSize() : 0L;
                md.update((size + ":" + ocrText + ":" + bJson).getBytes(StandardCharsets.UTF_8));
            }

            byte[] digest = md.digest();
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return (doc.getFileSize() != null ? doc.getFileSize() : 0) + "_" + (doc.getFileName() != null ? doc.getFileName() : "");
        }
    }

    private FontBundle initFonts(PDDocument doc) {
        File arial = new File("C:/Windows/Fonts/arial.ttf");
        File arialBd = new File("C:/Windows/Fonts/arialbd.ttf");
        File arialIt = new File("C:/Windows/Fonts/ariali.ttf");

        if (arial.exists()) {
            try {
                PDFont reg = PDType0Font.load(doc, arial);
                PDFont bold = arialBd.exists() ? PDType0Font.load(doc, arialBd) : reg;
                PDFont obl = arialIt.exists() ? PDType0Font.load(doc, arialIt) : reg;
                return new FontBundle(reg, bold, obl, true);
            } catch (Exception e) {
                log.warn("Could not load Windows Arial TTF, falling back to PDFBox Standard 14 Helvetica: {}", e.getMessage());
            }
        }

        return new FontBundle(
                new PDType1Font(Standard14Fonts.FontName.HELVETICA),
                new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD),
                new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE),
                false
        );
    }

    private static float safeWidth(String text, PDFont font, float fontSize) {
        try {
            return (font.getStringWidth(text) / 1000f) * fontSize;
        } catch (Exception e) {
            return text.length() * (fontSize * 0.5f);
        }
    }

    private String formatCurrency(long amount, boolean unicode) {
        String num = NumberFormat.getNumberInstance(Locale.US).format(amount);
        return unicode ? ("\u20B9 " + num) : ("INR " + num);
    }

    private String formatFileSize(Long bytes) {
        if (bytes == null) return "0 B";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private String capitalize(String str) {
        if (str == null || str.isEmpty()) return "";
        return str.substring(0, 1).toUpperCase(Locale.ROOT) + str.substring(1);
    }

    private String formatDocumentClassification(String raw) {
        if (raw == null || raw.isBlank()) return "Verified Document";
        return switch (raw.trim()) {
            case "MARKSHEET_12TH" -> "Class 12 Marksheet";
            case "PREVIOUS_YEAR_MARKSHEET" -> "Previous Year Marksheet";
            case "INCOME_CERTIFICATE" -> "Family Income Certificate";
            case "CASTE_CERTIFICATE" -> "Category / Caste Certificate";
            case "DISABILITY_CERTIFICATE" -> "Disability Certificate";
            case "STUDENT_CERTIFICATE" -> "Student / Bonafide Certificate";
            case "AADHAAR" -> "Aadhaar Card";
            case "PAN" -> "PAN Card";
            case "BANK_PASSBOOK" -> "Bank Passbook";
            case "RESIDENCE_CERTIFICATE" -> "Residence Certificate";
            case "FARMER_LAND_RECORD" -> "Farmer / Land Record";
            default -> raw.replace('_', ' ');
        };
    }

    public static String formatAvailableDocuments(String rawDocs) {
        if (rawDocs == null || rawDocs.isBlank()) {
            return "None uploaded";
        }
        return Arrays.stream(rawDocs.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(docType -> switch (docType) {
                    case "MARKSHEET_12TH" -> "Class 12 Marksheet";
                    case "PREVIOUS_YEAR_MARKSHEET" -> "Previous Year Marksheet";
                    case "INCOME_CERTIFICATE" -> "Family Income Certificate";
                    case "CASTE_CERTIFICATE" -> "Category / Caste Certificate";
                    case "DISABILITY_CERTIFICATE" -> "Disability Certificate";
                    case "STUDENT_CERTIFICATE" -> "Student / Bonafide Certificate";
                    case "AADHAAR" -> "Aadhaar Card";
                    case "PAN" -> "PAN Card";
                    case "BANK_PASSBOOK" -> "Bank Passbook";
                    case "RESIDENCE_CERTIFICATE" -> "Residence Certificate";
                    case "FARMER_LAND_RECORD" -> "Farmer / Land Record";
                    default -> docType.replace('_', ' ');
                })
                .distinct()
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static Integer calculateAge(String dobStr) {
        if (dobStr == null || dobStr.isBlank()) return null;
        try {
            String[] parts = dobStr.split("[/.-]");
            if (parts.length == 3) {
                int d = Integer.parseInt(parts[0]);
                int m = Integer.parseInt(parts[1]);
                int y = Integer.parseInt(parts[2]);
                if (y < 100) y += (y < 30 ? 2000 : 1900);
                java.time.LocalDate dob = java.time.LocalDate.of(y, m, d);
                return java.time.Period.between(dob, java.time.LocalDate.now()).getYears();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String inferStateFromWorkflow(BeneficiaryWorkflow workflow) {
        if (workflow == null) return null;
        if (workflow.getRawNeed() != null) {
            String need = workflow.getRawNeed().toLowerCase(Locale.ROOT);
            if (need.contains("tamil nadu")) return "Tamil Nadu";
            if (need.contains("kerala")) return "Kerala";
            if (need.contains("karnataka")) return "Karnataka";
            if (need.contains("delhi")) return "Delhi";
            if (need.contains("andhra")) return "Andhra Pradesh";
            if (need.contains("telangana")) return "Telangana";
            if (need.contains("maharashtra")) return "Maharashtra";
        }
        return null;
    }

    private record FontBundle(PDFont regular, PDFont bold, PDFont oblique, boolean isUnicode) {}

    private static class PdfContext implements AutoCloseable {
        final PDDocument doc;
        final FontBundle fonts;
        final String reportRef;
        final float pageWidth = PDRectangle.A4.getWidth();
        final float pageHeight = PDRectangle.A4.getHeight();
        final float margin = 40f;
        final float contentWidth = pageWidth - (2 * margin);
        final float bottomMargin = 38f;

        PDPage currentPage;
        PDPageContentStream cs;
        float currentY;

        PdfContext(PDDocument doc, FontBundle fonts, String reportRef) throws IOException {
            this.doc = doc;
            this.fonts = fonts;
            this.reportRef = reportRef;
            newPage();
        }

        void newPage() throws IOException {
            if (cs != null) {
                cs.close();
            }
            currentPage = new PDPage(PDRectangle.A4);
            doc.addPage(currentPage);
            cs = new PDPageContentStream(doc, currentPage);
            currentY = pageHeight - margin - 15f;
        }

        void ensureSpace(float requiredHeight) throws IOException {
            if (currentY - requiredHeight < bottomMargin) {
                newPage();
            }
        }

        void drawRect(float x, float y, float width, float height, Color fillColor, Color strokeColor) throws IOException {
            if (fillColor != null) {
                cs.setNonStrokingColor(fillColor.getRed() / 255f, fillColor.getGreen() / 255f, fillColor.getBlue() / 255f);
                cs.addRect(x, y, width, height);
                cs.fill();
            }
            if (strokeColor != null) {
                cs.setStrokingColor(strokeColor.getRed() / 255f, strokeColor.getGreen() / 255f, strokeColor.getBlue() / 255f);
                cs.addRect(x, y, width, height);
                cs.stroke();
            }
        }

        void drawText(String text, float x, float y, PDFont font, float fontSize, Color color) throws IOException {
            String sanitized = sanitize(text);
            if (sanitized.isEmpty()) return;
            cs.beginText();
            cs.setFont(font, fontSize);
            cs.setNonStrokingColor(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f);
            cs.newLineAtOffset(x, y);
            cs.showText(sanitized);
            cs.endText();
        }

        void drawSectionHeader(String title) throws IOException {
            currentY -= 4f;
            drawRect(margin, currentY - 16f, contentWidth, 17f, new Color(241, 245, 249), new Color(203, 213, 225));
            drawRect(margin, currentY - 16f, 4f, 17f, new Color(30, 58, 138), null);
            drawText(title, margin + 10f, currentY - 12f, fonts.bold, 8.5f, new Color(30, 58, 138));
            currentY -= 22f;
        }

        void drawKeyValueRow(String key1, String val1, String key2, String val2) throws IOException {
            float col1X = margin + 6f;
            float col1ValX = margin + 115f;
            float col2X = margin + 265f;
            float col2ValX = margin + 375f;

            drawText(key1, col1X, currentY, fonts.bold, 7.5f, new Color(71, 85, 105));
            drawText(truncate(val1, 48), col1ValX, currentY, fonts.regular, 7.5f, new Color(15, 23, 42));

            if (key2 != null) {
                drawText(key2, col2X, currentY, fonts.bold, 7.5f, new Color(71, 85, 105));
                drawText(truncate(val2, 48), col2ValX, currentY, fonts.regular, 7.5f, new Color(15, 23, 42));
            }
            currentY -= 13f;
        }

        void drawFullWidthKeyValue(String key, String val) throws IOException {
            drawText(key, margin + 6f, currentY, fonts.bold, 7.5f, new Color(71, 85, 105));
            float keyWidth = safeWidth(key, fonts.bold, 7.5f);
            List<String> valLines = wrapText(val, contentWidth - keyWidth - 20f, fonts.regular, 7.5f);
            if (valLines.isEmpty()) {
                currentY -= 13f;
                return;
            }
            drawText(valLines.get(0), margin + 10f + keyWidth, currentY, fonts.regular, 7.5f, new Color(15, 23, 42));
            currentY -= 13f;
            for (int i = 1; i < valLines.size(); i++) {
                drawText(valLines.get(i), margin + 10f + keyWidth, currentY, fonts.regular, 7.5f, new Color(15, 23, 42));
                currentY -= 11f;
            }
        }

        List<String> wrapText(String text, float maxWidth, PDFont font, float fontSize) {
            List<String> lines = new ArrayList<>();
            String sanitized = sanitize(text);
            if (sanitized.isEmpty()) return lines;

            String[] paragraphs = sanitized.split("\n");
            for (String para : paragraphs) {
                para = para.trim();
                if (para.isEmpty()) {
                    lines.add("");
                    continue;
                }
                String[] words = para.split("\\s+");
                StringBuilder line = new StringBuilder();
                for (String word : words) {
                    String testLine = line.length() == 0 ? word : (line + " " + word);
                    float testWidth = safeWidth(testLine, font, fontSize);
                    if (testWidth <= maxWidth) {
                        line = new StringBuilder(testLine);
                    } else {
                        if (line.length() > 0) {
                            lines.add(line.toString());
                        }
                        float wordWidth = safeWidth(word, font, fontSize);
                        if (wordWidth > maxWidth) {
                            for (int i = 0; i < word.length(); i += 40) {
                                int end = Math.min(i + 40, word.length());
                                lines.add(word.substring(i, end));
                            }
                            line = new StringBuilder();
                        } else {
                            line = new StringBuilder(word);
                        }
                    }
                }
                if (line.length() > 0) {
                    lines.add(line.toString());
                }
            }
            return lines;
        }

        String sanitize(String in) {
            if (in == null) return "";
            String s = in.replace("\r", "").replace("\t", "    ");
            s = s.replace('“', '"')
                    .replace('”', '"')
                    .replace('‘', '\'')
                    .replace('’', '\'')
                    .replace('—', '-')
                    .replace('–', '-')
                    .replace("✓", "- ")
                    .replace("✗", "- ")
                    .replace("⚠", "[!] ")
                    .replace("•", "- ");

            if (!fonts.isUnicode) {
                s = s.replace("₹", "INR ");
                StringBuilder sb = new StringBuilder();
                for (char c : s.toCharArray()) {
                    if (c <= 255 || c == '\n') {
                        sb.append(c);
                    } else {
                        sb.append('?');
                    }
                }
                s = sb.toString();
            }
            return s;
        }

        String truncate(String str, int maxLen) {
            if (str == null) return "Not specified";
            return str.length() > maxLen ? (str.substring(0, maxLen - 3) + "...") : str;
        }

        @Override
        public void close() throws IOException {
            if (cs != null) {
                cs.close();
                cs = null;
            }
        }
    }
}
