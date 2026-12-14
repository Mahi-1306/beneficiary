package com.example.beneficiary_system_v2.algorithm;

import com.example.beneficiary_system_v2.ai.BeneficiaryData;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileFusionService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileResponse;
import com.example.beneficiary_system_v2.document.DocumentClassification;
import com.example.beneficiary_system_v2.explainability.ExplainabilityService;
import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import com.example.beneficiary_system_v2.workflow.WorkflowScheme;
import com.example.beneficiary_system_v2.workflow.WorkflowSchemeRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class EligibilityRankingService {

    private static final Pattern INLINE_RULE = Pattern.compile("(?i)(state|gender|minAge|maxAge|maxIncome|occupation|documents)\\s*=\\s*([^;\\n]+)");
    private static final Pattern CATEGORY_RULE = Pattern.compile("(?i)(?:must|should|eligible|belong|category).*?(?:BC|MBC|DNC|SC|ST|General|Other Backward Class|Backward Class|Scheduled Caste|Scheduled Tribe|OBC|General category|BC\\/MBC\\/DNC|BC/MBC/DNC|BC, MBC or DNC|MBC, BC|DNC, BC|BC, MBC, DNC)[^;\\n]*");
    private static final List<DateTimeFormatter> DOB_FORMATS = List.of(
            DateTimeFormatter.ofPattern("d/M/uuuu"),
            DateTimeFormatter.ofPattern("d-M-uuuu")
    );
    private static final Set<String> SUPPORTED_DOCUMENT_TYPES = Set.of(
            "AADHAAR", "BANK_PASSBOOK", "CASTE_CERTIFICATE", "INCOME_CERTIFICATE",
            "STUDENT_CERTIFICATE", "RESIDENCE_CERTIFICATE", "PAN", "DISABILITY_CERTIFICATE",
            "MARKSHEET_12TH", "PREVIOUS_YEAR_MARKSHEET", "FARMER_LAND_RECORD"
    );

    private final BeneficiaryProfileFusionService beneficiaryProfileFusionService;
    private final WorkflowSchemeRepository workflowSchemeRepository;
    private final GovernmentSchemeRepository governmentSchemeRepository;
    private final ExplainabilityService explainabilityService;

    public EligibilityRankingService(
            BeneficiaryProfileFusionService beneficiaryProfileFusionService,
            WorkflowSchemeRepository workflowSchemeRepository,
            GovernmentSchemeRepository governmentSchemeRepository,
            ExplainabilityService explainabilityService
    ) {
        this.beneficiaryProfileFusionService = beneficiaryProfileFusionService;
        this.workflowSchemeRepository = workflowSchemeRepository;
        this.governmentSchemeRepository = governmentSchemeRepository;
        this.explainabilityService = explainabilityService;
    }

    public EligibilityEvaluationResponse evaluate(Long workflowId) {
        BeneficiaryProfileResponse profile = beneficiaryProfileFusionService.fuse(workflowId);

        // Policy gate: no criterion is read or evaluated when source documents conflict.
        if (profile.conflictDetected()) {
            return new EligibilityEvaluationResponse(
                    workflowId,
                    EligibilityStatus.MANUAL_REVIEW,
                    "Conflicting beneficiary data requires manual review.",
                    null,
                    List.of(),
                    List.of(),
                    true,
                    false,
                    profile.conflicts(),
                    explainabilityService.explain(EligibilityStatus.MANUAL_REVIEW, null, List.of(), profile.conflicts())
            );
        }

        GovernmentScheme scheme = selectedScheme(workflowId);
        SchemeCriteria criteria = parseCriteria(scheme);
        BeneficiaryData data = profile.beneficiaryData();

        List<String> mandatoryDocumentTypes = resolveMandatoryDocumentTypes(scheme, data);
        List<String> missingMandatoryDocs = findMissingMandatoryDocuments(data.availableDocuments(), mandatoryDocumentTypes);
        boolean documentMatched = missingMandatoryDocs.isEmpty();

        List<String> missingFields = missingFields(data, criteria, missingMandatoryDocs);

        boolean studentMatched = !criteria.studentRequired() || matchesStudent(data.student());
        boolean farmerMatched = !criteria.farmerRequired() || matchesFarmer(data.farmer());
        boolean categoryMatched = matchesCategory(data.category(), criteria.categoryRequirement());
        SchemeResults results = new SchemeResults(
                matchesState(data.state(), criteria.state()),
                matchesText(data.gender(), criteria.gender()),
                matchesAge(data.dateOfBirth(), criteria.minAge(), criteria.maxAge()),
                matchesIncome(data.annualIncome(), criteria.maxIncome()),
                matchesText(data.occupation(), criteria.occupation()),
                studentMatched,
                documentMatched,
                categoryMatched
        );

        List<EligibilityCriterion> criteriaList = criterionDetails(data, criteria, results, farmerMatched, mandatoryDocumentTypes, missingMandatoryDocs);

        Set<String> restrictedKeys = new LinkedHashSet<>();
        if (criteria.maxIncome() != null) restrictedKeys.add("income");
        if (criteria.studentRequired()) restrictedKeys.add("student");
        if (!mandatoryDocumentTypes.isEmpty()) restrictedKeys.add("documents");
        if (criteria.state() != null) restrictedKeys.add("state");
        if (criteria.gender() != null) restrictedKeys.add("gender");
        if (criteria.minAge() != null || criteria.maxAge() != null) restrictedKeys.add("age");
        if (criteria.categoryRequirement() != null && !criteria.categoryRequirement().isBlank()) restrictedKeys.add("category");
        if (criteria.farmerRequired()) restrictedKeys.add("farmer");
        if (criteria.occupation() != null && !criteria.occupation().isBlank()) restrictedKeys.add("occupation");

        if (!missingFields.isEmpty()) {
            String message;
            if (missingFields.contains("student") && results.incomeMatched() && documentMatched) {
                message = "Initial application requirements verified. Active college enrollment verification is pending / required for final scholarship eligibility.";
            } else if (missingFields.contains("documents")) {
                message = "One or more mandatory application documents are missing: " + formatAvailableDocuments(String.join(",", missingMandatoryDocs));
            } else {
                message = "Required beneficiary information is missing: " + String.join(", ", missingFields);
            }
            return new EligibilityEvaluationResponse(
                    workflowId,
                    EligibilityStatus.INSUFFICIENT_INFORMATION,
                    message,
                    results,
                    criteriaList,
                    missingFields,
                    false,
                    true,
                    List.of(),
                    explainabilityService.explain(EligibilityStatus.INSUFFICIENT_INFORMATION, results, missingFields, List.of(), restrictedKeys)
            );
        }

        boolean eligible = results.stateMatched() && results.genderMatched() && results.ageMatched()
                && results.incomeMatched() && results.occupationMatched() && results.studentMatched()
                && farmerMatched && results.documentMatched() && results.categoryMatched();
        EligibilityStatus finalStatus = eligible ? EligibilityStatus.ELIGIBLE : EligibilityStatus.INELIGIBLE;

        List<String> failureReasons = new ArrayList<>();
        if (!results.incomeMatched() && criteria.maxIncome() != null) {
            String actualIncomeStr = data.annualIncome() != null ? "₹" + formatMoney(data.annualIncome()) : "Not specified";
            failureReasons.add("Income exceeds limit: Your annual income is " + actualIncomeStr + ", but scheme maximum allowed is ₹" + formatMoney(criteria.maxIncome()));
        }
        if (!results.stateMatched() && criteria.state() != null) {
            failureReasons.add("State mismatch: Your state is '" + data.state() + "', but scheme is restricted to '" + criteria.state() + "'");
        }
        if (!results.categoryMatched() && criteria.categoryRequirement() != null && !criteria.categoryRequirement().isBlank()) {
            failureReasons.add("Category mismatch: Your category is '" + normalizeCategory(data.category()) + "', but scheme requires " + formatCategoryRequirement(criteria.categoryRequirement()));
        }
        if (!results.ageMatched() && (criteria.minAge() != null || criteria.maxAge() != null)) {
            failureReasons.add("Age mismatch: Your age is " + age(data.dateOfBirth()) + " years, but required age is " + formatAgeRequirement(criteria.minAge(), criteria.maxAge()));
        }
        if (!results.genderMatched() && criteria.gender() != null) {
            failureReasons.add("Gender mismatch: Your gender is '" + data.gender() + "', but scheme is restricted to '" + criteria.gender() + "'");
        }
        if (!results.studentMatched() && criteria.studentRequired()) {
            failureReasons.add("Student enrollment required: Scheme is for active students, but your profile does not indicate student status");
        }
        if (!farmerMatched && criteria.farmerRequired()) {
            failureReasons.add("Farmer status required: Scheme is for registered farmers or landholders");
        }
        if (!results.occupationMatched() && criteria.occupation() != null) {
            failureReasons.add("Occupation mismatch: Your occupation is '" + data.occupation() + "', but scheme requires '" + criteria.occupation() + "'");
        }

        String message;
        if (eligible) {
            message = "All applicable scheme criteria are satisfied.";
        } else if (!failureReasons.isEmpty()) {
            message = String.join(" | ", failureReasons);
        } else {
            message = "One or more scheme criteria are not satisfied.";
        }

        return new EligibilityEvaluationResponse(
                workflowId,
                finalStatus,
                message,
                results,
                criteriaList,
                List.of(),
                false,
                false,
                List.of(),
                explainabilityService.explain(finalStatus, results, List.of(), List.of(), restrictedKeys)
        );
    }

    private GovernmentScheme selectedScheme(Long workflowId) {
        WorkflowScheme workflowScheme = workflowSchemeRepository.findByWorkflowId(workflowId).stream()
                .filter(WorkflowScheme::isSelected)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "No scheme has been selected for workflow " + workflowId + "."
                ));
        return governmentSchemeRepository.findById(workflowScheme.getSchemeId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Selected scheme " + workflowScheme.getSchemeId() + " does not exist."
                ));
    }

    private SchemeCriteria parseCriteria(GovernmentScheme scheme) {
        String eligibility = scheme.getEligibility() == null ? "" : scheme.getEligibility();
        String normalized = eligibility.toLowerCase(Locale.ROOT);
        Map<String, String> inlineRules = inlineRules(eligibility);
        String state = inlineRules.get("state");
        if (isRestrictedState(state)) {
            state = state.trim();
        } else {
            state = null;
        }
        if (!inlineRules.containsKey("state") && isRestrictedState(scheme.getState())) {
            state = scheme.getState();
        }
        String gender = inlineRules.get("gender");
        if (gender == null && scheme.getGenderCriteria() != null && !"all".equalsIgnoreCase(scheme.getGenderCriteria())) {
            gender = scheme.getGenderCriteria();
        } else if (gender == null && normalized.contains("women")) {
            gender = "female";
        }
        List<String> documents = inlineRules.containsKey("documents")
                ? splitValues(inlineRules.get("documents"))
                : splitValues(scheme.getDocumentsRequired());
        Integer minAge = inlineRules.containsKey("minage") ? integer(inlineRules.get("minage")) : scheme.getAgeMin();
        Integer maxAge = inlineRules.containsKey("maxage") ? integer(inlineRules.get("maxage")) : scheme.getAgeMax();
        BigDecimal maxIncome = inlineRules.containsKey("maxincome")
                ? decimal(inlineRules.get("maxincome"))
                : (scheme.getIncomeMax() != null ? BigDecimal.valueOf(scheme.getIncomeMax()) : null);
        boolean incomeRequired = maxIncome != null;
        boolean studentRequired = normalized.contains("student") || (scheme.getBeneficiaryType() != null && scheme.getBeneficiaryType().toLowerCase().contains("student"));
        boolean farmerRequired = normalized.contains("farmer") || (scheme.getBeneficiaryType() != null && scheme.getBeneficiaryType().toLowerCase().contains("farmer"));
        String categoryRequirement = extractCategoryRequirement(eligibility, scheme.getEligibility());
        if (categoryRequirement == null && scheme.getCasteCriteria() != null && !scheme.getCasteCriteria().isBlank() && !"[]".equals(scheme.getCasteCriteria())) {
            categoryRequirement = scheme.getCasteCriteria();
        }
        return new SchemeCriteria(
                state,
                gender,
                minAge,
                maxAge,
                maxIncome,
                inlineRules.get("occupation"),
                documents,
                incomeRequired,
                studentRequired,
                farmerRequired,
                categoryRequirement
        );
    }

    private static List<String> missingFields(BeneficiaryData data, SchemeCriteria criteria, List<String> missingMandatoryDocs) {
        List<String> missing = new ArrayList<>();
        required(missing, "state", criteria.state() != null, data::state);
        required(missing, "gender", criteria.gender() != null, data::gender);
        required(missing, "dateOfBirth", criteria.minAge() != null || criteria.maxAge() != null, data::dateOfBirth);
        required(missing, "annualIncome", criteria.incomeRequired(), data::annualIncome);
        required(missing, "occupation", criteria.occupation() != null, data::occupation);
        required(missing, "student", criteria.studentRequired(), data::student);
        required(missing, "farmer", criteria.farmerRequired(), data::farmer);
        if (missingMandatoryDocs != null && !missingMandatoryDocs.isEmpty()) {
            missing.add("documents");
        }
        return missing;
    }

    public static List<String> resolveMandatoryDocumentTypes(GovernmentScheme scheme, BeneficiaryData data) {
        if (scheme == null) return List.of();

        boolean isPmUsp = (scheme.getId() != null && scheme.getId() == 3278)
                || (scheme.getSchemeName() != null && scheme.getSchemeName().toLowerCase(Locale.ROOT).contains("pm-usp"));

        if (isPmUsp) {
            List<String> mandatory = new ArrayList<>();
            mandatory.add("MARKSHEET_12TH");
            mandatory.add("INCOME_CERTIFICATE");
            if (data != null && isReservedCategory(data.category())) {
                mandatory.add("CASTE_CERTIFICATE");
            }
            return mandatory;
        }

        String rawDocs = scheme.getDocumentsRequired();
        if (rawDocs == null || rawDocs.isBlank()) {
            return List.of();
        }

        List<String> chunks = Arrays.stream(rawDocs.split("[;,\\r\\n]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();

        LinkedHashSet<String> mandatoryTypes = new LinkedHashSet<>();
        for (String chunk : chunks) {
            String lower = chunk.toLowerCase(Locale.ROOT);
            boolean isConditional = lower.contains("if applicable") || lower.contains("if any")
                    || lower.contains("wherever applicable") || lower.contains("optional");

            String docType = DocumentClassification.canonicalName(chunk);
            if (docType == null) continue;

            if ("CASTE_CERTIFICATE".equals(docType)) {
                boolean schemeRestrictedCaste = scheme.getCasteCriteria() != null && !scheme.getCasteCriteria().isBlank() && !"[]".equals(scheme.getCasteCriteria());
                boolean applicantReserved = data != null && isReservedCategory(data.category());
                if ((schemeRestrictedCaste || applicantReserved) && !isConditional) {
                    mandatoryTypes.add(docType);
                }
            } else if ("DISABILITY_CERTIFICATE".equals(docType)) {
                boolean schemeRequiresDisability = Boolean.TRUE.equals(scheme.getDisabilityRequired());
                if (schemeRequiresDisability && !isConditional) {
                    mandatoryTypes.add(docType);
                }
            } else if (!isConditional) {
                mandatoryTypes.add(docType);
            }
        }
        return new ArrayList<>(mandatoryTypes);
    }

    public static List<String> findMissingMandatoryDocuments(String availableDocuments, List<String> mandatoryDocumentTypes) {
        if (mandatoryDocumentTypes == null || mandatoryDocumentTypes.isEmpty()) {
            return List.of();
        }
        java.util.Set<String> availableCanonical = availableDocuments == null ? java.util.Set.of() :
                Arrays.stream(availableDocuments.split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .map(DocumentClassification::canonicalName)
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.toSet());

        return mandatoryDocumentTypes.stream()
                .filter(req -> !availableCanonical.contains(req))
                .toList();
    }

    public static boolean matchesDocuments(String availableDocuments, List<String> mandatoryDocumentTypes) {
        return findMissingMandatoryDocuments(availableDocuments, mandatoryDocumentTypes).isEmpty();
    }

    public static boolean isReservedCategory(String category) {
        if (category == null || category.isBlank()) return false;
        String upper = category.toUpperCase(Locale.ROOT);
        return upper.contains("SC") || upper.contains("ST") || upper.contains("OBC")
                || upper.contains("BC") || upper.contains("MBC") || upper.contains("DNC")
                || upper.contains("EWS") || upper.contains("SCHEDULED CASTE")
                || upper.contains("SCHEDULED TRIBE") || upper.contains("BACKWARD");
    }

    private static void required(List<String> missing, String field, boolean required, Supplier<?> value) {
        if (required && value.get() == null) {
            missing.add(field);
        }
    }

    private static boolean matchesState(String actual, String expected) {
        return expected == null || (actual != null && splitValues(expected).stream()
                .map(EligibilityRankingService::normalizeState)
                .anyMatch(value -> value.equals(normalizeState(actual))));
    }

    private static boolean matchesText(String actual, String expected) {
        return expected == null || (actual != null && actual.equalsIgnoreCase(expected));
    }

    private static boolean matchesAge(String dateOfBirth, Integer minAge, Integer maxAge) {
        if (minAge == null && maxAge == null) {
            return true;
        }
        LocalDate dob = parseDateOfBirth(dateOfBirth);
        if (dob == null) {
            return false;
        }
        int age = Period.between(dob, LocalDate.now()).getYears();
        return (minAge == null || age >= minAge) && (maxAge == null || age <= maxAge);
    }

    private static boolean matchesIncome(BigDecimal income, BigDecimal maximum) {
        return maximum == null || (income != null && income.compareTo(maximum) <= 0);
    }

    private static boolean matchesStudent(Boolean student) {
        return student != null && student;
    }

    private static boolean matchesFarmer(Boolean farmer) {
        return farmer != null && farmer;
    }

        private static boolean isRestrictedState(String state) {
        return state != null && !state.isBlank() && !state.equalsIgnoreCase("All India");
        }

        private static String formatMoney(BigDecimal amount) {
            if (amount == null) return "0";
            try {
                return java.text.NumberFormat.getIntegerInstance(new Locale("en", "IN")).format(amount.longValue());
            } catch (Exception e) {
                return amount.toPlainString();
            }
        }

        private static List<EligibilityCriterion> criterionDetails(
                BeneficiaryData data,
                SchemeCriteria criteria,
                SchemeResults results,
                boolean farmerMatched,
                List<String> mandatoryDocumentTypes,
                List<String> missingMandatoryDocs
        ) {
        String stateRequired = criteria.state() == null ? "All India / No restriction" : criteria.state();
        String stateExplanation = criteria.state() == null
            ? (data.state() != null && !data.state().isBlank()
                ? "Central scheme: No state restriction is specified. Open to eligible applicants from " + data.state() + " and all states."
                : "Central / All-India scheme. No state restriction is specified; open to eligible beneficiaries across India.")
            : (results.stateMatched()
                ? "State requirement satisfied (" + data.state() + ")."
                : "Your state ('" + data.state() + "') does not match required state '" + criteria.state() + "'.");
        String genderRequired = criteria.gender() == null ? "No restriction" : criteria.gender();
        String genderExplanation = criteria.gender() == null
            ? "No gender restriction is specified. Open to all genders."
            : (results.genderMatched()
                ? "Gender requirement satisfied."
                : "Your gender ('" + data.gender() + "') does not match required gender '" + criteria.gender() + "'.");
        String ageRequired = formatAgeRequirement(criteria.minAge(), criteria.maxAge());
        String ageExplanation = criteria.minAge() == null && criteria.maxAge() == null
            ? "No age restriction specified. Open to all age groups."
            : (results.ageMatched()
                ? "Age requirement satisfied (" + age(data.dateOfBirth()) + " years)."
                : "Your age (" + age(data.dateOfBirth()) + " years) does not satisfy the required age (" + ageRequired + ").");
        String incomeRequired = criteria.maxIncome() == null ? "No restriction" : ("Up to ₹" + formatMoney(criteria.maxIncome()));
        String incomeExplanation = criteria.maxIncome() == null
            ? "No maximum income restriction is specified."
            : (results.incomeMatched()
                ? "Your annual income (₹" + formatMoney(data.annualIncome()) + ") is within the allowed limit (Up to ₹" + formatMoney(criteria.maxIncome()) + ")."
                : "Your annual income (₹" + formatMoney(data.annualIncome()) + ") exceeds the maximum allowed limit of ₹" + formatMoney(criteria.maxIncome()) + " for this scheme.");
        String occupationRequired = criteria.occupation() == null ? "No restriction" : criteria.occupation();
        String occupationExplanation = criteria.occupation() == null
            ? "No occupation restriction is specified. Open to all students and applicants."
            : (results.occupationMatched()
                ? "Occupation requirement satisfied."
                : "Your occupation ('" + data.occupation() + "') does not match required occupation ('" + criteria.occupation() + "').");
        String studentRequired = criteria.studentRequired() ? "Student" : "No restriction";
        String studentActual;
        String studentExplanation;
        if (!criteria.studentRequired()) {
            studentActual = data.student() == null ? "Not provided" : (data.student() ? "Yes" : "No");
            studentExplanation = "No student requirement is specified.";
        } else if (results.studentMatched()) {
            studentActual = "Student – verified enrolled";
            studentExplanation = "Active student enrollment verified from submitted academic records.";
        } else if (data.availableDocuments() != null && data.availableDocuments().contains("MARKSHEET_12TH")) {
            studentActual = "Class 12 Marksheet submitted (College enrollment unverified)";
            studentExplanation = "Class 12 marksheet verified for qualifying academic score. Active college enrollment verification is pending / required (bonafide certificate or Level-1 INO verification).";
        } else {
            studentActual = "Not provided";
            studentExplanation = "Scheme requires active student enrollment.";
        }
        String farmerRequired = criteria.farmerRequired() ? "Farmer" : "No restriction";
        String farmerExplanation = criteria.farmerRequired()
            ? (farmerMatched ? "Farmer / landholder status verified." : "Scheme requires farmer or agricultural landholder status.")
            : "No farmer requirement is specified (not an agricultural scheme).";
        String categoryRequired = criteria.categoryRequirement() == null
            ? "No restriction" : formatCategoryRequirement(criteria.categoryRequirement());
        String categoryExplanation = criteria.categoryRequirement() == null
            ? "No category restriction is specified. Open to all categories (General / Reserved)."
            : (results.categoryMatched()
                ? "Category requirement satisfied (" + normalizeCategory(data.category()) + ")."
                : "This scheme is available only to beneficiaries in the listed categories (" + categoryRequired + ").");

        String actualIncomeDisplay = data.annualIncome() == null ? null : ("₹" + formatMoney(data.annualIncome()));
        String formattedDocuments = formatAvailableDocuments(data.availableDocuments());
        String documentsRequiredLabel;
        String documentsExplanation;
        if (mandatoryDocumentTypes == null || mandatoryDocumentTypes.isEmpty()) {
            documentsRequiredLabel = "No restriction";
            documentsExplanation = (data.availableDocuments() != null && !data.availableDocuments().isBlank())
                    ? "Uploaded application documents: " + formattedDocuments + "."
                    : "No specific mandatory documents required for initial evaluation.";
        } else if (results.documentMatched()) {
            documentsRequiredLabel = formatDocumentTypesList(mandatoryDocumentTypes);
            documentsExplanation = "Verified mandatory application documents submitted: " + formattedDocuments + ".";
        } else {
            documentsRequiredLabel = formatDocumentTypesList(mandatoryDocumentTypes);
            documentsExplanation = "Missing mandatory application documents: " + formatAvailableDocuments(String.join(",", missingMandatoryDocs)) + ".";
        }

        String stateActual = (data.state() != null && !data.state().isBlank()) ? data.state() : "Not provided";
        String genderActual = (data.gender() != null && !data.gender().isBlank()) ? data.gender() : "Not provided";
        String occActual = (data.occupation() != null && !data.occupation().isBlank()) ? data.occupation() : "Not provided";
        String farmerActual = data.farmer() == null ? "Not provided" : (data.farmer() ? "Yes" : "No");
        String catNormalized = normalizeCategory(data.category());
        String catActual = catNormalized != null ? catNormalized : "Not provided";

        return List.of(
            detail("State", stateActual, stateRequired, results.stateMatched(), stateExplanation),
            detail("Gender", genderActual, genderRequired, results.genderMatched(), genderExplanation),
            detail("Age", age(data.dateOfBirth()), ageRequired, results.ageMatched(), ageExplanation),
            detail("Annual income", actualIncomeDisplay, incomeRequired, results.incomeMatched(), incomeExplanation),
            detail("Occupation", occActual, occupationRequired, results.occupationMatched(), occupationExplanation),
            detail("Student", studentActual, studentRequired, results.studentMatched(), studentExplanation),
            detail("Farmer", farmerActual, farmerRequired, farmerMatched, farmerExplanation),
            detail("Category", catActual, categoryRequired, results.categoryMatched(), categoryExplanation),
            detail("Required documents", formattedDocuments, documentsRequiredLabel, results.documentMatched(),
                documentsExplanation)
        );
    }

    public static String formatDocumentTypesList(List<String> types) {
        if (types == null || types.isEmpty()) return "No restriction";
        return types.stream()
                .map(t -> switch (t) {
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
                    default -> t;
                })
                .collect(Collectors.joining(", "));
    }

    private static String formatAvailableDocuments(String rawDocs) {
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
                    default -> docType;
                })
                .collect(Collectors.joining(", "));
    }

        private static EligibilityCriterion detail(String criterion, String yourValue, String requiredValue,
                            boolean matched, String explanation) {
        return new EligibilityCriterion(criterion, yourValue == null || yourValue.isBlank() ? "Not specified" : yourValue,
            requiredValue, matched, explanation);
        }

        private static String formatAgeRequirement(Integer minAge, Integer maxAge) {
        if (minAge == null && maxAge == null) return "No restriction";
        if (minAge != null && maxAge != null) return minAge + "-" + maxAge + " years";
        if (minAge != null) return minAge + " years or above";
        return "Up to " + maxAge + " years";
        }

        private static String age(String dateOfBirth) {
            if (dateOfBirth == null || dateOfBirth.isBlank()) return null;
        LocalDate dob = parseDateOfBirth(dateOfBirth);
        return dob == null ? dateOfBirth : String.valueOf(Period.between(dob, LocalDate.now()).getYears());
        }

    private static boolean matchesCategory(String actualCategory, String requiredCategoryText) {
        if (requiredCategoryText == null || requiredCategoryText.isBlank()) {
            return true;
        }
        String normalizedActual = normalizeCategory(actualCategory);
        if (normalizedActual == null || normalizedActual.isBlank()) {
            return false;
        }
        return allowedCategoryValues(requiredCategoryText).stream().anyMatch(normalizedActual::equals);
    }

    private static String extractCategoryRequirement(String eligibility, String fallbackText) {
        String text = (eligibility == null || eligibility.isBlank()) ? fallbackText : eligibility;
        if (text == null || text.isBlank()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (containsCategoryToken(lower, "bc") && containsCategoryToken(lower, "mbc") && containsCategoryToken(lower, "dnc")) {
            return "BC, MBC or DNC";
        }
        if (lower.contains("bc") || lower.contains("mbc") || lower.contains("dnc") || lower.contains("scheduled caste") || lower.contains("scheduled tribe") || lower.contains("obc") || lower.contains("other backward class") || lower.contains("general category") || lower.contains("general")) {
            return text;
        }
        return null;
    }

    private static boolean containsCategoryToken(String text, String token) {
        return text.contains(token) && !text.contains("student") && !text.contains("state") && !text.contains("status");
    }

    private static List<String> allowedCategoryValues(String categoryText) {
        if (categoryText == null || categoryText.isBlank()) {
            return List.of();
        }
        String text = categoryText.toUpperCase(Locale.ROOT);
        List<String> values = new ArrayList<>();
        if (text.contains("BC") || text.contains("MBC") || text.contains("DNC")) {
            values.add("BC");
            values.add("MBC");
            values.add("DNC");
        }
        if (text.contains("SC") || text.contains("SCHEDULED CASTE")) {
            values.add("SC");
        }
        if (text.contains("ST") || text.contains("SCHEDULED TRIBE")) {
            values.add("ST");
        }
        if (text.contains("OBC") || text.contains("OTHER BACKWARD CLASS")) {
            values.add("OBC");
        }
        if (text.contains("GENERAL") || text.contains("GENERAL CATEGORY")) {
            values.add("GENERAL");
        }
        return values;
    }

    private static String formatCategoryRequirement(String categoryText) {
        if (categoryText == null || categoryText.isBlank()) {
            return "Not specified";
        }
        String text = categoryText.toUpperCase(Locale.ROOT);
        if (text.contains("BC") && text.contains("MBC") && text.contains("DNC")) {
            return "BC, MBC or DNC";
        }
        if (text.contains("SC") || text.contains("SCHEDULED CASTE")) {
            return "SC";
        }
        if (text.contains("ST") || text.contains("SCHEDULED TRIBE")) {
            return "ST";
        }
        if (text.contains("OBC") || text.contains("OTHER BACKWARD CLASS")) {
            return "OBC";
        }
        if (text.contains("GENERAL") || text.contains("GENERAL CATEGORY")) {
            return "General";
        }
        return categoryText.trim();
    }

    private static String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            return null;
        }
        String normalized = category.trim();
        if (normalized.equalsIgnoreCase("BC") || normalized.equalsIgnoreCase("Backward Class")) return "BC";
        if (normalized.equalsIgnoreCase("MBC")) return "MBC";
        if (normalized.equalsIgnoreCase("DNC")) return "DNC";
        if (normalized.equalsIgnoreCase("SC") || normalized.equalsIgnoreCase("Scheduled Caste")) return "SC";
        if (normalized.equalsIgnoreCase("ST") || normalized.equalsIgnoreCase("Scheduled Tribe")) return "ST";
        if (normalized.equalsIgnoreCase("OBC") || normalized.equalsIgnoreCase("Other Backward Class")) return "OBC";
        if (normalized.equalsIgnoreCase("General") || normalized.equalsIgnoreCase("General Category")) return "GENERAL";
        return normalized.toUpperCase(Locale.ROOT);
    }

    private static Map<String, String> inlineRules(String eligibility) {
        Matcher matcher = INLINE_RULE.matcher(eligibility);
        java.util.HashMap<String, String> rules = new java.util.HashMap<>();
        while (matcher.find()) {
            rules.put(matcher.group(1).toLowerCase(Locale.ROOT), matcher.group(2).trim());
        }
        return rules;
    }

    private static List<String> splitValues(String values) {
        if (values == null || values.isBlank()) {
            return List.of();
        }
        return Arrays.stream(values.split("[;,]"))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }

    private static String normalizeDocumentName(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.toLowerCase(Locale.ROOT)
                .trim()
                .replaceAll("[\\s\\-/]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        if (normalized.equals("aadhaar") || normalized.equals("aadhaar_card")) return "AADHAAR";
        if (normalized.equals("passbook") || normalized.equals("bank_passbook")) return "BANK_PASSBOOK";
        if (normalized.equals("community_caste_certificate") || normalized.equals("caste_certificate") || normalized.equals("community_certificate")) return "CASTE_CERTIFICATE";
        if (normalized.equals("income_certificate")) return "INCOME_CERTIFICATE";
        if (normalized.equals("bonafide_student_certificate") || normalized.equals("bonafide_certificate") || normalized.equals("student_certificate")) return "STUDENT_CERTIFICATE";
        if (normalized.equals("residence_proof") || normalized.equals("residence_certificate") || normalized.equals("domicile_certificate")) return "RESIDENCE_CERTIFICATE";
        if (normalized.equals("pan") || normalized.equals("pan_card")) return "PAN";

        String enumValue = normalized.toUpperCase(Locale.ROOT);
        return SUPPORTED_DOCUMENT_TYPES.contains(enumValue) ? enumValue : null;
    }

    private static String normalizeState(String value) {
        return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static Integer integer(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Integer.valueOf(value.trim());
    }

    private static BigDecimal decimal(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String digits = value.replaceAll("[^0-9.]", "");
        return digits.isEmpty() ? null : new BigDecimal(digits);
    }

    private static LocalDate parseDateOfBirth(String value) {
        for (DateTimeFormatter format : DOB_FORMATS) {
            try {
                return LocalDate.parse(value, format);
            } catch (DateTimeParseException ignored) {
                // Try the next supported deterministic date format.
            }
        }
        return null;
    }

    private record SchemeCriteria(
            String state,
            String gender,
            Integer minAge,
            Integer maxAge,
            BigDecimal maxIncome,
            String occupation,
            List<String> requiredDocuments,
            boolean incomeRequired,
            boolean studentRequired,
            boolean farmerRequired,
            String categoryRequirement
    ) {
    }
}
