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
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class SchemeRecommendationService {

    private static final Logger log = LoggerFactory.getLogger(SchemeRecommendationService.class);
    private static final int MAX_RECOMMENDATIONS = 5;
    static final double DEFAULT_MIN_SEMANTIC_SIMILARITY = 0.30;
    private static final double LEXICAL_RESCUE_MIN_SIMILARITY = 0.20;

    private static final List<String> INDIAN_STATES = List.of(
            "Andaman and Nicobar Islands", "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar",
            "Chandigarh", "Chhattisgarh", "Dadra & Nagar Haveli and Daman & Diu", "Delhi", "Goa",
            "Gujarat", "Haryana", "Himachal Pradesh", "Jammu and Kashmir", "Jharkhand", "Karnataka",
            "Kerala", "Ladakh", "Lakshadweep", "Madhya Pradesh", "Maharashtra", "Manipur",
            "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Puducherry", "Punjab", "Rajasthan",
            "Sikkim", "Tamil Nadu", "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal"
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
            "only", "less", "than", "above", "below", "per", "who", "whose", "their"
    );

    private static final Set<String> SHORT_DOMAIN_TOKENS = Set.of("ug", "pg", "sc", "st");

    private static final Map<String, List<String>> DOMAIN_TERMS = Map.of(
            "STUDENT", List.of("student", "education", "scholarship", "college", "school", "university"),
            "FARMER", List.of("farmer", "agriculture", "crop", "cultivation", "soil", "irrigation"),
            "SENIOR_CITIZEN", List.of("senior citizen", "elderly", "pension", "old age"),
            "WOMAN", List.of("women", "woman", "female", "widow", "girl child"),
            "GENERAL", List.of()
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
        String requestedState = requestedState(rawNeed);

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
                loadMissingCandidateSchemes(semanticSimilarities.keySet(), accessiblePoolById, jurisdictionById, requestedState);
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
            loadMissingCandidateSchemes(semanticSimilarities.keySet(), accessiblePoolById, jurisdictionById, requestedState);
        }

        List<ScoredCandidate> rankedCandidates = accessiblePoolById.values().stream()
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
                .sorted(buildComparator(semanticModeActive))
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

        log.info(
                "[RECOMMENDATION] workflowId={} source={} semanticStatus={} requestedState={} accessiblePool={} returned={} unknownJurisdictionReturned={} latencyMs={}",
                workflow != null ? workflow.getId() : null,
                rankingSource,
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
        if (hasIntentDomainMismatch(scheme, intent)) {
            return null;
        }

        LexicalAssessment lex = assessLexicalRelevance(scheme, intent, requestedState, rawNeed);
        boolean validSemanticSim = semanticSimilarity != null && Double.isFinite(semanticSimilarity);

        if (semanticModeActive) {
            boolean passesSemanticFloor = validSemanticSim && semanticSimilarity >= minSemanticSimilarity;
            boolean passesLowSimLexicalRescue = validSemanticSim
                    && semanticSimilarity >= LEXICAL_RESCUE_MIN_SIMILARITY
                    && lex.strongSignalCount() >= 2;
            boolean passesUncachedStrongLexical = !validSemanticSim && lex.strongSignalCount() >= 2;

            if (!passesSemanticFloor && !passesLowSimLexicalRescue && !passesUncachedStrongLexical) {
                return null;
            }
            return new ScoredCandidate(
                    scheme,
                    jurisdictionStatus,
                    lex.score(),
                    validSemanticSim ? semanticSimilarity : null
            );
        }

        // Deterministic lexical fallback mode (when ML is disabled or semantic service failed)
        if (lex.score() <= 0 || !lex.hasMeaningfulWordMatch()) {
            return null;
        }
        return new ScoredCandidate(scheme, jurisdictionStatus, lex.score(), null);
    }

    private Comparator<ScoredCandidate> buildComparator(boolean semanticModeActive) {
        return (left, right) -> {
            int tierComparison = Integer.compare(left.jurisdictionStatus().tier(), right.jurisdictionStatus().tier());
            if (tierComparison != 0) {
                return tierComparison;
            }

            if (semanticModeActive) {
                boolean leftHasSem = left.semanticSimilarity() != null;
                boolean rightHasSem = right.semanticSimilarity() != null;
                if (leftHasSem != rightHasSem) {
                    return leftHasSem ? -1 : 1;
                }
                if (leftHasSem) {
                    int semanticComparison = Double.compare(right.semanticSimilarity(), left.semanticSimilarity());
                    if (semanticComparison != 0) {
                        return semanticComparison;
                    }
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

    private boolean isRecommendable(GovernmentScheme scheme) {
        return scheme != null && Boolean.TRUE.equals(scheme.getActive())
                && (Boolean.TRUE.equals(scheme.getVerified()) || "IMPORTED".equalsIgnoreCase(scheme.getSource()));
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
        score += categoryMatch ? 90 : 0;
        score += exactNameMatches * 75;
        score += queryTokenInNameMatches * 100;
        score += schemeKeywordMatches * 45;
        score += domainMatches * 30;
        score += benefitTypeMatches * 20;
        score += detailMatches * 6;

        if ("national scholarship scheme".equals(schemeName)
                && ("STUDENT".equalsIgnoreCase(beneficiaryType)
                || "EDUCATION".equals(canonicalCategory(intentCategoryRaw)))) {
            score += 500;
        }

        if (requestedState != null) {
            String schemeState = normalizeStateValue(scheme.getState());
            if (schemeState.equals(normalizeStateValue(requestedState))) {
                score += 150;
            } else if ("all india".equals(schemeState)) {
                score += 20;
            }
        }

        return new LexicalAssessment(score, strongSignals, true);
    }

    /**
     * Maps raw scheme category comma-segments and intent category strings to canonical domain buckets,
     * handling Healthcare <-> Health & Wellness, Education <-> Education & Learning,
     * Social Welfare <-> Social welfare & Empowerment, and Agriculture <-> Rural & Environment.
     */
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
            return List.of("scholarship", "financial assistance");
        }
        if (normalized.contains("subsid")) {
            return List.of("subsidy");
        }
        if (normalized.contains("loan") || normalized.contains("business")) {
            return List.of("loan", "business");
        }
        if (normalized.contains("pension") || normalized.contains("senior")) {
            return List.of("pension", "senior citizen");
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

    record LexicalAssessment(int score, int strongSignalCount, boolean hasMeaningfulWordMatch) {
    }

    private record ScoredCandidate(
            GovernmentScheme scheme,
            JurisdictionStatus jurisdictionStatus,
            int lexicalScore,
            Double semanticSimilarity
    ) {
    }
}
