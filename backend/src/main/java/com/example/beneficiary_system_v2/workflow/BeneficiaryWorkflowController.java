package com.example.beneficiary_system_v2.workflow;

import com.example.beneficiary_system_v2.algorithm.EligibilityEvaluationResponse;
import com.example.beneficiary_system_v2.algorithm.EligibilityRankingService;
import com.example.beneficiary_system_v2.ai.GeminiIntentService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileFusionService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileResponse;
import com.example.beneficiary_system_v2.report.PdfReportService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/workflows")
public class BeneficiaryWorkflowController {

    private static final Logger log = LoggerFactory.getLogger(BeneficiaryWorkflowController.class);
    private final BeneficiaryWorkflowRepository beneficiaryWorkflowRepository;
    private final WorkflowSchemeRepository workflowSchemeRepository;
    private final GovernmentSchemeRepository governmentSchemeRepository;
    private final DeterministicIntentService deterministicIntentService;
    private final GeminiIntentService geminiIntentService;
    private final SchemeRecommendationService schemeRecommendationService;
    private final SchemeSelectionService schemeSelectionService;
    private final BeneficiaryProfileFusionService beneficiaryProfileFusionService;
    private final EligibilityRankingService eligibilityRankingService;
    private final PdfReportService pdfReportService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public BeneficiaryWorkflowController(
            BeneficiaryWorkflowRepository beneficiaryWorkflowRepository,
            WorkflowSchemeRepository workflowSchemeRepository,
            GovernmentSchemeRepository governmentSchemeRepository,
            DeterministicIntentService deterministicIntentService,
            GeminiIntentService geminiIntentService,
            SchemeRecommendationService schemeRecommendationService,
            SchemeSelectionService schemeSelectionService,
            BeneficiaryProfileFusionService beneficiaryProfileFusionService,
            EligibilityRankingService eligibilityRankingService
    ) {
        this(beneficiaryWorkflowRepository, workflowSchemeRepository, governmentSchemeRepository,
                deterministicIntentService, geminiIntentService, schemeRecommendationService,
                schemeSelectionService, beneficiaryProfileFusionService, eligibilityRankingService, null);
    }

    @Autowired
    public BeneficiaryWorkflowController(
            BeneficiaryWorkflowRepository beneficiaryWorkflowRepository,
            WorkflowSchemeRepository workflowSchemeRepository,
            GovernmentSchemeRepository governmentSchemeRepository,
            DeterministicIntentService deterministicIntentService,
            GeminiIntentService geminiIntentService,
            SchemeRecommendationService schemeRecommendationService,
            SchemeSelectionService schemeSelectionService,
            BeneficiaryProfileFusionService beneficiaryProfileFusionService,
            EligibilityRankingService eligibilityRankingService,
            PdfReportService pdfReportService
    ) {
        this.beneficiaryWorkflowRepository = beneficiaryWorkflowRepository;
        this.workflowSchemeRepository = workflowSchemeRepository;
        this.governmentSchemeRepository = governmentSchemeRepository;
        this.deterministicIntentService = deterministicIntentService;
        this.geminiIntentService = geminiIntentService;
        this.schemeRecommendationService = schemeRecommendationService;
        this.schemeSelectionService = schemeSelectionService;
        this.beneficiaryProfileFusionService = beneficiaryProfileFusionService;
        this.eligibilityRankingService = eligibilityRankingService;
        this.pdfReportService = pdfReportService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BeneficiaryWorkflow createWorkflow(@RequestBody CreateWorkflowRequest request) {
        if (request == null || request.need() == null || request.need().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Field 'need' is required.");
        }

        String trimmedNeed = request.need().trim();
        WorkflowIntent deterministicIntent = deterministicIntentService.deriveIntent(trimmedNeed);
        WorkflowIntent intent = "GENERAL".equals(deterministicIntent.category())
                ? geminiIntentService.deriveIntent(trimmedNeed)
                : deterministicIntent;
        if (intent == null) {
            intent = deterministicIntent;
        }
        String normalizedMode = (request.inputMode() != null && "VOICE".equalsIgnoreCase(request.inputMode().trim()))
                ? "VOICE"
                : "TEXT";
        String cleanOriginalNeed = (request.originalNeed() != null && !request.originalNeed().isBlank())
                ? request.originalNeed().trim()
                : null;
        String cleanLanguage = (request.spokenLanguage() != null && !request.spokenLanguage().isBlank())
                ? request.spokenLanguage().trim().toLowerCase(Locale.ROOT)
                : null;

        LocalDateTime now = LocalDateTime.now();
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder()
                .rawNeed(trimmedNeed)
                .originalNeed(cleanOriginalNeed)
                .inputMode(normalizedMode)
                .spokenLanguage(cleanLanguage)
                .intentJson(writeIntent(intent))
                .status(WorkflowStatus.CREATED)
                .createdAt(now)
                .updatedAt(now)
                .build();
        workflow = beneficiaryWorkflowRepository.save(workflow);
        schemeRecommendationService.recommendSchemes(workflow, intent);
        return beneficiaryWorkflowRepository.findById(workflow.getId()).orElseThrow();
    }

    public WorkflowDetailsResponse getWorkflow(Long id) {
        return getWorkflow(id, false);
    }

    @GetMapping("/{id}")
    public WorkflowDetailsResponse getWorkflow(
            @PathVariable Long id,
            @RequestParam(value = "includeExplanations", defaultValue = "false") boolean includeExplanations
    ) {
        BeneficiaryWorkflow workflow = beneficiaryWorkflowRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workflow " + id + " was not found."));
        List<Long> recommendedSchemeIds = workflowSchemeRepository.findByWorkflowIdAndRecommendedTrueOrderByIdAsc(id).stream()
                .map(WorkflowScheme::getSchemeId)
                .toList();
        Map<Long, GovernmentScheme> schemesById = governmentSchemeRepository.findAllById(recommendedSchemeIds).stream()
                .collect(Collectors.toMap(GovernmentScheme::getId, Function.identity()));
        List<GovernmentScheme> recommendedSchemes = recommendedSchemeIds.stream()
                .map(schemesById::get)
                .filter(java.util.Objects::nonNull)
                .toList();
        GovernmentScheme selectedScheme = workflowSchemeRepository.findByWorkflowId(id).stream()
                .filter(WorkflowScheme::isSelected)
                .findFirst()
                .flatMap(ws -> governmentSchemeRepository.findById(ws.getSchemeId()))
                .orElse(null);
        if (!includeExplanations) {
            return new WorkflowDetailsResponse(workflow, recommendedSchemes, selectedScheme, null);
        }
        WorkflowIntent intent = readIntent(workflow.getIntentJson(), workflow.getRawNeed());
        SchemeRecommendationService.StructuredRecommendationDetails structured =
                schemeRecommendationService.buildStructuredDetails(recommendedSchemes, intent, workflow.getRawNeed());
        return new WorkflowDetailsResponse(
                workflow,
                recommendedSchemes,
                selectedScheme,
                structured.explanations(),
                structured.retrievalStatus(),
                structured.primarySchemes(),
                structured.alternativeSchemes(),
                structured.clarificationQuestions()
        );
    }

    private WorkflowIntent readIntent(String intentJson, String rawNeed) {
        if (intentJson != null && !intentJson.isBlank()) {
            try {
                return objectMapper.readValue(intentJson, WorkflowIntent.class);
            } catch (Exception ignored) {
            }
        }
        return deterministicIntentService.deriveIntent(rawNeed != null ? rawNeed : "");
    }

    @GetMapping("/{workflowId}/profile")
    public BeneficiaryProfileResponse getProfile(@PathVariable Long workflowId) {
        if (!beneficiaryWorkflowRepository.existsById(workflowId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Workflow " + workflowId + " was not found.");
        }
        BeneficiaryProfileResponse response = beneficiaryProfileFusionService.fuse(workflowId);
        log.info("[FINAL API RESPONSE] {}", response);
        return response;
    }

    @PostMapping("/{workflowId}/eligibility/evaluate")
    public EligibilityEvaluationResponse evaluateEligibility(@PathVariable Long workflowId) {
        if (!beneficiaryWorkflowRepository.existsById(workflowId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Workflow " + workflowId + " was not found.");
        }
        return eligibilityRankingService.evaluate(workflowId);
    }

    @PostMapping("/{workflowId}/schemes/{schemeId}/select")
    public SchemeSelectionResponse selectScheme(@PathVariable Long workflowId, @PathVariable Long schemeId) {
        return schemeSelectionService.selectRecommendedScheme(workflowId, schemeId);
    }

    @GetMapping("/{workflowId}/application")
    public ApplicationInfoResponse getApplicationInfo(@PathVariable Long workflowId) {
        if (!beneficiaryWorkflowRepository.existsById(workflowId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Workflow " + workflowId + " was not found.");
        }
        WorkflowScheme selectedWorkflowScheme = workflowSchemeRepository.findByWorkflowId(workflowId).stream()
                .filter(WorkflowScheme::isSelected)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "No scheme has been selected for workflow " + workflowId + "."
                ));
        GovernmentScheme scheme = governmentSchemeRepository.findById(selectedWorkflowScheme.getSchemeId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Selected scheme does not exist."
                ));
        List<DocumentRequirement> requirements = resolveDocumentRequirements(workflowId, scheme);
        List<String> docs = requirements.stream().map(DocumentRequirement::documentType).toList();
        String howToApply = (scheme.getApplication() == null || scheme.getApplication().isBlank())
                ? "Visit the official portal or contact the relevant department office for application instructions."
                : scheme.getApplication();

        String officialLink = (scheme.getOfficialLink() == null || scheme.getOfficialLink().isBlank())
            ? (scheme.getSlug() != null && !scheme.getSlug().isBlank()
                ? "https://www.myscheme.gov.in/schemes/" + scheme.getSlug()
                : scheme.getApplicationUrl())
            : scheme.getOfficialLink();

        String applicationUrl = (scheme.getApplicationUrl() == null || scheme.getApplicationUrl().isBlank())
            ? (scheme.getApplicationLink() == null || scheme.getApplicationLink().isBlank()
                ? officialLink
                : scheme.getApplicationLink())
            : scheme.getApplicationUrl();

        log.info("workflowId={} selectedSchemeId={} applicationUrl={} officialLink={} requiredDocuments={}",
            workflowId, scheme.getId(), applicationUrl, officialLink, docs);

        return new ApplicationInfoResponse(
                workflowId,
                scheme.getSchemeName(),
                scheme.getBenefits(),
                scheme.getEligibility(),
                howToApply,
                docs,
                officialLink,
                applicationUrl
        );
    }

    @GetMapping(value = "/{workflowId}/report/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> getPdfReport(@PathVariable Long workflowId) {
        if (!beneficiaryWorkflowRepository.existsById(workflowId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Workflow " + workflowId + " was not found.");
        }
        byte[] pdfBytes = pdfReportService.generateReport(workflowId);
        String filename = "SmartBenefitAI_Workflow_" + workflowId + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(pdfBytes);
    }

    @GetMapping("/{workflowId}/requirements")
    public List<DocumentRequirement> getRequirements(@PathVariable Long workflowId) {
        if (!beneficiaryWorkflowRepository.existsById(workflowId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Workflow " + workflowId + " does not exist.");
        }

        WorkflowScheme selectedWorkflowScheme = workflowSchemeRepository.findByWorkflowId(workflowId).stream()
                .filter(WorkflowScheme::isSelected)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "No scheme has been selected for workflow " + workflowId + "."
                ));
        GovernmentScheme selectedScheme = governmentSchemeRepository.findById(selectedWorkflowScheme.getSchemeId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Selected scheme " + selectedWorkflowScheme.getSchemeId() + " does not exist."
                ));
        if (selectedScheme.getDocumentsRequired() == null || selectedScheme.getDocumentsRequired().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Selected scheme " + selectedScheme.getId() + " has no document requirements configured."
            );
        }

        List<DocumentRequirement> requirements = resolveDocumentRequirements(workflowId, selectedScheme);
        log.info("workflowId={} selectedSchemeId={} requirementsResponse={}",
            workflowId, selectedScheme.getId(), requirements);
        return requirements;
    }

    public List<DocumentRequirement> resolveDocumentRequirements(Long workflowId, GovernmentScheme selectedScheme) {
        BeneficiaryWorkflow workflow = beneficiaryWorkflowRepository.findById(workflowId).orElse(null);
        String rawNeed = "";
        if (workflow != null && workflow.getRawNeed() != null) {
            rawNeed = workflow.getRawNeed();
        }
        String normalizedNeed = rawNeed.toLowerCase(Locale.ROOT);

        BeneficiaryProfileResponse fusedProfile = null;
        try {
            fusedProfile = beneficiaryProfileFusionService.fuse(workflowId);
        } catch (Exception ignored) {
        }

        boolean applicantHasDisability = containsDisabilityKeyword(normalizedNeed);
        boolean isRenewal = containsRenewalKeyword(normalizedNeed);
        boolean applicantIsReserved = containsReservedCategoryKeyword(normalizedNeed);
        boolean applicantIsGeneral = containsGeneralCategoryKeyword(normalizedNeed);

        if (fusedProfile != null && fusedProfile.beneficiaryData() != null) {
            String cat = fusedProfile.beneficiaryData().category();
            if (cat != null && !cat.isBlank()) {
                String catUpper = cat.toUpperCase(Locale.ROOT);
                if (catUpper.contains("SC") || catUpper.contains("ST") || catUpper.contains("OBC") || catUpper.contains("EWS") || catUpper.contains("BC")) {
                    applicantIsReserved = true;
                    applicantIsGeneral = false;
                } else if (catUpper.contains("GENERAL") || catUpper.contains("OPEN") || catUpper.contains("OC")) {
                    applicantIsGeneral = true;
                    applicantIsReserved = false;
                }
            }
        }

        boolean isPmUsp = (selectedScheme.getId() != null && selectedScheme.getId() == 3278)
                || (selectedScheme.getSchemeName() != null && selectedScheme.getSchemeName().toLowerCase(Locale.ROOT).contains("pm-usp"));

        if (isPmUsp) {
            List<DocumentRequirement> reqs = new ArrayList<>();
            if (isRenewal) {
                reqs.add(new DocumentRequirement(
                        "PREVIOUS_YEAR_MARKSHEET",
                        true,
                        "MANDATORY",
                        "Mandatory for renewal applicants (proof of passing previous academic year)",
                        "Previous Year Marksheet"
                ));
                reqs.add(new DocumentRequirement(
                        "INCOME_CERTIFICATE",
                        true,
                        "MANDATORY",
                        "Mandatory for renewal applicants (family income ≤ ₹4,50,000/annum)",
                        "Family Income Certificate"
                ));
            } else {
                reqs.add(new DocumentRequirement(
                        "MARKSHEET_12TH",
                        true,
                        "MANDATORY",
                        "Mandatory for fresh applicants (academic eligibility verification)",
                        "Class 12 Marksheet"
                ));
                reqs.add(new DocumentRequirement(
                        "INCOME_CERTIFICATE",
                        true,
                        "MANDATORY",
                        "Mandatory for fresh applicants (family income ≤ ₹4,50,000/annum)",
                        "Family Income Certificate"
                ));
            }

            // Caste / Category Certificate
            if (applicantIsReserved) {
                reqs.add(new DocumentRequirement(
                        "CASTE_CERTIFICATE",
                        true,
                        "MANDATORY",
                        "Mandatory for reserved category verification",
                        "Category / Caste Certificate"
                ));
            } else if (!applicantIsGeneral) {
                // Category undeclared -> conditional
                reqs.add(new DocumentRequirement(
                        "CASTE_CERTIFICATE",
                        false,
                        "CONDITIONAL",
                        "If applicable (required only for reserved category students: SC/ST/OBC)",
                        "Category / Caste Certificate"
                ));
            }
            // If applicantIsGeneral, omitted per Rule 7

            // Disability Certificate
            if (applicantHasDisability) {
                reqs.add(new DocumentRequirement(
                        "DISABILITY_CERTIFICATE",
                        true,
                        "MANDATORY",
                        "Mandatory based on declared disability status (≥40% qualifying disability)",
                        "Disability Certificate"
                ));
            } else {
                reqs.add(new DocumentRequirement(
                        "DISABILITY_CERTIFICATE",
                        false,
                        "CONDITIONAL",
                        "If applicable (only for applicants with qualifying disability ≥40%)",
                        "Disability Certificate"
                ));
            }

            return reqs;
        }

        return resolveGenericSchemeRequirements(selectedScheme, normalizedNeed, applicantHasDisability, isRenewal, applicantIsReserved, applicantIsGeneral);
    }

    private static List<DocumentRequirement> resolveGenericSchemeRequirements(
            GovernmentScheme selectedScheme,
            String normalizedNeed,
            boolean applicantHasDisability,
            boolean isRenewal,
            boolean applicantIsReserved,
            boolean applicantIsGeneral
    ) {
        String rawDocuments = selectedScheme.getDocumentsRequired();
        if (rawDocuments == null || rawDocuments.isBlank()) {
            return List.of();
        }
        List<String> rawChunks = Arrays.stream(rawDocuments.split("[;,\\r\\n]+"))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
        List<DocumentRequirement> requirements = new ArrayList<>();
        LinkedHashSet<String> seenTypes = new LinkedHashSet<>();

        for (String chunk : rawChunks) {
            String cleaned = cleanDocumentRequirement(chunk);
            if (cleaned == null) continue;
            String docType = supportedDocumentType(cleaned);
            if (docType == null || !shouldKeepDocumentType(rawDocuments, docType)) continue;
            if (seenTypes.contains(docType)) continue;

            String lowerChunk = chunk.toLowerCase(Locale.ROOT);
            boolean conditionalMarker = lowerChunk.contains("if applicable") || lowerChunk.contains("if any")
                    || lowerChunk.contains("wherever applicable") || lowerChunk.contains("optional");

            if ("MARKSHEET_12TH".equals(docType)) {
                if (isRenewal) continue;
                seenTypes.add(docType);
                requirements.add(new DocumentRequirement(
                        docType,
                        !conditionalMarker,
                        conditionalMarker ? "CONDITIONAL" : "MANDATORY",
                        conditionalMarker ? "If applicable" : "Mandatory for fresh applicants",
                        defaultLabelForType(docType)
                ));
            } else if ("PREVIOUS_YEAR_MARKSHEET".equals(docType)) {
                if (!isRenewal) continue;
                seenTypes.add(docType);
                requirements.add(new DocumentRequirement(
                        docType,
                        true,
                        "MANDATORY",
                        "Mandatory for renewal applicants",
                        defaultLabelForType(docType)
                ));
            } else if ("DISABILITY_CERTIFICATE".equals(docType)) {
                seenTypes.add(docType);
                boolean schemeDisabilityMandatory = Boolean.TRUE.equals(selectedScheme.getDisabilityRequired());
                if (schemeDisabilityMandatory) {
                    requirements.add(new DocumentRequirement(
                            docType,
                            true,
                            "MANDATORY",
                            "Mandatory for scheme eligibility",
                            defaultLabelForType(docType)
                    ));
                } else if (applicantHasDisability) {
                    requirements.add(new DocumentRequirement(
                            docType,
                            true,
                            "MANDATORY",
                            "Mandatory based on declared disability status",
                            defaultLabelForType(docType)
                    ));
                } else {
                    requirements.add(new DocumentRequirement(
                            docType,
                            false,
                            "CONDITIONAL",
                            "If applicable (only for applicants with qualifying disability)",
                            defaultLabelForType(docType)
                    ));
                }
            } else if ("CASTE_CERTIFICATE".equals(docType)) {
                boolean schemeRequiresCaste = selectedScheme.getCasteCriteria() != null
                        && !selectedScheme.getCasteCriteria().isBlank()
                        && !selectedScheme.getCasteCriteria().equals("[]");
                if (schemeRequiresCaste) {
                    if (applicantIsGeneral) {
                        seenTypes.add(docType);
                        requirements.add(new DocumentRequirement(
                                docType,
                                false,
                                "CONDITIONAL",
                                "Required for eligible reserved categories",
                                defaultLabelForType(docType)
                        ));
                    } else {
                        seenTypes.add(docType);
                        requirements.add(new DocumentRequirement(
                                docType,
                                true,
                                "MANDATORY",
                                "Mandatory for category verification",
                                defaultLabelForType(docType)
                        ));
                    }
                } else if (conditionalMarker || lowerChunk.contains("reserved")) {
                    if (applicantIsReserved) {
                        seenTypes.add(docType);
                        requirements.add(new DocumentRequirement(
                                docType,
                                true,
                                "MANDATORY",
                                "Mandatory for reserved category verification",
                                defaultLabelForType(docType)
                        ));
                    } else if (applicantIsGeneral) {
                        // Omit for general applicants per Rule 7
                    } else {
                        seenTypes.add(docType);
                        requirements.add(new DocumentRequirement(
                                docType,
                                false,
                                "CONDITIONAL",
                                "If applicable (for reserved category applicants)",
                                defaultLabelForType(docType)
                        ));
                    }
                } else {
                    seenTypes.add(docType);
                    requirements.add(new DocumentRequirement(
                            docType,
                            true,
                            "MANDATORY",
                            null,
                            defaultLabelForType(docType)
                    ));
                }
            } else {
                seenTypes.add(docType);
                requirements.add(new DocumentRequirement(
                        docType,
                        !conditionalMarker,
                        conditionalMarker ? "CONDITIONAL" : "MANDATORY",
                        conditionalMarker ? "If applicable" : null,
                        defaultLabelForType(docType)
                ));
            }
        }
        return requirements;
    }

    public static String defaultLabelForType(String documentType) {
        if (documentType == null) return "Required Document";
        return switch (documentType) {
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
            default -> documentType;
        };
    }

    private static boolean containsDisabilityKeyword(String text) {
        if (text == null || text.isBlank()) return false;
        return Pattern.compile("(?i)\\b(disabilit|disabled|divyang|pwd|handicap|handicapped|blind|deaf|impairment)\\b|visually\\s+impaired|hearing\\s+impaired|locomotor|orthopedic")
                .matcher(text).find();
    }

    private static boolean containsRenewalKeyword(String text) {
        if (text == null || text.isBlank()) return false;
        return Pattern.compile("(?i)\\b(renewal|renew|renewing|continuation)\\b|2nd\\s+year|second\\s+year|3rd\\s+year|third\\s+year|4th\\s+year|fourth\\s+year|final\\s+year|subsequent\\s+year")
                .matcher(text).find();
    }

    private static boolean containsReservedCategoryKeyword(String text) {
        if (text == null || text.isBlank()) return false;
        return Pattern.compile("(?i)\\b(sc|st|obc|ews|bc|mbc|dalit|adivasi|tribal)\\b|scheduled\\s+caste|scheduled\\s+tribe|backward\\s+class|other\\s+backward")
                .matcher(text).find();
    }

    private static boolean containsGeneralCategoryKeyword(String text) {
        if (text == null || text.isBlank()) return false;
        return Pattern.compile("(?i)(?:\\b(general|open|unreserved|oc)\\b(?!\\s+support)\\s*(?:category|student|candidate|applicant)?|open\\s+category|general\\s+category|unreserved)")
                .matcher(text).find();
    }

    public static List<String> minimalRequiredDocuments(String rawDocuments) {
        return minimalRequiredDocumentTypes(rawDocuments);
    }

    public static List<String> minimalRequiredDocumentTypes(String rawDocuments) {
        if (rawDocuments == null || rawDocuments.isBlank()) {
            return List.of();
        }
        return Arrays.stream(rawDocuments.split("[;,\\r\\n]+"))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(BeneficiaryWorkflowController::cleanDocumentRequirement)
                .filter(java.util.Objects::nonNull)
                .map(BeneficiaryWorkflowController::supportedDocumentType)
                .filter(java.util.Objects::nonNull)
                .filter(documentType -> shouldKeepDocumentType(rawDocuments, documentType))
                .collect(Collectors.toCollection(LinkedHashSet::new))
                .stream()
                .toList();
    }

    public static String cleanDocumentRequirement(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.toLowerCase(Locale.ROOT);
        // Preserve farmer/land record phrasing even when it contains the word "details"
        if (normalized.contains("farmer") || normalized.contains("land") || normalized.contains("patta")
                || normalized.contains("adangal") || normalized.contains("chitta")) {
            return value;
        }
        // Preserve bank/passbook phrasing even when it contains the word "details"
        if (normalized.contains("bank") || normalized.contains("passbook")) {
            return value;
        }
        if (normalized.contains("institution") || normalized.contains("course") || normalized.contains("details")) {
            return null;
        }
        if (normalized.contains("not specified") || normalized.contains("document required")) {
            return null;
        }
        return value;
    }

    public static boolean shouldKeepDocumentType(String rawDocuments, String documentType) {
        String normalized = rawDocuments == null ? "" : rawDocuments.toLowerCase(Locale.ROOT);
        boolean isScholarshipContext = normalized.contains("scholarship") || normalized.contains("student") || normalized.contains("education");
        if ("PAN".equals(documentType) && isScholarshipContext) {
            return false;
        }
        if ("RESIDENCE_CERTIFICATE".equals(documentType) && isScholarshipContext && normalized.contains("aadhaar")) {
            return false;
        }
        return true;
    }

    public static String supportedDocumentType(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.toLowerCase(Locale.ROOT).trim()
                .replaceAll("[\\s\\-/\\.]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        if (normalized.contains("12th_mark") || normalized.contains("class_12") || normalized.contains("class_xii")
                || normalized.contains("senior_secondary_mark") || normalized.contains("higher_secondary_mark")
                || normalized.contains("intermediate_mark")) {
            return "MARKSHEET_12TH";
        }
        if (normalized.contains("previous_year_mark") || normalized.contains("previous_semester_mark")
                || normalized.contains("last_year_mark") || normalized.contains("renewal_mark")) {
            return "PREVIOUS_YEAR_MARKSHEET";
        }
        if (normalized.equals("aadhaar") || normalized.equals("aadhaar_card") || normalized.contains("aadhaar") || normalized.contains("aadhar")) return "AADHAAR";
        if (normalized.equals("passbook") || normalized.equals("bank_passbook") || normalized.contains("bank_passbook") || normalized.contains("bank_account")) return "BANK_PASSBOOK";
        if (normalized.contains("caste") || normalized.contains("community_certificate") || normalized.contains("category_certificate")) return "CASTE_CERTIFICATE";
        if (normalized.equals("income_certificate") || normalized.contains("income_certificate")) return "INCOME_CERTIFICATE";
        if (normalized.equals("bonafide_student_certificate") || normalized.equals("bonafide_certificate")
                || normalized.equals("student_certificate") || normalized.contains("bonafide")
                || normalized.contains("student_certificate") || normalized.contains("student_id")
                || normalized.contains("admission") || normalized.contains("enrollment")) return "STUDENT_CERTIFICATE";
        if (normalized.equals("residence_proof") || normalized.equals("residence_certificate") || normalized.equals("domicile_certificate") || normalized.contains("residence_certificate") || normalized.contains("domicile_certificate") || normalized.contains("residential_certificate")) return "RESIDENCE_CERTIFICATE";
        if (normalized.equals("pan") || normalized.equals("pan_card") || normalized.contains("pan_card")) return "PAN";
        if (normalized.equals("disability_certificate") || normalized.contains("disability")) return "DISABILITY_CERTIFICATE";
        if (normalized.equals("farmer_land_record") || normalized.equals("farmer_land_details") || normalized.equals("land_record")
                || normalized.contains("land_record") || normalized.contains("land_details")
                || normalized.contains("adangal") || normalized.contains("chitta") || normalized.contains("patta")
                || normalized.contains("land_possession") || normalized.contains("land_ownership") || normalized.equals("lpc")) {
            return "FARMER_LAND_RECORD";
        }
        return null;
    }

    private String writeIntent(WorkflowIntent intent) {
        try {
            return objectMapper.writeValueAsString(intent);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize the derived workflow intent.", exception);
        }
    }
}
