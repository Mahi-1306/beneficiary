package com.example.beneficiary_system_v2.workflow;

import com.example.beneficiary_system_v2.ai.SemanticCandidate;
import com.example.beneficiary_system_v2.ai.SemanticRetrievalClient;
import com.example.beneficiary_system_v2.ai.SemanticRetrievalResponse;
import com.example.beneficiary_system_v2.ai.SemanticSearchOutcome;
import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class SchemeRecommendationService {

    private static final Logger log = LoggerFactory.getLogger(SchemeRecommendationService.class);
    private static final int MAX_RECOMMENDATIONS = 5;
    static final double DEFAULT_MIN_SEMANTIC_SIMILARITY = 0.30;
    private static final double LEXICAL_RESCUE_MIN_SIMILARITY = 0.20;
    private static final double MIN_SUBINTENT_ALIGNMENT = 0.45;

    private static final List<String> INDIAN_STATES = List.of(
            "Andaman and Nicobar Islands", "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar",
            "Chandigarh", "Chhattisgarh", "Dadra & Nagar Haveli and Daman & Diu", "Delhi", "Goa",
            "Gujarat", "Haryana", "Himachal Pradesh", "Jammu and Kashmir", "Jharkhand", "Karnataka",
            "Kerala", "Ladakh", "Lakshadweep", "Madhya Pradesh", "Maharashtra", "Manipur",
            "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Puducherry", "Punjab", "Rajasthan",
            "Sikkim", "Tamil Nadu", "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal"
    );

    private static final Set<String> NORTH_EAST_STATES = Set.of(
            "arunachal pradesh", "assam", "manipur", "meghalaya", "mizoram", "nagaland", "sikkim", "tripura"
    );

    private static final Set<String> MISSING_VALUE_MARKERS = Set.of(
            "", "unknown", "none", "null", "na", "n a", "not specified",
            "not specified in source record", "unspecified"
    );

    private static final Set<String> GENERIC_TERMS = Set.of(
            "support", "benefit", "benefits", "scheme", "schemes", "subsidy", "assistance",
            "aid", "government", "financial", "welfare", "service", "services", "program",
            "programme", "yojana", "mission"
    );

    private static final Set<String> STOP_WORDS = Set.of(
            "for", "in", "the", "a", "an", "and", "or", "to", "of", "my", "i", "am",
            "looking", "seeking", "need", "needing", "want", "help", "with", "please",
            "me", "is", "are", "by", "at", "on", "from", "into", "under", "about",
            "only", "less", "than", "above", "below", "per", "who", "whose", "their",
            "show", "given", "give", "pursue", "countries", "country"
    );

    private static final Set<String> SHORT_DOMAIN_TOKENS = Set.of("ug", "pg", "sc", "st");

    private static final Set<String> GENERIC_BENEFIT_WORDS = Set.of(
            "scholarship", "scholarships", "fellowship", "fellowships", "grant", "grants",
            "loan", "loans", "subsidy", "subsidies", "pension", "pensions", "insurance",
            "training", "stipend", "freeship", "compensation", "reimbursement", "waiver",
            "allowance", "credit", "coaching", "money", "fund", "funding", "help"
    );

    private static final Set<String> CONVERSATIONAL_MODIFIER_WORDS = Set.of(
            "heavy", "severe", "damaged", "destroyed", "lost", "failed", "poor", "unable",
            "trying", "started", "starting", "continue", "continuing", "completing", "completed",
            "studied", "studying", "living", "residing", "belonging", "facing", "suffering",
            "having", "due", "since", "during", "because", "recently", "currently", "previously",
            "also", "very", "much", "more", "many", "free", "full", "half", "monthly",
            "annual", "yearly", "household", "family", "year", "years", "age", "old",
            "rupees", "lakh", "lakhs", "inr", "income", "low", "open", "available", "indian",
            "india", "state", "citizen", "person", "people", "resident", "residents", "apply",
            "online", "eligible", "eligibility", "details", "information"
    );

    private static final List<String> INSTITUTION_OR_ORG_TITLE_MARKERS = List.of(
            "for host institutions", "to voluntary organisations", "to voluntary organizations",
            "grant in aid to organisations", "grant in aid to organizations",
            "grants to cultural organizations", "grants to cultural organisations",
            "assistance to ngo", "assistance to voluntary organisations",
            "for universities colleges", "for educational institutions",
            "for colleges and universities", "institutional grant",
            "seminar grant in aid", "research study seminar", "for autonomous bodies"
    );

    private static final List<String> INSTITUTION_OR_ORG_APPLICANT_PHRASES = List.of(
            "applicant must be a professional research", "applicant must be a professional",
            "applicant must be an institution", "applicant must be a research",
            "applicant must be a university", "applicant must be an organization",
            "applicant must be an organisation", "applicant must be a voluntary",
            "applicant must be a registered society", "applicant must be a registered ngo",
            "applicant should be a registered", "applicant organization", "applicant organisation",
            "applicant institution", "eligible institutions", "eligible organizations",
            "eligible organisations", "grants are provided to institutions",
            "grant in aid to institutions", "financial assistance to voluntary",
            "financial assistance to ngo", "registered under the societies registration act",
            "should be an official of the central government", "host institution must",
            "host institutions", "host indian institution", "indian host institution",
            "proposal should be submitted by the institution", "proposals invited from institutions"
    );

    private static final List<String> OFFICIAL_OR_EMPLOYEE_APPLICANT_PHRASES = List.of(
            "should be an official of the central government", "in service officers",
            "serving officers", "civil services", "all india services",
            "central government employee", "state government employee",
            "insured person under esic", "epf subscriber"
    );

    private static final Set<String> WELFARE_DOMAIN_ANCHOR_WORDS = Set.of(
            "student", "students", "education", "educational", "school", "college", "university", "universities",
            "ug", "pg", "phd", "doctoral", "masters", "bachelor", "diploma", "polytechnic", "higher", "study",
            "studies", "studying", "overseas", "abroad", "foreign", "international", "bank", "interest", "subvention",
            "farmer", "farmers", "farm", "farming", "crop", "crops", "agriculture", "agricultural", "cultivation",
            "paddy", "rain", "flood", "drought", "cyclone", "calamity", "weather", "soil", "seed", "seeds",
            "tractor", "machinery", "equipment", "implements", "harvester", "irrigation", "sprinkler",
            "health", "healthcare", "hospital", "hospitalization", "medical", "treatment", "surgery", "medicine",
            "disability", "disabled", "differently", "abled", "handicapped", "divyang",
            "senior", "elderly", "aged", "widow", "maternity", "pregnant", "pregnancy", "delivery", "lactating",
            "woman", "women", "female", "girl", "child",
            "business", "entrepreneur", "entrepreneurship", "startup", "enterprise", "msme", "employment",
            "job", "jobs", "unemployed", "skill", "apprenticeship", "vocational", "placement",
            "housing", "house", "home", "shelter", "lpg", "gas", "cylinder", "cooking"
    );

    private static final Set<String> HIGH_SPECIFICITY_SUBINTENTS = Set.of(
            "OVERSEAS_EDUCATION",
            "EDUCATION_LOAN",
            "AGRI_EQUIPMENT_SUBSIDY",
            "CROP_INSURANCE",
            "DISABILITY_PENSION",
            "MATERNITY_ASSISTANCE"
    );

    private static final Map<String, List<String>> DOMAIN_TERMS = Map.of(
            "STUDENT", List.of("student", "education", "scholarship", "college", "school", "university"),
            "FARMER", List.of("farmer", "agriculture", "crop", "cultivation", "soil", "irrigation"),
            "SENIOR_CITIZEN", List.of("senior citizen", "elderly", "pension", "old age"),
            "WOMAN", List.of("women", "woman", "female", "widow", "girl child", "maternity", "pregnant"),
            "GENERAL", List.of()
    );

    private static final List<String> OVERSEAS_TERMS = List.of(
            "overseas", "study abroad", "abroad", "foreign universities", "foreign university",
            "foreign institute", "foreign institution", "foreign institutions", "foreign countries",
            "foreign country", "foreign study", "foreign studies", "foreign training", "videsh"
    );

    private static final List<String> OVERSEAS_EXCLUSION_NEGATIONS = List.of(
            "studying abroad are not eligible", "study abroad are not eligible",
            "students studying abroad are not", "abroad are not eligible",
            "not eligible for studying abroad", "not eligible for overseas"
    );

    private static final List<String> INBOUND_FOREIGN_NATIONAL_PHRASES = List.of(
            "for foreign nationals", "foreign national seeking admission in india",
            "international students to study in india", "study in india programme",
            "foreign nationals for undertaking research"
    );

    private static final List<String> DOMESTIC_INDIA_RESTRICTIONS = List.of(
            "for studying in india", "studying in india", "anywhere in india",
            "institutions in india", "universities in india", "recognized institutions in india",
            "central government institution like iit", "central government institutions like iit"
    );

    private static final List<String> SERVING_OFFICER_FACULTY_PHRASES = List.of(
            "domestic funding of foreign training", "in service officers", "serving officers",
            "civil services", "all india services", "faculty members of aicte",
            "regular faculty", "college teachers vice chancellors",
            "indian administrative service", "state civil service", "group a officers",
            "knowledge skills of government officers"
    );

    private static final List<String> RETURN_TO_INDIA_PHRASES = List.of(
            "return to india from abroad", "want to return to india", "return to india",
            "re entry fellowship", "re-entry fellowship", "indian nationals who are working overseas",
            "scientific research positions in india", "research positions in india",
            "from outside india to take up", "host indian institution", "host indian institutions",
            "indian host institution", "indian host institutions", "scientist of indian origin",
            "scientists of indian diaspora", "persons of indian origin", "overseas citizen of india",
            "non resident indian nri", "should not be a phd or post doctoral fellow"
    );

    private static final List<String> PROFESSIONAL_RESEARCH_FELLOWSHIP_PHRASES = List.of(
            "hold a permanent position", "permanent position in any indian research",
            "permanent academic and research", "permanent scientific position",
            "postdoctoral researchers fresh phds", "brilliant indian scientists and engineers"
    );

    private static final List<String> CONFERENCE_TRAVEL_ONLY_PHRASES = List.of(
            "reimbursement of 100 of the registration fee", "travel grant scheme for",
            "presenting research paper"
    );

    private static final List<String> SCHOOL_PRE_MATRIC_PHRASES = List.of(
            "pre matric", "pre-matric", "class viii", "class ix", "class x", "class 10",
            "upto 12th", "up to 12th", "classes 6th to 12th", "higher secondary education in the best schools",
            "three year diploma polytechnic", "three-year diploma"
        );

    private final GovernmentSchemeRepository governmentSchemeRepository;
    private final WorkflowSchemeRepository workflowSchemeRepository;
    private final BeneficiaryWorkflowRepository beneficiaryWorkflowRepository;
    private final SemanticRetrievalClient semanticRetrievalClient;
    private final double minSemanticSimilarity;

    public SchemeRecommendationService(GovernmentSchemeRepository governmentSchemeRepository,
                                       WorkflowSchemeRepository workflowSchemeRepository,
                                       BeneficiaryWorkflowRepository beneficiaryWorkflowRepository) {
        this(governmentSchemeRepository, workflowSchemeRepository, beneficiaryWorkflowRepository,
                null, DEFAULT_MIN_SEMANTIC_SIMILARITY);
    }

    public SchemeRecommendationService(GovernmentSchemeRepository governmentSchemeRepository,
                                       WorkflowSchemeRepository workflowSchemeRepository,
                                       BeneficiaryWorkflowRepository beneficiaryWorkflowRepository,
                                       SemanticRetrievalClient semanticRetrievalClient) {
        this(governmentSchemeRepository, workflowSchemeRepository, beneficiaryWorkflowRepository,
                semanticRetrievalClient, DEFAULT_MIN_SEMANTIC_SIMILARITY);
    }

    @Autowired
    public SchemeRecommendationService(GovernmentSchemeRepository governmentSchemeRepository,
                                       WorkflowSchemeRepository workflowSchemeRepository,
                                       BeneficiaryWorkflowRepository beneficiaryWorkflowRepository,
                                       SemanticRetrievalClient semanticRetrievalClient,
                                       @Value("${app.ml.min-similarity:0.30}") double minSemanticSimilarity) {
        this.governmentSchemeRepository = governmentSchemeRepository;
        this.workflowSchemeRepository = workflowSchemeRepository;
        this.beneficiaryWorkflowRepository = beneficiaryWorkflowRepository;
        this.semanticRetrievalClient = semanticRetrievalClient;
        this.minSemanticSimilarity = Double.isFinite(minSemanticSimilarity)
                && minSemanticSimilarity >= 0.0 && minSemanticSimilarity <= 1.0
                ? minSemanticSimilarity
                : DEFAULT_MIN_SEMANTIC_SIMILARITY;
    }

    @Transactional
    public void recommendSchemes(BeneficiaryWorkflow workflow, WorkflowIntent intent) {
        long startNanos = System.nanoTime();
        String rawNeed = workflow != null ? workflow.getRawNeed() : null;
        String requestedState = resolveRequestedState(rawNeed, intent);

        if (isInsufficientQuery(rawNeed, intent)) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            log.info(
                    "[RECOMMENDATION] workflowId={} source=CONFIDENCE_GATE outcome=INSUFFICIENT_QUERY_INFO requestedState={} returned=0 latencyMs={}",
                    workflow != null ? workflow.getId() : null,
                    requestedState != null ? requestedState : "UNSPECIFIED",
                    elapsedMs
            );
            if (workflow != null) {
                workflow.setStatus(WorkflowStatus.SCHEMES_RECOMMENDED);
                workflow.setUpdatedAt(LocalDateTime.now());
                beneficiaryWorkflowRepository.save(workflow);
            }
            return;
        }

        List<GovernmentScheme> activeSchemes = governmentSchemeRepository.findByActiveTrue();
        Map<Long, GovernmentScheme> accessiblePoolById = new LinkedHashMap<>();
        Map<Long, JurisdictionStatus> jurisdictionById = new LinkedHashMap<>();

        Set<Long> tier0Ids = new LinkedHashSet<>();
        Set<Long> tier1UnknownIds = new LinkedHashSet<>();

        if (activeSchemes != null) {
            for (GovernmentScheme scheme : activeSchemes) {
                if (scheme == null || scheme.getId() == null || !isRecommendable(scheme)) {
                    continue;
                }
                JurisdictionStatus jur = classifyJurisdiction(requestedState, scheme.getState(), scheme.getLevel());
                if (jur == JurisdictionStatus.OUT_OF_STATE) {
                    continue;
                }
                if (hasIncompatibleConstraints(scheme, intent, requestedState)) {
                    continue;
                }
                accessiblePoolById.putIfAbsent(scheme.getId(), scheme);
                jurisdictionById.putIfAbsent(scheme.getId(), jur);
                if (jur.isAccessibleWithoutUncertainty()) {
                    tier0Ids.add(scheme.getId());
                } else {
                    tier1UnknownIds.add(scheme.getId());
                }
            }
        }

        SemanticSearchOutcome semanticOutcome;
        Map<Long, Double> semanticSimilarities = new LinkedHashMap<>();

        if (!tier0Ids.isEmpty()) {
            semanticOutcome = invokeSemanticPreFiltered(rawNeed, tier0Ids);
            semanticSimilarities.putAll(extractSemanticSimilarities(semanticOutcome));

            if (semanticOutcome.isSuccess() && !tier1UnknownIds.isEmpty()) {
                loadMissingCandidateSchemes(semanticSimilarities.keySet(), accessiblePoolById, jurisdictionById, intent, requestedState);
                long tier0Qualified = countQualifiedInPool(
                        tier0Ids, accessiblePoolById, jurisdictionById, intent, requestedState, rawNeed, semanticSimilarities, true);
                if (tier0Qualified < MAX_RECOMMENDATIONS) {
                    SemanticSearchOutcome tier1Outcome = invokeSemanticPreFiltered(rawNeed, tier1UnknownIds);
                    if (tier1Outcome.isSuccess()) {
                        extractSemanticSimilarities(tier1Outcome).forEach((id, sim) ->
                                semanticSimilarities.merge(id, sim, Math::max));
                    }
                }
            }
        } else {
            semanticOutcome = invokeSemanticPreFiltered(rawNeed, tier1UnknownIds);
            semanticSimilarities.putAll(extractSemanticSimilarities(semanticOutcome));
        }

        boolean semanticModeActive = semanticOutcome.isSuccess();

        if (!semanticSimilarities.isEmpty()) {
            loadMissingCandidateSchemes(semanticSimilarities.keySet(), accessiblePoolById, jurisdictionById, intent, requestedState);
        }

        List<ScoredCandidate> sortedCandidates = accessiblePoolById.values().stream()
                .filter(Objects::nonNull)
                .filter(this::isRecommendable)
                .map(scheme -> evaluateCandidate(
                        scheme,
                        jurisdictionById.getOrDefault(
                                scheme.getId(),
                                classifyJurisdiction(requestedState, scheme.getState(), scheme.getLevel())
                        ),
                        intent,
                        requestedState,
                        rawNeed,
                        semanticSimilarities.get(scheme.getId()),
                        semanticModeActive
                ))
                .filter(Objects::nonNull)
                .sorted(buildComparator(semanticModeActive, isHighSpecificitySubIntent(intent)))
                .toList();

        List<ScoredCandidate> rankedCandidates = deduplicateNearDuplicateCandidates(sortedCandidates).stream()
                .limit(MAX_RECOMMENDATIONS)
                .toList();

        for (ScoredCandidate candidate : rankedCandidates) {
            workflowSchemeRepository.save(WorkflowScheme.builder()
                    .workflowId(workflow.getId())
                    .schemeId(candidate.scheme().getId())
                    .recommended(true)
                    .selected(false)
                    .build());
        }

        long unknownCount = rankedCandidates.stream()
                .filter(c -> c.jurisdictionStatus() == JurisdictionStatus.UNKNOWN)
                .count();
        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        String rankingSource = semanticModeActive ? "HYBRID_SEMANTIC" : "LEXICAL_FALLBACK";
        String retrievalOutcome = determineRetrievalStatusFromCandidates(rankedCandidates, intent, rawNeed);

        log.info(
                "[RECOMMENDATION] workflowId={} source={} outcome={} subIntent={} applicantType={} semanticStatus={} requestedState={} accessiblePool={} returned={} unknownJurisdictionReturned={} latencyMs={}",
                workflow != null ? workflow.getId() : null,
                rankingSource,
                retrievalOutcome,
                intent != null ? intent.subIntent() : "GENERAL",
                resolveQueryApplicantType(intent),
                semanticOutcome.status(),
                requestedState != null ? requestedState : "UNSPECIFIED",
                accessiblePoolById.size(),
                rankedCandidates.size(),
                unknownCount,
                elapsedMs
        );

        if (workflow != null) {
            workflow.setStatus(WorkflowStatus.SCHEMES_RECOMMENDED);
            workflow.setUpdatedAt(LocalDateTime.now());
            beneficiaryWorkflowRepository.save(workflow);
        }
    }

    /**
     * Build structured explanations, primary/alternative separation, retrieval status,
     * and clarification prompts without modifying persisted schema or AIBERA eligibility logic.
     */
    public StructuredRecommendationDetails buildStructuredDetails(
            List<GovernmentScheme> recommendedSchemes,
            WorkflowIntent intent,
            String rawNeed
    ) {
        List<GovernmentScheme> safeList = recommendedSchemes == null ? List.of() : recommendedSchemes;
        List<RecommendationExplanation> explanations = buildExplanations(safeList, intent, rawNeed);
        Map<Long, RecommendationExplanation> expById = new LinkedHashMap<>();
        for (RecommendationExplanation exp : explanations) {
            expById.put(exp.schemeId(), exp);
        }

        List<GovernmentScheme> primarySchemes = new ArrayList<>();
        List<GovernmentScheme> alternativeSchemes = new ArrayList<>();
        for (GovernmentScheme scheme : safeList) {
            if (scheme == null || scheme.getId() == null) {
                continue;
            }
            RecommendationExplanation exp = expById.get(scheme.getId());
            if (exp != null && "ALTERNATIVE".equalsIgnoreCase(exp.recommendationTier())) {
                alternativeSchemes.add(scheme);
            } else {
                primarySchemes.add(scheme);
            }
        }

        String requestedState = resolveRequestedState(rawNeed, intent);
        String retrievalStatus;
        List<String> clarifications = List.of();
        if (safeList.isEmpty()) {
            if (isInsufficientQuery(rawNeed, intent)) {
                retrievalStatus = "INSUFFICIENT_QUERY_INFO";
                clarifications = buildClarificationQuestions(rawNeed, intent, requestedState, false);
            } else {
                retrievalStatus = "NO_RELEVANT_MATCH";
                clarifications = buildClarificationQuestions(rawNeed, intent, requestedState, true);
            }
        } else if (primarySchemes.isEmpty()) {
            retrievalStatus = "ALTERNATIVE_ONLY";
        } else {
            retrievalStatus = "STRONG_RELEVANT";
        }

        return new StructuredRecommendationDetails(
                retrievalStatus,
                explanations,
                primarySchemes,
                alternativeSchemes,
                clarifications
        );
    }

    /**
     * Build deterministic pre-eligibility explanations for recommended schemes
     * without implying statutory eligibility before AIBERA evaluation.
     */
    public List<RecommendationExplanation> buildExplanations(
            List<GovernmentScheme> recommendedSchemes,
            WorkflowIntent intent,
            String rawNeed
    ) {
        if (recommendedSchemes == null || recommendedSchemes.isEmpty()) {
            return List.of();
        }
        String requestedState = resolveRequestedState(rawNeed, intent);
        List<RecommendationExplanation> out = new ArrayList<>();
        for (GovernmentScheme scheme : recommendedSchemes) {
            if (scheme == null || scheme.getId() == null) {
                continue;
            }
            JurisdictionStatus jur = classifyJurisdiction(requestedState, scheme.getState(), scheme.getLevel());
            SubIntentAssessment sub = assessSubIntentAlignment(scheme, intent);
            TierClassification tierInfo = classifyRecommendationTier(scheme, intent);

            List<String> matched = new ArrayList<>();
            String applicantType = resolveQueryApplicantType(intent);
            if (!"GENERAL".equalsIgnoreCase(applicantType)) {
                matched.add("Applicant: " + applicantType.replace('_', ' '));
            }
            if (intent != null && !"GENERAL".equalsIgnoreCase(intent.subIntent())) {
                matched.add("Sub-intent: " + intent.subIntent().replace('_', ' ').toLowerCase(Locale.ROOT));
            }
            if (jur == JurisdictionStatus.IN_STATE_MATCH && requestedState != null) {
                matched.add("Home State Match: " + requestedState);
            } else if (jur == JurisdictionStatus.CENTRAL_ALL_INDIA) {
                matched.add(requestedState != null
                        ? "Central (All India) coverage for " + requestedState + " residents"
                        : "Central (All India) coverage");
            } else if (jur == JurisdictionStatus.UNKNOWN) {
                matched.add("Jurisdiction unverified (verify state applicability)");
            }
            if (sub.matchedSignal() != null && !sub.matchedSignal().isBlank()) {
                matched.add(sub.matchedSignal());
            }

            List<String> keyConditions = extractKeyConditions(scheme);
            List<String> unknowns = extractUnknownVerificationItems(scheme, intent, jur);

            String matchReason = buildMatchReason(scheme, intent, jur, sub, tierInfo);
            String officialUrl = resolveOfficialUrl(scheme);
            String verificationStatus = Boolean.TRUE.equals(scheme.getVerified())
                    ? "VERIFIED"
                    : "UNVERIFIED_SOURCE_RECORD";
            String availabilityStatus = (scheme.getAvailabilityStatus() != null && !scheme.getAvailabilityStatus().isBlank())
                    ? scheme.getAvailabilityStatus()
                    : (scheme.getStatus() != null && !scheme.getStatus().isBlank() ? scheme.getStatus() : "UNVERIFIED_AVAILABILITY");
            if (!Boolean.TRUE.equals(scheme.getVerified())) {
                unknowns.add("Source record unverified against latest official portal notification; confirm before applying");
            }
            if ("SUBJECT_TO_NOTIFICATION".equalsIgnoreCase(availabilityStatus)) {
                unknowns.add("Current application window is subject to official department notification");
            }

            out.add(new RecommendationExplanation(
                    scheme.getId(),
                    matchReason,
                    matched,
                    keyConditions,
                    unknowns,
                    officialUrl,
                    jur.name(),
                    verificationStatus,
                    availabilityStatus,
                    tierInfo.tier(),
                    tierInfo.label()
            ));
        }
        return out;
    }

    /**
     * Explicit four-state jurisdiction classification:
     * IN_STATE_MATCH (Tier 0), CENTRAL_ALL_INDIA (Tier 0), UNKNOWN (Tier 1), OUT_OF_STATE (Tier 2).
     * Never infers nationwide coverage solely from missing scheme state, and never maps missing
     * scheme state or unknown citizen state to OUT_OF_STATE.
     */
    public JurisdictionStatus classifyJurisdiction(String requestedState, String schemeState, String schemeLevel) {
        String normalizedSchemeState = normalizeStateValue(schemeState);
        String normalizedSchemeLevel = normalizeStateValue(schemeLevel);
        String normalizedRequestedState = normalizeStateValue(requestedState);

        if ("all india".equals(normalizedSchemeState) || "central".equals(normalizedSchemeState)) {
            return JurisdictionStatus.CENTRAL_ALL_INDIA;
        }
        if ("central".equals(normalizedSchemeLevel) && isMissingValue(normalizedSchemeState)) {
            return JurisdictionStatus.CENTRAL_ALL_INDIA;
        }
        if (isMissingValue(normalizedSchemeState)) {
            return JurisdictionStatus.UNKNOWN;
        }
        if (isMissingValue(normalizedRequestedState)) {
            return JurisdictionStatus.UNKNOWN;
        }
        if (normalizedSchemeState.equals(normalizedRequestedState)) {
            return JurisdictionStatus.IN_STATE_MATCH;
        }
        return JurisdictionStatus.OUT_OF_STATE;
    }

    private long countQualifiedInPool(Set<Long> poolIds,
                                      Map<Long, GovernmentScheme> accessiblePoolById,
                                      Map<Long, JurisdictionStatus> jurisdictionById,
                                      WorkflowIntent intent,
                                      String requestedState,
                                      String rawNeed,
                                      Map<Long, Double> semanticSimilarities,
                                      boolean semanticModeActive) {
        return poolIds.stream()
                .map(accessiblePoolById::get)
                .filter(Objects::nonNull)
                .filter(this::isRecommendable)
                .map(scheme -> evaluateCandidate(
                        scheme,
                        jurisdictionById.get(scheme.getId()),
                        intent,
                        requestedState,
                        rawNeed,
                        semanticSimilarities.get(scheme.getId()),
                        semanticModeActive
                ))
                .filter(Objects::nonNull)
                .count();
    }

    private SemanticSearchOutcome invokeSemanticPreFiltered(String rawNeed, Set<Long> accessibleSchemeIds) {
        if (semanticRetrievalClient == null || !semanticRetrievalClient.isEnabled()) {
            return SemanticSearchOutcome.disabled();
        }
        if (rawNeed == null || rawNeed.isBlank()) {
            return SemanticSearchOutcome.success(new SemanticRetrievalResponse(List.of(), 0));
        }
        if (accessibleSchemeIds == null || accessibleSchemeIds.isEmpty()) {
            return SemanticSearchOutcome.success(new SemanticRetrievalResponse(List.of(), 0));
        }
        try {
            SemanticSearchOutcome outcome = semanticRetrievalClient.search(rawNeed, accessibleSchemeIds);
            return outcome != null ? outcome : SemanticSearchOutcome.failure("Null outcome from SemanticRetrievalClient");
        } catch (Exception ex) {
            log.warn("Semantic retrieval failed unexpectedly ({}); falling back to lexical-only recommendations.",
                    ex.getMessage());
            return SemanticSearchOutcome.failure(ex.getMessage());
        }
    }

    private Map<Long, Double> extractSemanticSimilarities(SemanticSearchOutcome outcome) {
        if (outcome == null || !outcome.isSuccess() || outcome.response() == null
                || outcome.response().results() == null || outcome.response().results().isEmpty()) {
            return Map.of();
        }
        Map<Long, Double> similarities = new LinkedHashMap<>();
        for (SemanticCandidate candidate : outcome.response().results()) {
            if (candidate != null && candidate.schemeId() != null && candidate.schemeId() > 0
                    && Double.isFinite(candidate.semanticSimilarity())) {
                similarities.merge(candidate.schemeId(), candidate.semanticSimilarity(), Math::max);
            }
        }
        return similarities;
    }

    private void loadMissingCandidateSchemes(Set<Long> semanticIds,
                                             Map<Long, GovernmentScheme> accessiblePoolById,
                                             Map<Long, JurisdictionStatus> jurisdictionById,
                                             WorkflowIntent intent,
                                             String requestedState) {
        List<Long> missingIds = semanticIds.stream()
                .filter(Objects::nonNull)
                .filter(id -> !accessiblePoolById.containsKey(id))
                .toList();
        if (missingIds.isEmpty()) {
            return;
        }
        for (GovernmentScheme scheme : governmentSchemeRepository.findAllById(missingIds)) {
            if (scheme == null || scheme.getId() == null || !isRecommendable(scheme)) {
                continue;
            }
            JurisdictionStatus jur = classifyJurisdiction(requestedState, scheme.getState(), scheme.getLevel());
            if (jur == JurisdictionStatus.OUT_OF_STATE) {
                continue;
            }
            if (hasIncompatibleConstraints(scheme, intent, requestedState)) {
                continue;
            }
            accessiblePoolById.putIfAbsent(scheme.getId(), scheme);
            jurisdictionById.putIfAbsent(scheme.getId(), jur);
        }
    }

    private ScoredCandidate evaluateCandidate(GovernmentScheme scheme,
                                            JurisdictionStatus jurisdictionStatus,
                                            WorkflowIntent intent,
                                            String requestedState,
                                            String rawNeed,
                                            Double semanticSimilarity,
                                            boolean semanticModeActive) {
        if (jurisdictionStatus == null || jurisdictionStatus == JurisdictionStatus.OUT_OF_STATE) {
            return null;
        }
        if (hasIncompatibleConstraints(scheme, intent, requestedState)) {
            return null;
        }

        SubIntentAssessment sub = assessSubIntentAlignment(scheme, intent);
        boolean strictSubIntent = isHighSpecificitySubIntent(intent);
        if (strictSubIntent && sub.alignment() < MIN_SUBINTENT_ALIGNMENT) {
            return null;
        }

        LexicalAssessment lex = assessLexicalRelevance(scheme, intent, requestedState, rawNeed);
        boolean validSemanticSim = semanticSimilarity != null && Double.isFinite(semanticSimilarity);
        double sim = validSemanticSim ? Math.max(0.0, Math.min(1.0, semanticSimilarity)) : 0.0;

        if (!passesSubjectCoverageGate(scheme, intent, requestedState, rawNeed, sub, validSemanticSim ? sim : null, semanticModeActive)) {
            return null;
        }

        TierClassification tierInfo = classifyRecommendationTier(scheme, intent);
        int tierRank = "ALTERNATIVE".equals(tierInfo.tier()) ? 1 : 0;

        double normLex = Math.min(1.0, Math.max(0.0, lex.score() / 450.0));

        if (semanticModeActive) {
            boolean passesSemanticFloor = validSemanticSim && semanticSimilarity >= minSemanticSimilarity;
            boolean passesLowSimLexicalRescue = validSemanticSim
                    && semanticSimilarity >= LEXICAL_RESCUE_MIN_SIMILARITY
                    && lex.strongSignalCount() >= 2;
            boolean passesUncachedStrongLexical = !validSemanticSim
                    && (lex.strongSignalCount() >= 2 || (strictSubIntent && sub.alignment() >= 0.70));

            if (!passesSemanticFloor && !passesLowSimLexicalRescue && !passesUncachedStrongLexical) {
                return null;
            }

            double composite = strictSubIntent
                    ? (0.45 * sim + 0.40 * sub.alignment() + 0.15 * normLex)
                    : (0.75 * sim + 0.25 * normLex);

            return new ScoredCandidate(
                    scheme,
                    jurisdictionStatus,
                    tierRank,
                    lex.score(),
                    validSemanticSim ? semanticSimilarity : null,
                    sub.alignment(),
                    composite
            );
        }

        if (lex.score() <= 0 || !lex.hasMeaningfulWordMatch()) {
            return null;
        }
        double lexicalComposite = strictSubIntent
                ? (0.60 * sub.alignment() + 0.40 * normLex)
                : normLex;
        return new ScoredCandidate(
                scheme,
                jurisdictionStatus,
                tierRank,
                lex.score(),
                null,
                sub.alignment(),
                lexicalComposite
        );
    }

    private Comparator<ScoredCandidate> buildComparator(boolean semanticModeActive, boolean strictSubIntent) {
        return (left, right) -> {
            int tierComparison = Integer.compare(left.jurisdictionStatus().tier(), right.jurisdictionStatus().tier());
            if (tierComparison != 0) {
                return tierComparison;
            }

            int recommendationTierComparison = Integer.compare(left.recommendationTierRank(), right.recommendationTierRank());
            if (recommendationTierComparison != 0) {
                return recommendationTierComparison;
            }

            if (semanticModeActive) {
                boolean leftHasSem = left.semanticSimilarity() != null;
                boolean rightHasSem = right.semanticSimilarity() != null;
                if (leftHasSem != rightHasSem) {
                    return leftHasSem ? -1 : 1;
                }
                if (strictSubIntent) {
                    int comp = Double.compare(right.compositeScore(), left.compositeScore());
                    if (comp != 0) {
                        return comp;
                    }
                    int subComp = Double.compare(right.subIntentAlignment(), left.subIntentAlignment());
                    if (subComp != 0) {
                        return subComp;
                    }
                }
                if (leftHasSem) {
                    int semanticComparison = Double.compare(right.semanticSimilarity(), left.semanticSimilarity());
                    if (semanticComparison != 0) {
                        return semanticComparison;
                    }
                }
            } else if (strictSubIntent) {
                int comp = Double.compare(right.compositeScore(), left.compositeScore());
                if (comp != 0) {
                    return comp;
                }
            }

            int lexicalComparison = Integer.compare(right.lexicalScore(), left.lexicalScore());
            if (lexicalComparison != 0) {
                return lexicalComparison;
            }

            int exactStateTieBreak = Integer.compare(left.jurisdictionStatus().ordinal(), right.jurisdictionStatus().ordinal());
            if (exactStateTieBreak != 0) {
                return exactStateTieBreak;
            }

            return Long.compare(left.scheme().getId(), right.scheme().getId());
        };
    }

    private boolean isHighSpecificitySubIntent(WorkflowIntent intent) {
        return intent != null && intent.subIntent() != null
                && HIGH_SPECIFICITY_SUBINTENTS.contains(intent.subIntent().toUpperCase(Locale.ROOT));
    }

    /**
     * Generalizable constraint filter excluding only candidates with reliable conflicting
     * metadata (domain, regional Central sub-restriction, inbound vs outbound overseas direction,
     * pre-matric school vs higher study, serving-officer restrictions, sub-intent incompatibility,
     * or explicitly disjoint user-stated community category). Never fabricates missing restrictions.
     */
    boolean hasIncompatibleConstraints(GovernmentScheme scheme, WorkflowIntent intent, String requestedState) {
        if (scheme == null) {
            return true;
        }
        String text = searchableText(scheme);

        // Regional domicile constraint inside Central ("All India") schemes (e.g., NER / North Eastern Region)
        if (requestedState != null && !NORTH_EAST_STATES.contains(normalizeStateValue(requestedState))) {
            boolean nerRestricted = containsAnyWholeTerm(text, List.of(
                    "north eastern region", "north east region", "states of north eastern",
                    "students of n e r", "ner students", "domicile of north east"
            ));
            if (nerRestricted) {
                return true;
            }
        }

        if (hasIntentDomainMismatch(scheme, intent)) {
            return true;
        }

        if (isApplicantTypeIncompatible(scheme, intent)) {
            return true;
        }

        if (intent == null) {
            return false;
        }

        // Explicit negative constraint filtering
        if (intent.negativeConstraints().contains("exclude_loan_only")
                && containsAnyWholeTerm(text, List.of("education loan", "educational loan", "study loan", "interest subsidy"))
                && !containsAnyWholeTerm(normalizeForTokens(scheme.getSchemeName()), List.of("scholarship", "fellowship", "freeship"))) {
            return true;
        }
        if (intent.negativeConstraints().contains("disability_only_restriction")
                && Boolean.TRUE.equals(scheme.getDisabilityRequired())) {
            return true;
        }

        // Only filter by community if user EXPLICITLY declared one AND scheme has non-empty structured casteCriteria
        String explicitUserCat = intent.beneficiaryCategory();
        if (explicitUserCat != null && !"UNSPECIFIED".equalsIgnoreCase(explicitUserCat)
                && scheme.getCasteCriteria() != null && !scheme.getCasteCriteria().isBlank()
                && !"[]".equals(scheme.getCasteCriteria().trim())) {
            String casteNorm = normalizeForTokens(scheme.getCasteCriteria());
            if (!casteNorm.isBlank() && !containsWholeTerm(casteNorm, explicitUserCat)
                    && !containsWholeTerm(casteNorm, "all")) {
                return true;
            }
        }

        String subIntent = intent.subIntent() != null ? intent.subIntent().toUpperCase(Locale.ROOT) : "GENERAL";
        String sanitizedOverseasText = stripFalseOverseasMarkers(text);
        if ("OVERSEAS_EDUCATION".equals(subIntent)) {
            if (containsAnyWholeTerm(text, INBOUND_FOREIGN_NATIONAL_PHRASES)) {
                return true;
            }
            if (containsAnyWholeTerm(text, RETURN_TO_INDIA_PHRASES)) {
                return true;
            }
            if (containsAnyWholeTerm(text, OVERSEAS_EXCLUSION_NEGATIONS)) {
                return true;
            }
            if (containsAnyWholeTerm(text, SERVING_OFFICER_FACULTY_PHRASES)) {
                return true;
            }
            boolean isResearchOrPostdocQuery = containsAnyWholeTerm(normalizeForTokens(
                    (intent.educationLevel() != null ? intent.educationLevel() : "") + " " + String.join(" ", intent.keywords())),
                    List.of("postdoc", "post doctoral", "postdoctoral", "faculty", "scientist", "researcher"));
            if (!isResearchOrPostdocQuery && containsAnyWholeTerm(text, PROFESSIONAL_RESEARCH_FELLOWSHIP_PHRASES)) {
                return true;
            }
            if (!containsAnyWholeTerm(normalizeForTokens(String.join(" ", intent.keywords())), List.of("conference", "travel grant"))
                    && containsAnyWholeTerm(text, CONFERENCE_TRAVEL_ONLY_PHRASES)) {
                return true;
            }
            boolean hasOverseasCue = containsAnyWholeTerm(sanitizedOverseasText, OVERSEAS_TERMS);
            if (!hasOverseasCue && containsAnyWholeTerm(text, DOMESTIC_INDIA_RESTRICTIONS)) {
                return true;
            }
            if (!hasOverseasCue && containsAnyWholeTerm(text, SCHOOL_PRE_MATRIC_PHRASES)) {
                return true;
            }
        } else if ("EDUCATION_LOAN".equals(subIntent)) {
            if (containsAnyWholeTerm(text, INBOUND_FOREIGN_NATIONAL_PHRASES)) {
                return true;
            }
            if (!containsAnyWholeTerm(text, List.of("loan", "loans", "credit", "interest subsidy"))
                    && containsAnyWholeTerm(text, List.of("scholarship", "fellowship", "stipend"))) {
                return true;
            }
        } else if ("CROP_INSURANCE".equals(subIntent)) {
            boolean hasInsurance = containsAnyWholeTerm(text, List.of("crop insurance", "insurance", "pmfby", "fasal bima", "calamity", "crop loss"));
            boolean machineryOnly = containsAnyWholeTerm(text, List.of("tractor", "power tiller", "farm machinery", "agricultural machinery", "implements"));
            if (machineryOnly && !hasInsurance) {
                return true;
            }
        } else if ("AGRI_EQUIPMENT_SUBSIDY".equals(subIntent)) {
            boolean hasEquip = containsAnyWholeTerm(text, List.of("tractor", "machinery", "equipment", "implements", "harvester", "pump", "sprayer", "drip", "sprinkler", "mechanization"));
            boolean insuranceOnly = containsAnyWholeTerm(text, List.of("crop insurance", "fasal bima", "pmfby"));
            if (insuranceOnly && !hasEquip) {
                return true;
            }
        } else if ("DISABILITY_PENSION".equals(subIntent)) {
            boolean hasDisability = containsAnyWholeTerm(text, List.of("disability", "disabled", "differently abled", "divyang", "handicapped"));
            boolean oldAgeOnly = containsAnyWholeTerm(text, List.of("old age pension", "senior citizen", "60 years and above"));
            if (oldAgeOnly && !hasDisability) {
                return true;
            }
        } else if ("OLD_AGE_PENSION".equals(subIntent) && (intent.negativeConstraints().contains("disability_only_pension"))) {
            boolean hasOldAge = containsAnyWholeTerm(text, List.of("old age", "senior citizen", "elderly", "60 years"));
            boolean disabilityOnly = containsAnyWholeTerm(text, List.of("disability pension", "differently abled", "intellectually disabled", "disability certificate"));
            if (disabilityOnly && !hasOldAge) {
                return true;
            }
        } else if ("HEALTH_INSURANCE".equals(subIntent) || "HEALTH_TREATMENT".equals(subIntent)) {
            boolean hasGeneralHealth = containsAnyWholeTerm(text, List.of("hospital", "hospitalization", "health insurance", "cashless treatment", "surgery", "critical illness"));
            boolean maternityOnly = containsAnyWholeTerm(text, List.of("maternity", "pregnant women", "lactating mothers", "janani suraksha", "matru vandana"));
            if (maternityOnly && !hasGeneralHealth) {
                return true;
            }
        }

        return false;
    }

    SubIntentAssessment assessSubIntentAlignment(GovernmentScheme scheme, WorkflowIntent intent) {
        if (intent == null || intent.subIntent() == null || "GENERAL".equalsIgnoreCase(intent.subIntent())) {
            return new SubIntentAssessment(0.0, null);
        }
        String subIntent = intent.subIntent().toUpperCase(Locale.ROOT);
        String name = normalizeForTokens(scheme.getSchemeName());
        String desc = normalizeForTokens(scheme.getDescription());
        String elig = normalizeForTokens(scheme.getEligibility());
        String ben = normalizeForTokens(scheme.getBenefits());
        String allText = Stream.of(name, desc, elig, ben, normalizeForTokens(scheme.getKeywords()))
                .filter(s -> !s.isBlank())
                .reduce("", (a, b) -> a.isBlank() ? b : a + " " + b);

        switch (subIntent) {
            case "OVERSEAS_EDUCATION" -> {
                String cleanOverseasAll = stripFalseOverseasMarkers(allText);
                boolean hasOverseas = containsAnyWholeTerm(cleanOverseasAll, OVERSEAS_TERMS)
                        && !containsAnyWholeTerm(allText, OVERSEAS_EXCLUSION_NEGATIONS)
                        && !containsAnyWholeTerm(allText, RETURN_TO_INDIA_PHRASES);
                if (!hasOverseas) {
                    return new SubIntentAssessment(0.0, null);
                }
                boolean isInterestSubsidy = containsAnyWholeTerm(name, List.of("interest subsidy"))
                        || containsAnyWholeTerm(desc, List.of("interest subsidy on educational loan", "interest subsidy on education loan", "interest payable for the period of the moratorium", "overseas education loans"));
                boolean isPureLoan = !isInterestSubsidy
                        && !containsAnyWholeTerm(name, List.of("scholarship", "fellowship"))
                        && containsAnyWholeTerm(name, List.of("education loan", "educational loan", "loan based", "study loan", "loan for foreign", "loans to"));
                boolean isDoctoralVisitingIndiaRegistered = containsAnyWholeTerm(name, List.of("visiting doctoral"))
                        || containsAnyWholeTerm(elig, List.of("registered for a full time ph d degree in any of the recognized institutions universities in india", "registered for a full time ph d"));
                boolean isCoachingPrep = containsAnyWholeTerm(name, List.of("coaching assistance", "ielts", "toefl"));
                boolean isExplicitOverseasScholarship = containsAnyWholeTerm(name, List.of("national overseas scholarship", "overseas higher education scholarship", "overseas scholarship", "foreign study scholarship", "international scholarship", "study abroad", "videsh siksha"))
                        || (!isInterestSubsidy && !isPureLoan && !isDoctoralVisitingIndiaRegistered && !isCoachingPrep
                        && containsAnyWholeTerm(name + " " + desc, List.of("overseas", "abroad", "foreign universities", "foreign university", "foreign institutes", "foreign institutions"))
                        && containsAnyWholeTerm(allText, List.of("scholarship", "fellowship", "tuition", "living expenses")));

                if (isExplicitOverseasScholarship) {
                    return new SubIntentAssessment(1.0, "Direct overseas higher-education scholarship");
                }
                if (isInterestSubsidy) {
                    double score = "EDUCATION_LOAN".equalsIgnoreCase(intent.benefitType()) ? 1.0 : 0.78;
                    return new SubIntentAssessment(score, "Interest subsidy on overseas education loan (not a tuition grant)");
                }
                if (isPureLoan) {
                    double score = "EDUCATION_LOAN".equalsIgnoreCase(intent.benefitType()) ? 1.0 : 0.35;
                    return new SubIntentAssessment(score, "Repayable education loan supporting overseas study");
                }
                if (isDoctoralVisitingIndiaRegistered) {
                    return new SubIntentAssessment(0.55, "Doctoral visiting research abroad (requires Indian Ph.D. enrollment)");
                }
                if (isCoachingPrep) {
                    return new SubIntentAssessment(0.50, "Pre-departure exam preparation assistance");
                }
                return new SubIntentAssessment(0.60, "Supports international / overseas academic study");
            }
            case "EDUCATION_LOAN" -> {
                if (containsAnyWholeTerm(allText, List.of("education loan", "educational loan", "study loan", "interest subsidy"))) {
                    return new SubIntentAssessment(1.0, "Matches education loan / interest subsidy");
                }
                return new SubIntentAssessment(0.0, null);
            }
            case "AGRI_EQUIPMENT_SUBSIDY" -> {
                if (containsAnyWholeTerm(allText, List.of("tractor", "machinery", "equipment", "implements", "harvester", "pump", "drip irrigation", "sprinkler"))) {
                    return new SubIntentAssessment(1.0, "Matches agricultural machinery / equipment subsidy");
                }
                return new SubIntentAssessment(0.0, null);
            }
            case "CROP_INSURANCE" -> {
                if (containsAnyWholeTerm(allText, List.of("crop insurance", "fasal bima", "pmfby", "crop loss", "natural calamity"))) {
                    return new SubIntentAssessment(1.0, "Matches crop insurance / calamity relief");
                }
                return new SubIntentAssessment(0.0, null);
            }
            case "DISABILITY_PENSION" -> {
                boolean hasDis = containsAnyWholeTerm(allText, List.of("disability", "differently abled", "disabled", "divyang"));
                boolean hasPen = containsAnyWholeTerm(allText, List.of("pension", "maintenance allowance", "monthly assistance"));
                if (hasDis && hasPen) {
                    return new SubIntentAssessment(1.0, "Matches disability pension / allowance");
                }
                if (hasDis) {
                    return new SubIntentAssessment(0.65, "Matches disability welfare assistance");
                }
                return new SubIntentAssessment(0.0, null);
            }
            case "OLD_AGE_PENSION" -> {
                if (containsAnyWholeTerm(allText, List.of("old age pension", "senior citizen", "elderly", "60 years"))) {
                    return new SubIntentAssessment(1.0, "Matches senior citizen / old-age pension");
                }
                return new SubIntentAssessment(0.25, null);
            }
            case "MATERNITY_ASSISTANCE" -> {
                if (containsAnyWholeTerm(allText, List.of("maternity", "pregnant", "pregnancy", "lactating", "janani", "matru"))) {
                    return new SubIntentAssessment(1.0, "Matches maternity & maternal nutrition assistance");
                }
                return new SubIntentAssessment(0.0, null);
            }
            case "BUSINESS_LOAN" -> {
                if (containsAnyWholeTerm(allText, List.of("loan", "credit", "mudra", "subsidy", "capital", "enterprise", "msme", "entrepreneur"))) {
                    return new SubIntentAssessment(0.95, "Matches enterprise credit / loan subsidy");
                }
                return new SubIntentAssessment(0.25, null);
            }
            case "EMPLOYMENT_TRAINING" -> {
                if (containsAnyWholeTerm(allText, List.of("skill", "training", "apprenticeship", "placement", "employment", "vocational"))) {
                    return new SubIntentAssessment(0.95, "Matches employment & skill training");
                }
                return new SubIntentAssessment(0.25, null);
            }
            default -> {
                return new SubIntentAssessment(0.35, null);
            }
        }
    }

    private List<ScoredCandidate> deduplicateNearDuplicateCandidates(List<ScoredCandidate> sortedCandidates) {
        if (sortedCandidates == null || sortedCandidates.size() <= 1) {
            return sortedCandidates == null ? List.of() : sortedCandidates;
        }
        Map<String, ScoredCandidate> deduped = new LinkedHashMap<>();
        for (ScoredCandidate candidate : sortedCandidates) {
            String canon = canonicalSchemeTitleKey(candidate.scheme().getSchemeName(), candidate.scheme().getState());
            deduped.putIfAbsent(canon, candidate);
        }
        return new ArrayList<>(deduped.values());
    }

    private String canonicalSchemeTitleKey(String schemeName, String state) {
        String n = normalizeForTokens(schemeName);
        if (state != null && !state.isBlank()) {
            String st = normalizeForTokens(state);
            if (!st.isBlank() && n.endsWith(" " + st)) {
                n = n.substring(0, n.length() - st.length()).trim();
            }
        }
        return n;
    }

    private boolean isRecommendable(GovernmentScheme scheme) {
        if (scheme == null || !Boolean.TRUE.equals(scheme.getActive())) {
            return false;
        }
        if (isDiscontinuedOrClosed(scheme.getStatus()) || isDiscontinuedOrClosed(scheme.getAvailabilityStatus())) {
            return false;
        }
        return Boolean.TRUE.equals(scheme.getVerified()) || "IMPORTED".equalsIgnoreCase(scheme.getSource());
    }

    private boolean isDiscontinuedOrClosed(String statusValue) {
        if (statusValue == null || statusValue.isBlank()) {
            return false;
        }
        String upper = statusValue.trim().toUpperCase(Locale.ROOT);
        return "DISCONTINUED".equals(upper) || "CLOSED".equals(upper) || "EXPIRED".equals(upper);
    }

    LexicalAssessment assessLexicalRelevance(GovernmentScheme scheme,
                                           WorkflowIntent intent,
                                           String requestedState,
                                           String rawNeed) {
        String schemeCategoryRaw = scheme.getCategory();
        String intentCategoryRaw = intent != null ? intent.category() : null;
        String beneficiaryType = intent != null ? intent.beneficiaryType() : "GENERAL";
        String benefitType = intent != null ? intent.benefitType() : "GENERAL_SUPPORT";
        List<String> intentKeywords = intent != null && intent.keywords() != null ? intent.keywords() : List.of();

        String schemeName = normalizeForTokens(scheme.getSchemeName());
        String schemeKeywords = normalizeForTokens(scheme.getKeywords());
        String detailText = searchableText(scheme);

        List<String> meaningfulKeywords = intentKeywords.stream()
                .map(this::normalizeForTokens)
                .filter(keyword -> !keyword.isBlank())
                .filter(keyword -> !GENERIC_TERMS.contains(keyword))
                .filter(keyword -> !STOP_WORDS.contains(keyword))
                .distinct()
                .toList();

        List<String> domainTerms = DOMAIN_TERMS.getOrDefault(beneficiaryType, List.of());
        boolean categoryMatch = matchesNormalizedCategory(schemeCategoryRaw, intentCategoryRaw, schemeKeywords, rawNeed);
        int exactNameMatches = countWholeMatches(schemeName, meaningfulKeywords);
        int schemeKeywordMatches = countWholeMatches(schemeKeywords, meaningfulKeywords);
        int domainMatches = countWholeMatches(detailText, domainTerms);
        int benefitTypeMatches = countWholeMatches(detailText, benefitTerms(benefitType));
        int detailMatches = countWholeMatches(detailText, meaningfulKeywords);

        int queryTokenInNameMatches = 0;
        if (rawNeed != null && !rawNeed.isBlank()) {
            List<String> rawTokens = Arrays.stream(normalizeForTokens(rawNeed).split("\\s+"))
                    .filter(token -> !token.isBlank())
                    .filter(token -> token.length() >= 3 || SHORT_DOMAIN_TOKENS.contains(token))
                    .filter(token -> !GENERIC_TERMS.contains(token))
                    .filter(token -> !STOP_WORDS.contains(token))
                    .distinct()
                    .toList();
            queryTokenInNameMatches = countWholeMatches(schemeName, rawTokens);
        }

        int strongSignals = (categoryMatch ? 1 : 0)
                + (exactNameMatches > 0 ? 1 : 0)
                + (queryTokenInNameMatches > 0 ? 1 : 0)
                + (schemeKeywordMatches > 0 ? 1 : 0)
                + (domainMatches > 0 ? 1 : 0);
        boolean hasMeaningfulWordMatch = strongSignals > 0 || detailMatches >= 2 || benefitTypeMatches > 0;

        if (!hasMeaningfulWordMatch) {
            return new LexicalAssessment(0, strongSignals, false);
        }

        int score = 0;
        score += categoryMatch ? 80 : 0;
        score += exactNameMatches * 65;
        score += queryTokenInNameMatches * 90;
        score += schemeKeywordMatches * 40;
        score += domainMatches * 25;
        score += benefitTypeMatches * 25;
        score += detailMatches * 6;

        String subIntentUpper = intent != null && intent.subIntent() != null
                ? intent.subIntent().toUpperCase(Locale.ROOT)
                : "GENERAL";
        if ("national scholarship scheme".equals(schemeName)
                && ("DOMESTIC_EDUCATION".equals(subIntentUpper) || "GENERAL".equals(subIntentUpper))
                && ("STUDENT".equalsIgnoreCase(beneficiaryType)
                || "EDUCATION".equals(canonicalCategory(intentCategoryRaw)))) {
            score += 220;
        }

        // Modest jurisdiction tie-breaker (does not override fine-grained sub-intent specificity)
        if (requestedState != null) {
            String schemeState = normalizeStateValue(scheme.getState());
            if (schemeState.equals(normalizeStateValue(requestedState))) {
                score += 40;
            } else if ("all india".equals(schemeState)) {
                score += 15;
            }
        }

        return new LexicalAssessment(score, strongSignals, true);
    }

    boolean matchesNormalizedCategory(String schemeCategoryRaw,
                                      String intentCategoryRaw,
                                      String normalizedSchemeKeywords,
                                      String rawNeed) {
        String intentCanonical = canonicalCategory(intentCategoryRaw);
        if (intentCanonical.isBlank() || "GENERAL".equals(intentCanonical) || schemeCategoryRaw == null || schemeCategoryRaw.isBlank()) {
            return false;
        }
        String normalizedNeed = normalizeForTokens(rawNeed);
        for (String segment : schemeCategoryRaw.split(",")) {
            String schemeCanonical = canonicalCategory(segment);
            if (schemeCanonical.isBlank()) {
                continue;
            }
            if (intentCanonical.equals(schemeCanonical)) {
                return true;
            }
            if ("SOCIAL_WELFARE".equals(intentCanonical)) {
                if ("SENIOR_CITIZEN".equals(schemeCanonical)
                        && (containsAnyWholeTerm(normalizedNeed, DOMAIN_TERMS.get("SENIOR_CITIZEN"))
                        || containsAnyWholeTerm(normalizedSchemeKeywords, DOMAIN_TERMS.get("SENIOR_CITIZEN")))) {
                    return true;
                }
                if ("DISABILITY".equals(schemeCanonical)
                        && containsAnyWholeTerm(normalizedNeed, List.of("disability", "disabled", "differently abled"))) {
                    return true;
                }
            }
        }
        return false;
    }

    String canonicalCategory(String rawCategory) {
        String norm = normalizeForTokens(rawCategory);
        if (norm.isBlank() || "general".equals(norm)) {
            return "GENERAL";
        }
        if ("healthcare".equals(norm) || "health wellness".equals(norm) || "health and wellness".equals(norm)
                || "health".equals(norm) || "medical".equals(norm)) {
            return "HEALTHCARE";
        }
        if ("education".equals(norm) || "education learning".equals(norm) || "education and learning".equals(norm)) {
            return "EDUCATION";
        }
        if ("social welfare".equals(norm) || "social welfare empowerment".equals(norm)
                || "social welfare and empowerment".equals(norm)) {
            return "SOCIAL_WELFARE";
        }
        if ("agriculture".equals(norm) || "agriculture rural environment".equals(norm)
                || "rural environment".equals(norm) || "rural and environment".equals(norm)) {
            return "AGRICULTURE";
        }
        if ("skills employment".equals(norm) || "skills and employment".equals(norm)
                || "employment".equals(norm) || "skill development".equals(norm)) {
            return "SKILLS_EMPLOYMENT";
        }
        if ("business entrepreneurship".equals(norm) || "business and entrepreneurship".equals(norm)) {
            return "BUSINESS_ENTREPRENEURSHIP";
        }
        if ("housing shelter".equals(norm) || "housing and shelter".equals(norm)) {
            return "HOUSING_SHELTER";
        }
        if ("women and child".equals(norm) || "women child".equals(norm)) {
            return "WOMEN_AND_CHILD";
        }
        if ("senior citizen".equals(norm)) {
            return "SENIOR_CITIZEN";
        }
        if ("disability".equals(norm)) {
            return "DISABILITY";
        }
        return norm.toUpperCase(Locale.ROOT).replace(' ', '_');
    }

    private boolean hasIntentDomainMismatch(GovernmentScheme scheme, WorkflowIntent intent) {
        if (intent == null || intent.beneficiaryType() == null) {
            return false;
        }
        String text = searchableText(scheme);
        String beneficiaryType = intent.beneficiaryType();

        if ("STUDENT".equalsIgnoreCase(beneficiaryType)) {
            boolean studentSignal = containsAnyWholeTerm(text, DOMAIN_TERMS.getOrDefault("STUDENT", List.of()));
            boolean nonStudentSignal = containsAnyWholeTerm(text, DOMAIN_TERMS.getOrDefault("FARMER", List.of()));
            return nonStudentSignal && !studentSignal;
        }
        if ("FARMER".equalsIgnoreCase(beneficiaryType)) {
            boolean farmerSignal = containsAnyWholeTerm(text, DOMAIN_TERMS.getOrDefault("FARMER", List.of()));
            boolean nonFarmerSignal = containsAnyWholeTerm(text, List.of("student", "scholarship", "education", "college", "school"));
            return nonFarmerSignal && !farmerSignal;
        }
        if ("SENIOR_CITIZEN".equalsIgnoreCase(beneficiaryType)) {
            boolean seniorSignal = containsAnyWholeTerm(text, DOMAIN_TERMS.getOrDefault("SENIOR_CITIZEN", List.of()));
            boolean studentOrFarmerSignal = containsAnyWholeTerm(text, DOMAIN_TERMS.getOrDefault("STUDENT", List.of()))
                    || containsAnyWholeTerm(text, DOMAIN_TERMS.getOrDefault("FARMER", List.of()));
            return studentOrFarmerSignal && !seniorSignal;
        }
        return false;
    }

    private String resolveRequestedState(String need, WorkflowIntent intent) {
        if (intent != null && intent.homeState() != null
                && !"UNSPECIFIED".equalsIgnoreCase(intent.homeState())
                && !intent.homeState().isBlank()) {
            return intent.homeState();
        }
        return requestedState(need);
    }

    String requestedState(String need) {
        if (need == null || need.isBlank()) {
            return null;
        }
        String normalizedNeed = normalizeForTokens(need);
        for (String state : INDIAN_STATES) {
            if (containsWholeTerm(normalizedNeed, normalizeStateValue(state))) {
                return state;
            }
        }
        return null;
    }

    private List<String> extractKeyConditions(GovernmentScheme scheme) {
        List<String> conditions = new ArrayList<>();
        if (scheme.getIncomeMax() != null && scheme.getIncomeMax() > 0) {
            conditions.add("Annual family income ceiling: Rs. " + scheme.getIncomeMax());
        }
        if (scheme.getAgeMin() != null || scheme.getAgeMax() != null) {
            String min = scheme.getAgeMin() != null ? String.valueOf(scheme.getAgeMin()) : "any";
            String max = scheme.getAgeMax() != null ? String.valueOf(scheme.getAgeMax()) : "any";
            conditions.add("Age criteria: " + min + " to " + max + " years");
        }
        if (scheme.getCasteCriteria() != null && !scheme.getCasteCriteria().isBlank() && !"[]".equals(scheme.getCasteCriteria().trim())) {
            conditions.add("Specified category/community criteria: " + scheme.getCasteCriteria());
        }
        if (Boolean.TRUE.equals(scheme.getDisabilityRequired())) {
            conditions.add("Disability certificate / benchmark disability required");
        }
        if (scheme.getState() != null && !scheme.getState().isBlank()) {
            conditions.add("Jurisdiction: " + scheme.getState() + (scheme.getLevel() != null ? " (" + scheme.getLevel() + ")" : ""));
        }
        if (conditions.isEmpty() && scheme.getEligibility() != null && !scheme.getEligibility().isBlank()) {
            String firstLine = scheme.getEligibility().split("\\r?\\n")[0].trim();
            if (!firstLine.isBlank()) {
                conditions.add(firstLine.length() > 180 ? firstLine.substring(0, 177) + "..." : firstLine);
            }
        }
        return conditions;
    }

    private List<String> extractUnknownVerificationItems(
            GovernmentScheme scheme,
            WorkflowIntent intent,
            JurisdictionStatus jur
    ) {
        Set<String> items = new LinkedHashSet<>();
        if (jur == JurisdictionStatus.UNKNOWN) {
            items.add("State / domicile applicability of this scheme");
        }
        if (scheme.getIncomeMax() != null && scheme.getIncomeMax() > 0) {
            items.add("Verified annual family income <= Rs. " + scheme.getIncomeMax());
        }
        if (scheme.getCasteCriteria() != null && !scheme.getCasteCriteria().isBlank() && !"[]".equals(scheme.getCasteCriteria().trim())) {
            items.add("Valid category / community certificate (" + scheme.getCasteCriteria() + ")");
        }
        if (scheme.getAgeMax() != null || scheme.getAgeMin() != null) {
            items.add("Applicant age proof matching scheme bounds");
        }
        if (Boolean.TRUE.equals(scheme.getDisabilityRequired())
                || (scheme.getSchemeName() != null && scheme.getSchemeName().toLowerCase(Locale.ROOT).contains("disabilit"))) {
            items.add("Valid benchmark disability certificate (UDID)");
        }
        if (intent != null && intent.unknownAttributes() != null) {
            items.addAll(intent.unknownAttributes());
        }
        items.add("Final statutory eligibility is evaluated by AIBERA only after document verification");
        return new ArrayList<>(items);
    }

    private String buildMatchReason(
            GovernmentScheme scheme,
            WorkflowIntent intent,
            JurisdictionStatus jur,
            SubIntentAssessment sub,
            TierClassification tierInfo
    ) {
        String base = (sub.matchedSignal() != null && !sub.matchedSignal().isBlank())
                ? sub.matchedSignal()
                : "Matches stated domain and keyword requirements";
        String scope = switch (jur) {
            case IN_STATE_MATCH -> "within your home state (" + scheme.getState() + ")";
            case CENTRAL_ALL_INDIA -> "under Central (All India) coverage";
            case UNKNOWN -> "with state applicability requiring verification";
            case OUT_OF_STATE -> "outside requested state";
        };
        String tierNote = "ALTERNATIVE".equals(tierInfo.tier())
                ? " Listed under " + tierInfo.label() + "."
                : "";
        return base + " " + scope + "." + tierNote + " Statutory eligibility is not yet determined and requires AIBERA document verification.";
    }

    boolean isApplicantTypeIncompatible(GovernmentScheme scheme, WorkflowIntent intent) {
        if (scheme == null || intent == null) {
            return false;
        }
        String queryApplicant = resolveQueryApplicantType(intent);
        if ("GENERAL".equalsIgnoreCase(queryApplicant)) {
            return false;
        }

        String name = normalizeForTokens(scheme.getSchemeName());
        String desc = normalizeForTokens(scheme.getDescription());
        String elig = normalizeForTokens(scheme.getEligibility());
        String benType = normalizeForTokens(scheme.getBeneficiaryType());
        String eligAndDesc = desc + " " + elig;

        boolean explicitInstitutionOrOrg = containsAnyWholeTerm(name, INSTITUTION_OR_ORG_TITLE_MARKERS)
                || containsAnyWholeTerm(eligAndDesc, INSTITUTION_OR_ORG_APPLICANT_PHRASES);
        boolean benTypeInstitutionOnly = !benType.isBlank()
                && containsAnyWholeTerm(benType, List.of("institution", "organization", "organisation", "ngo", "society", "trust", "university", "company", "enterprise"))
                && !containsAnyWholeTerm(benType, List.of("individual", "student", "farmer", "citizen", "woman", "senior"));
        boolean schemeRequiresInstitutionOrOrg = explicitInstitutionOrOrg || benTypeInstitutionOnly;

        boolean officialOrEmployeeOnly = containsAnyWholeTerm(eligAndDesc, OFFICIAL_OR_EMPLOYEE_APPLICANT_PHRASES);
        boolean allowsIndividualStudentOrCitizen = containsAnyWholeTerm(eligAndDesc, List.of(
                "individual student", "students are eligible to apply", "applicant must be an individual",
                "any indian citizen", "individual applicant", "citizen applying individually",
                "bonafide student", "candidate must belong to"
        ));

        return switch (queryApplicant.toUpperCase(Locale.ROOT)) {
            case "STUDENT", "FARMER", "INDIVIDUAL_CITIZEN" ->
                    (schemeRequiresInstitutionOrOrg && !allowsIndividualStudentOrCitizen)
                            || officialOrEmployeeOnly;
            case "EDUCATIONAL_INSTITUTION", "NGO_ORGANIZATION" -> {
                boolean hasInstitutionalSupport = schemeRequiresInstitutionOrOrg
                        || containsAnyWholeTerm(name + " " + eligAndDesc, List.of("institution", "institutions", "college", "colleges", "university", "universities", "ngo", "organisation", "organization", "voluntary", "society", "trust", "infrastructure", "hostel construction"));
                yield !hasInstitutionalSupport;
            }
            case "BUSINESS_ENTERPRISE" -> {
                boolean individualOnlyScholarship = containsAnyWholeTerm(name + " " + desc, List.of("scholarship", "pre matric", "post matric", "maternity", "old age pension"))
                        && !containsAnyWholeTerm(eligAndDesc, List.of("enterprise", "msme", "startup", "company", "business", "unit", "industry"));
                yield individualOnlyScholarship;
            }
            case "RESEARCHER" ->
                    (benTypeInstitutionOnly && !allowsIndividualStudentOrCitizen && !containsAnyWholeTerm(eligAndDesc, List.of("researcher", "scientist", "faculty", "postdoc", "post doctoral", "investigator")))
                            || containsAnyWholeTerm(name, SCHOOL_PRE_MATRIC_PHRASES);
            case "EMPLOYEE" -> schemeRequiresInstitutionOrOrg && !allowsIndividualStudentOrCitizen;
            default -> false;
        };
    }

    boolean isInsufficientQuery(String rawNeed, WorkflowIntent intent) {
        if (rawNeed == null || rawNeed.isBlank()) {
            return intent == null
                    || ("GENERAL".equalsIgnoreCase(intent.category()) && (intent.keywords() == null || intent.keywords().isEmpty()));
        }
        if (intent != null && "INSUFFICIENT_INFO".equalsIgnoreCase(intent.queryClarity())) {
            return true;
        }
        if (intent == null) {
            return false;
        }
        List<String> distinctive = extractDistinctiveSubjectTokens(rawNeed, resolveRequestedState(rawNeed, intent));
        return "GENERAL".equalsIgnoreCase(intent.category())
                && "GENERAL".equalsIgnoreCase(intent.subIntent())
                && distinctive.isEmpty();
    }

    boolean passesSubjectCoverageGate(GovernmentScheme scheme,
                                        WorkflowIntent intent,
                                        String requestedState,
                                        String rawNeed,
                                        SubIntentAssessment sub,
                                        Double semanticSimilarity,
                                        boolean semanticModeActive) {
        if (rawNeed == null || rawNeed.isBlank()) {
            return true;
        }
        List<String> distinctive = extractDistinctiveSubjectTokens(rawNeed, requestedState);
        if (distinctive.size() < 2) {
            return true;
        }
        String allText = searchableText(scheme);
        int matched = countWholeMatches(allText, distinctive);
        double sim = semanticSimilarity != null ? semanticSimilarity : 0.0;

        long residualUnmatchedCount = distinctive.stream()
                .filter(tok -> !WELFARE_DOMAIN_ANCHOR_WORDS.contains(tok))
                .filter(tok -> !containsWholeTerm(allText, tok))
                .count();

        if (residualUnmatchedCount >= 2 && matched * 2 < distinctive.size() && sim < 0.62) {
            return false;
        }
        if (matched == 0 && (sub == null || sub.alignment() < 0.70) && sim < 0.65 && residualUnmatchedCount >= 1) {
            return false;
        }
        return true;
    }

    private List<String> extractDistinctiveSubjectTokens(String rawNeed, String requestedState) {
        String normalized = normalizeForTokens(rawNeed);
        if (normalized.isBlank()) {
            return List.of();
        }
        Set<String> stateTokens = new LinkedHashSet<>();
        if (requestedState != null && !requestedState.isBlank()) {
            stateTokens.addAll(Arrays.asList(normalizeForTokens(requestedState).split("\\s+")));
        }
        List<String> tokens = new ArrayList<>();
        for (String token : normalized.split("\\s+")) {
            if (token.length() < 3 && !SHORT_DOMAIN_TOKENS.contains(token)) {
                continue;
            }
            if (STOP_WORDS.contains(token) || GENERIC_TERMS.contains(token)
                    || GENERIC_BENEFIT_WORDS.contains(token) || CONVERSATIONAL_MODIFIER_WORDS.contains(token)
                    || stateTokens.contains(token)) {
                continue;
            }
            if (!tokens.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    TierClassification classifyRecommendationTier(GovernmentScheme scheme, WorkflowIntent intent) {
        if (scheme == null || intent == null) {
            return new TierClassification("PRIMARY", "Primary Recommendation");
        }
        String subIntent = intent.subIntent() != null ? intent.subIntent().toUpperCase(Locale.ROOT) : "GENERAL";
        String benefitType = intent.benefitType() != null ? intent.benefitType().toUpperCase(Locale.ROOT) : "GENERAL_SUPPORT";
        String name = normalizeForTokens(scheme.getSchemeName());
        String desc = normalizeForTokens(scheme.getDescription());
        String elig = normalizeForTokens(scheme.getEligibility());

        if ("SCHOLARSHIP".equals(benefitType) || "OVERSEAS_EDUCATION".equals(subIntent) || "DOMESTIC_EDUCATION".equals(subIntent)) {
            boolean isInterestSubsidy = containsAnyWholeTerm(name, List.of("interest subsidy"))
                    || containsAnyWholeTerm(desc, List.of("interest subsidy on educational loan", "interest subsidy on education loan", "interest payable for the period of the moratorium", "overseas education loans"));
            boolean isPureLoan = !isInterestSubsidy
                    && !containsAnyWholeTerm(name, List.of("scholarship", "fellowship", "freeship"))
                    && containsAnyWholeTerm(name, List.of("education loan", "educational loan", "loan based", "study loan", "loan for foreign", "loans to"));
            if (isInterestSubsidy || isPureLoan) {
                return new TierClassification("ALTERNATIVE", "Alternative Financial Assistance (Loan / Interest Subsidy)");
            }
            boolean isDoctoralVisitingIndiaRegistered = containsAnyWholeTerm(name, List.of("visiting doctoral"))
                    || containsAnyWholeTerm(elig, List.of("registered for a full time ph d degree in any of the recognized institutions universities in india", "registered for a full time ph d"));
            if (isDoctoralVisitingIndiaRegistered && !containsAnyWholeTerm(normalizeForTokens(String.join(" ", intent.keywords())), List.of("phd", "doctoral"))) {
                return new TierClassification("ALTERNATIVE", "Related Alternative Support (India-Enrolled Ph.D. Research Exchange)");
            }
            boolean isCoachingPrep = containsAnyWholeTerm(name, List.of("coaching assistance", "ielts", "toefl"));
            if (isCoachingPrep) {
                return new TierClassification("ALTERNATIVE", "Alternative Exam-Preparation Assistance");
            }
            return new TierClassification("PRIMARY", "Primary Direct Scholarship / Grant");
        }

        if ("EDUCATION_LOAN".equals(subIntent)) {
            boolean isLoanOrSubsidy = containsAnyWholeTerm(name + " " + desc, List.of("education loan", "educational loan", "study loan", "interest subsidy"));
            return isLoanOrSubsidy
                    ? new TierClassification("PRIMARY", "Primary Education Loan / Interest Subsidy")
                    : new TierClassification("ALTERNATIVE", "Alternative Education Support (Non-Loan)");
        }

        if ("CROP_INSURANCE".equals(subIntent)) {
            boolean isInsurance = containsAnyWholeTerm(name + " " + desc, List.of("crop insurance", "fasal bima", "pmfby", "calamity", "crop loss"));
            return isInsurance
                    ? new TierClassification("PRIMARY", "Primary Crop Insurance / Loss Relief")
                    : new TierClassification("ALTERNATIVE", "Related Farmer Credit / Input Assistance");
        }

        if ("AGRI_EQUIPMENT_SUBSIDY".equals(subIntent)) {
            boolean isEquip = containsAnyWholeTerm(name + " " + desc, List.of("tractor", "machinery", "equipment", "implements", "harvester", "drip", "sprinkler", "mechanization"));
            return isEquip
                    ? new TierClassification("PRIMARY", "Primary Agricultural Equipment Subsidy")
                    : new TierClassification("ALTERNATIVE", "Related Farmer Support / Credit");
        }

        if ("EMPLOYMENT_TRAINING".equals(subIntent)) {
            boolean isTraining = containsAnyWholeTerm(name + " " + desc, List.of("skill", "training", "apprenticeship", "placement", "vocational"));
            return isTraining
                    ? new TierClassification("PRIMARY", "Primary Skill Training & Employment Scheme")
                    : new TierClassification("ALTERNATIVE", "Alternative Self-Employment / Credit Support");
        }

        if ("BUSINESS_LOAN".equals(subIntent)) {
            boolean isCredit = containsAnyWholeTerm(name + " " + desc, List.of("loan", "credit", "mudra", "margin money", "enterprise", "msme"));
            return isCredit
                    ? new TierClassification("PRIMARY", "Primary Business Credit / Loan Scheme")
                    : new TierClassification("ALTERNATIVE", "Alternative Entrepreneurship Training");
        }

        return new TierClassification("PRIMARY", "Primary Recommendation");
    }

    private String determineRetrievalStatusFromCandidates(List<ScoredCandidate> candidates, WorkflowIntent intent, String rawNeed) {
        if (candidates == null || candidates.isEmpty()) {
            return isInsufficientQuery(rawNeed, intent) ? "INSUFFICIENT_QUERY_INFO" : "NO_RELEVANT_MATCH";
        }
        boolean hasPrimary = candidates.stream()
                .anyMatch(c -> c.recommendationTierRank() == 0);
        return hasPrimary ? "STRONG_RELEVANT" : "ALTERNATIVE_ONLY";
    }

    private List<String> buildClarificationQuestions(String rawNeed, WorkflowIntent intent, String requestedState, boolean noMatch) {
        if (intent != null && intent.clarificationQuestions() != null && !intent.clarificationQuestions().isEmpty() && !noMatch) {
            return intent.clarificationQuestions();
        }
        List<String> questions = new ArrayList<>();
        if (noMatch) {
            questions.add("No active catalog scheme satisfied your specific requirements without domain or applicant conflicts.");
            questions.add("Could you rephrase with the exact welfare sector (education, healthcare, agriculture, employment, pension, housing) and benefit needed?");
        } else {
            questions.add("What specific assistance do you need (e.g., scholarship, crop insurance, medical treatment, old-age pension, housing, or business loan)?");
            questions.add("Are you applying as an individual citizen, student, farmer, researcher, NGO, or institution?");
        }
        if (requestedState == null || requestedState.isBlank()) {
            questions.add("Which Indian state or union territory is your domicile/residence?");
        }
        return questions;
    }

    private String resolveQueryApplicantType(WorkflowIntent intent) {
        if (intent == null) {
            return "GENERAL";
        }
        if (intent.applicantType() != null && !intent.applicantType().isBlank() && !"GENERAL".equalsIgnoreCase(intent.applicantType())) {
            return intent.applicantType();
        }
        return intent.beneficiaryType() != null ? intent.beneficiaryType() : "GENERAL";
    }

    private String stripFalseOverseasMarkers(String normalizedText) {
        if (normalizedText == null || normalizedText.isBlank()) {
            return "";
        }
        return normalizedText
                .replace("indian overseas bank", "bank_name")
                .replace("overseas bank", "bank_name");
    }

    private String resolveOfficialUrl(GovernmentScheme scheme) {
        if (scheme.getOfficialLink() != null && !scheme.getOfficialLink().isBlank()) {
            return scheme.getOfficialLink();
        }
        if (scheme.getSlug() != null && !scheme.getSlug().isBlank()) {
            return "https://www.myscheme.gov.in/schemes/" + scheme.getSlug();
        }
        if (scheme.getApplicationUrl() != null && !scheme.getApplicationUrl().isBlank()) {
            return scheme.getApplicationUrl();
        }
        return scheme.getApplicationLink();
    }

    private String searchableText(GovernmentScheme scheme) {
        return Stream.of(
                        scheme.getSchemeName(),
                        scheme.getCategory(),
                        scheme.getKeywords(),
                        scheme.getBeneficiaryType(),
                        scheme.getDepartment(),
                        scheme.getMinistry(),
                        scheme.getBenefits(),
                        scheme.getDescription(),
                        scheme.getEligibility()
                )
                .filter(value -> value != null && !value.isBlank())
                .map(this::normalizeForTokens)
                .reduce("", (left, right) -> left.isBlank() ? right : left + " " + right);
    }

    private List<String> benefitTerms(String benefitType) {
        if (benefitType == null) {
            return List.of();
        }
        String normalized = normalizeForTokens(benefitType);
        if (normalized.contains("scholar")) {
            return List.of("scholarship", "fellowship", "financial assistance");
        }
        if (normalized.contains("subsid")) {
            return List.of("subsidy");
        }
        if (normalized.contains("loan") || normalized.contains("business")) {
            return List.of("loan", "business", "interest subsidy");
        }
        if (normalized.contains("pension") || normalized.contains("senior")) {
            return List.of("pension", "senior citizen");
        }
        if (normalized.contains("skill") || normalized.contains("training")) {
            return List.of("training", "skill", "apprenticeship");
        }
        return List.of();
    }

    boolean containsAnyWholeTerm(String normalizedText, List<String> terms) {
        if (normalizedText == null || normalizedText.isBlank() || terms == null || terms.isEmpty()) {
            return false;
        }
        for (String term : terms) {
            if (containsWholeTerm(normalizedText, term)) {
                return true;
            }
        }
        return false;
    }

    int countWholeMatches(String normalizedText, List<String> terms) {
        if (normalizedText == null || normalizedText.isBlank() || terms == null || terms.isEmpty()) {
            return 0;
        }
        return (int) terms.stream()
                .map(this::normalizeForTokens)
                .filter(term -> !term.isBlank())
                .distinct()
                .filter(term -> containsWholeTerm(normalizedText, term))
                .count();
    }

    /**
     * Word-boundary matching over normalized whitespace-separated token strings.
     * Supports single-word plural -s on terms >= 4 chars (e.g., student/students)
     * without allowing arbitrary substring collisions like "ship" inside "scholarship".
     */
    boolean containsWholeTerm(String normalizedText, String rawTerm) {
        String term = normalizeForTokens(rawTerm);
        if (normalizedText == null || normalizedText.isBlank() || term.isBlank()) {
            return false;
        }
        String paddedText = " " + normalizedText + " ";
        if (paddedText.contains(" " + term + " ")) {
            return true;
        }
        if (!term.contains(" ") && term.length() >= 4) {
            if (paddedText.contains(" " + term + "s ")) {
                return true;
            }
            if (term.endsWith("s") && term.length() >= 5
                    && paddedText.contains(" " + term.substring(0, term.length() - 1) + " ")) {
                return true;
            }
        }
        return false;
    }

    private String normalizeForTokens(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replace('&', ' ')
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private String normalizeStateValue(String value) {
        return normalizeForTokens(value);
    }

    private boolean isMissingValue(String normalizedValue) {
        return normalizedValue == null || MISSING_VALUE_MARKERS.contains(normalizedValue);
    }

    public record StructuredRecommendationDetails(
            String retrievalStatus,
            List<RecommendationExplanation> explanations,
            List<GovernmentScheme> primarySchemes,
            List<GovernmentScheme> alternativeSchemes,
            List<String> clarificationQuestions
    ) {
    }

    record TierClassification(String tier, String label) {
    }

    record LexicalAssessment(int score, int strongSignalCount, boolean hasMeaningfulWordMatch) {
    }

    record SubIntentAssessment(double alignment, String matchedSignal) {
    }

    private record ScoredCandidate(
            GovernmentScheme scheme,
            JurisdictionStatus jurisdictionStatus,
            int recommendationTierRank,
            int lexicalScore,
            Double semanticSimilarity,
            double subIntentAlignment,
            double compositeScore
    ) {
    }
}
