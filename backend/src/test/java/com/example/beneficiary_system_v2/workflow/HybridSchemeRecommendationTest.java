package com.example.beneficiary_system_v2.workflow;

import com.example.beneficiary_system_v2.ai.BeneficiaryData;
import com.example.beneficiary_system_v2.ai.GeminiIntentService;
import com.example.beneficiary_system_v2.ai.SemanticRetrievalClient;
import com.example.beneficiary_system_v2.algorithm.EligibilityEvaluationResponse;
import com.example.beneficiary_system_v2.algorithm.EligibilityRankingService;
import com.example.beneficiary_system_v2.algorithm.EligibilityStatus;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileFusionService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileResponse;
import com.example.beneficiary_system_v2.explainability.ExplainabilityService;
import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HybridSchemeRecommendationTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper().findAndRegisterModules();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private String startSemanticMockServer(int statusCode, String responseBody, long delayMs,
                                           AtomicInteger callCounter, AtomicReference<String> capturedBody) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/retrieve", exchange -> {
            callCounter.incrementAndGet();
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] resp = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusCode, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void mlDisabled_UsesLexicalOnlyAndMakesZeroHttpCalls() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 2002, \"semanticSimilarity\": 0.91}], \"embeddingCount\": 4703}",
                0,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme lexicalScheme = scheme(2001L, "Rural Housing Subsidy", "Housing & Shelter", "housing;house;shelter", "All India");
        GovernmentScheme semanticOnlyScheme = scheme(2002L, "Natural Calamity Rehabilitation Fund", "Disaster Management", "flood;inundation", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(lexicalScheme, semanticOnlyScheme));

        SemanticRetrievalClient client = new SemanticRetrievalClient(false, baseUrl, 2000, 30);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(10L)
                .rawNeed("I need house shelter support.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        assertThat(callCount.get()).isZero();
        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(2001L);
    }

    @Test
    void mlEnabled_MergesLexicalAndSemanticCandidatesAndSendsOnlyNeedAndTopK() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        AtomicReference<String> requestBody = new AtomicReference<>();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 2102, \"semanticSimilarity\": 0.78}], \"embeddingCount\": 4703}",
                0,
                callCount,
                requestBody
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme lexicalScheme = scheme(2101L, "Tamil Nadu Housing Assistance", "Housing & Shelter", "housing;house;shelter", "Tamil Nadu");
        GovernmentScheme semanticOnlyScheme = scheme(2102L, "Natural Calamity Dwelling Grant", "Disaster Management", "storm;inundation;flood", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(lexicalScheme, semanticOnlyScheme));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(11L)
                .rawNeed("Need house shelter in Tamil Nadu.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        assertThat(callCount.get()).isEqualTo(1);
        Map<String, Object> sent = OBJECT_MAPPER.readValue(requestBody.get(), new TypeReference<>() {});
        assertThat(sent.keySet()).containsExactlyInAnyOrder("need", "topK", "allowedSchemeIds");
        assertThat(sent.get("topK")).isEqualTo(30);
        assertThat(sent.get("allowedSchemeIds")).isEqualTo(List.of(2101, 2102));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .containsExactly(2102L, 2101L);
    }

    @Test
    void duplicateSchemeIds_DeduplicatedAcrossLexicalAndSemantic() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                """
                {
                  "results": [
                    {"schemeId": 2201, "semanticSimilarity": 0.92},
                    {"schemeId": 2202, "semanticSimilarity": 0.85},
                    {"schemeId": 2202, "semanticSimilarity": 0.74}
                  ],
                  "embeddingCount": 4703
                }
                """,
                0,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme lexicalAndSemanticOverlap = scheme(2201L, "Farmer Crop Insurance", "Agriculture", "farmer;crop", "All India");
        GovernmentScheme semanticOnly = scheme(2202L, "PM Fasal Bima Yojana", "Calamity Cover", "paddy;rain", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(lexicalAndSemanticOverlap, semanticOnly));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(12L)
                .rawNeed("I am a farmer needing crop protection.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .containsExactly(2201L, 2202L);
    }

    @Test
    void semanticServiceUnavailable_FallsBackToLexicalRecommendations() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme lexicalScheme = scheme(2301L, "National Scholarship Scheme", "Education", "student;scholarship", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(lexicalScheme));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, "http://127.0.0.1:" + closedPort, 500, 30);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(13L)
                .rawNeed("I am a student seeking scholarship support.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(2301L);
    }

    @Test
    void semanticServiceTimeout_FallsBackToLexicalRecommendations() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 2402, \"semanticSimilarity\": 0.88}], \"embeddingCount\": 4703}",
                500,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme lexicalScheme = scheme(2401L, "Old Age Pension Scheme", "Social Welfare", "senior citizen;elderly;pension", "All India");
        GovernmentScheme slowSemanticScheme = scheme(2402L, "Elder Well-Being Endowment", "Social Aid", "care;living;dignity", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(lexicalScheme, slowSemanticScheme));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 120, 30);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(14L)
                .rawNeed("I am a senior citizen seeking pension support.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        assertThat(callCount.get()).isEqualTo(1);
        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(2401L);
    }

    @Test
    void emptySemanticResults_FallsBackToLexicalRecommendations() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [], \"embeddingCount\": 4703}",
                0,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme lexicalScheme = scheme(2501L, "Tamil Nadu Student Scholarship", "Education", "student;scholarship", "Tamil Nadu");
        when(schemes.findByActiveTrue()).thenReturn(List.of(lexicalScheme));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(15L)
                .rawNeed("Student from Tamil Nadu looking for scholarship.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        assertThat(callCount.get()).isEqualTo(1);
        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(2501L);
    }

    @Test
    void crossStateSemanticCandidate_RejectedByJurisdictionFilter() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                """
                {
                  "results": [
                    {"schemeId": 2602, "semanticSimilarity": 0.94},
                    {"schemeId": 2603, "semanticSimilarity": 0.81}
                  ],
                  "embeddingCount": 4703
                }
                """,
                0,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme lexicalTamilNadu = scheme(2601L, "Tamil Nadu Crop Relief", "Agriculture", "farmer;crop", "Tamil Nadu");
        GovernmentScheme semanticKerala = scheme(2602L, "Kerala Paddy Compensation", "Natural Calamity", "paddy;flood", "Kerala");
        GovernmentScheme semanticAllIndia = scheme(2603L, "National Weather Crop Cover", "Risk Coverage", "inundation;harvest", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(lexicalTamilNadu, semanticKerala, semanticAllIndia));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(16L)
                .rawNeed("I am a farmer in Tamil Nadu looking for crop support.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .containsExactly(2603L, 2601L)
                .doesNotContain(2602L);
    }

    @Test
    void intentDomainMismatchSemanticCandidate_RejectedByDomainFilter() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                """
                {
                  "results": [
                    {"schemeId": 2702, "semanticSimilarity": 0.95},
                    {"schemeId": 2703, "semanticSimilarity": 0.72}
                  ],
                  "embeddingCount": 4703
                }
                """,
                0,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme lexicalStudent = scheme(2701L, "College Scholarship Scheme", "Education", "student;scholarship;college", "All India");
        GovernmentScheme semanticFarmerMismatch = scheme(2702L, "Crop Insurance for Paddy", "Agriculture", "farmer;agriculture;crop", "All India");
        GovernmentScheme semanticStudentAid = scheme(2703L, "Higher Studies Tuition Waiver", "Academic Aid", "tuition;hostel", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(lexicalStudent, semanticFarmerMismatch, semanticStudentAid));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(17L)
                .rawNeed("I am a college student needing financial support.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .containsExactly(2703L, 2701L)
                .doesNotContain(2702L);
    }

    @Test
    void mlEnabled_RanksSemanticPriorityOverWeakLexicalAndOrdersUncachedLexicalAfter() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                """
                {
                  "results": [
                    {"schemeId": 2803, "semanticSimilarity": 0.91},
                    {"schemeId": 2801, "semanticSimilarity": 0.42}
                  ],
                  "embeddingCount": 4703
                }
                """,
                0,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme weakLexical = scheme(2801L, "Tamil Nadu Student Scholarship", "Education", "student;scholarship;education", "Tamil Nadu");
        GovernmentScheme uncachedStrongLexical = scheme(2802L, "Tamil Nadu Education Scholarship", "Education", "student;scholarship;education", "Tamil Nadu");
        GovernmentScheme semanticBest = scheme(2803L, "Campus Hostel Reimbursement", "Hostel Welfare", "boarding;lodging", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(uncachedStrongLexical, weakLexical, semanticBest));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(18L)
                .rawNeed("I am a student in Tamil Nadu seeking a scholarship.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(3)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .containsExactly(2803L, 2801L, 2802L);
    }

    @Test
    void aiberaEligibilityEvaluation_UnchangedBySemanticRetrieval() throws Exception {
        GovernmentScheme selectedScheme = GovernmentScheme.builder()
                .id(3278L)
                .schemeName("Central Sector College Scholarship")
                .category("Education")
                .keywords("student;scholarship;education")
                .state("All India")
                .ageMin(18)
                .ageMax(25)
                .incomeMax(450000L)
                .beneficiaryType("STUDENT")
                .documentsRequired("Income Certificate; 12th Marksheet; College Enrollment Certificate")
                .active(true)
                .verified(true)
                .source("MANUAL")
                .build();

        BeneficiaryData beneficiaryData = new BeneficiaryData(
                "MAHITH S", "XXXX-XXXX-1234", "15/06/2006", "Male",
                "Chennai, Tamil Nadu", "Tamil Nadu", new BigDecimal("180000"),
                "Student", true, false, "General",
                "AADHAAR,INCOME_CERTIFICATE,MARKSHEET_12TH,STUDENT_CERTIFICATE",
                null, null, null, null, null, null
        );
        BeneficiaryProfileResponse profile = new BeneficiaryProfileResponse(beneficiaryData, false, List.of());

        BeneficiaryProfileFusionService fusionService = mock(BeneficiaryProfileFusionService.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);

        when(fusionService.fuse(19L)).thenReturn(profile);
        when(workflowSchemes.findByWorkflowId(19L)).thenReturn(List.of(
                WorkflowScheme.builder().id(1L).workflowId(19L).schemeId(3278L).recommended(true).selected(true).build()
        ));
        when(schemes.findById(3278L)).thenReturn(Optional.of(selectedScheme));

        EligibilityRankingService aibera = new EligibilityRankingService(
                fusionService, workflowSchemes, schemes, new ExplainabilityService()
        );
        EligibilityEvaluationResponse baseline = aibera.evaluate(19L);

        // Run hybrid recommendation independently with ML enabled on the same workflowId
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 3278, \"semanticSimilarity\": 0.89}], \"embeddingCount\": 4703}",
                0,
                callCount,
                new AtomicReference<>()
        );
        when(schemes.findByActiveTrue()).thenReturn(List.of(selectedScheme));
        SchemeRecommendationService recommendationService = new SchemeRecommendationService(
                schemes, workflowSchemes, mock(BeneficiaryWorkflowRepository.class),
                new SemanticRetrievalClient(true, baseUrl, 2000, 30)
        );
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(19L)
                .rawNeed("I am a student seeking college scholarship support.").build();
        recommendationService.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        EligibilityEvaluationResponse afterHybridRecommendation = aibera.evaluate(19L);
        assertThat(afterHybridRecommendation).isEqualTo(baseline);
        assertThat(afterHybridRecommendation.status()).isEqualTo(EligibilityStatus.ELIGIBLE);
    }

    @Test
    void workflowApiResponseStructure_UnchangedWithHybridRetrieval() throws Exception {
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder()
                .id(20L)
                .rawNeed("Crop protection for paddy fields")
                .status(WorkflowStatus.SCHEMES_RECOMMENDED)
                .build();
        GovernmentScheme recommended = scheme(2901L, "PM Fasal Bima Yojana", "Agriculture", "crop;insurance", "All India");

        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);

        when(workflows.findById(20L)).thenReturn(Optional.of(workflow));
        when(workflowSchemes.findByWorkflowIdAndRecommendedTrueOrderByIdAsc(20L)).thenReturn(List.of(
                WorkflowScheme.builder().id(1L).workflowId(20L).schemeId(2901L).recommended(true).selected(false).build()
        ));
        when(schemes.findAllById(any())).thenReturn(List.of(recommended));
        when(workflowSchemes.findByWorkflowId(20L)).thenReturn(List.of(
                WorkflowScheme.builder().id(1L).workflowId(20L).schemeId(2901L).recommended(true).selected(false).build()
        ));

        BeneficiaryWorkflowController controller = new BeneficiaryWorkflowController(
                workflows, workflowSchemes, schemes,
                mock(DeterministicIntentService.class), mock(GeminiIntentService.class),
                mock(SchemeRecommendationService.class), mock(SchemeSelectionService.class),
                mock(BeneficiaryProfileFusionService.class), mock(EligibilityRankingService.class)
        );

        WorkflowDetailsResponse response = controller.getWorkflow(20L);
        Map<String, Object> serialized = OBJECT_MAPPER.convertValue(response, new TypeReference<>() {});
        assertThat(serialized.keySet()).containsExactlyInAnyOrder("workflow", "recommendedSchemes");
        assertThat(response.recommendedSchemes()).containsExactly(recommended);
    }

    @Test
    void jurisdictionClassification_CoversAllFourStatusesWithoutSilentConflation() {
        SchemeRecommendationService service = new SchemeRecommendationService(
                mock(GovernmentSchemeRepository.class),
                mock(WorkflowSchemeRepository.class),
                mock(BeneficiaryWorkflowRepository.class)
        );

        assertThat(service.classifyJurisdiction("Tamil Nadu", "Tamil Nadu", "State"))
                .isEqualTo(JurisdictionStatus.IN_STATE_MATCH);
        assertThat(service.classifyJurisdiction("Tamil Nadu", "All India", "Central"))
                .isEqualTo(JurisdictionStatus.CENTRAL_ALL_INDIA);
        assertThat(service.classifyJurisdiction("Tamil Nadu", "", "Central"))
                .isEqualTo(JurisdictionStatus.CENTRAL_ALL_INDIA);
        assertThat(service.classifyJurisdiction("Tamil Nadu", "Kerala", "State"))
                .isEqualTo(JurisdictionStatus.OUT_OF_STATE);
        assertThat(service.classifyJurisdiction("Tamil Nadu", null, "State"))
                .isEqualTo(JurisdictionStatus.UNKNOWN);
        assertThat(service.classifyJurisdiction("Tamil Nadu", "Unknown", null))
                .isEqualTo(JurisdictionStatus.UNKNOWN);
        // When citizen state is unknown, national schemes stay CENTRAL_ALL_INDIA (Tier 0)
        // while state-specific schemes become UNKNOWN (Tier 1) rather than Tier 0 or OUT_OF_STATE
        assertThat(service.classifyJurisdiction(null, "All India", "Central"))
                .isEqualTo(JurisdictionStatus.CENTRAL_ALL_INDIA);
        assertThat(service.classifyJurisdiction(null, "Tamil Nadu", "State"))
                .isEqualTo(JurisdictionStatus.UNKNOWN);
    }

    @Test
    void categorySpecificMatchingAndHealthcareAliasNormalizationWorkWithoutFalseBonuses() {
        SchemeRecommendationService service = new SchemeRecommendationService(
                mock(GovernmentSchemeRepository.class),
                mock(WorkflowSchemeRepository.class),
                mock(BeneficiaryWorkflowRepository.class)
        );

        GovernmentScheme transportScheme = scheme(3001L, "City Metro Smart Card", "Transport & Infrastructure", "metro;commute", "All India");
        WorkflowIntent studentIntent = new WorkflowIntent("Education", "STUDENT", "GENERAL_SUPPORT", List.of("student", "scholarship"));
        SchemeRecommendationService.LexicalAssessment transportAssessment =
                service.assessLexicalRelevance(transportScheme, studentIntent, null, "Need student tuition grant");
        assertThat(transportAssessment.score()).isZero();

        GovernmentScheme healthScheme = scheme(3002L, "Critical Surgery Relief", "Health & Wellness", "medical;hospital;surgery", "Maharashtra");
        WorkflowIntent healthcareIntent = new DeterministicIntentService().deriveIntent(
                "Need financial assistance for major hospital surgery in Maharashtra");
        assertThat(service.matchesNormalizedCategory(healthScheme.getCategory(), healthcareIntent.category(), "", "")).isTrue();
    }

    @Test
    void unknownCitizenState_RanksCentralTier0AheadOfStateSpecificUnknownTier1() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 3101, \"semanticSimilarity\": 0.55}, {\"schemeId\": 3102, \"semanticSimilarity\": 0.90}], \"embeddingCount\": 4703}",
                0,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme allIndia = scheme(3101L, "National College Scholarship", "Education & Learning", "student;scholarship", "All India");
        GovernmentScheme stateSpecific = scheme(3102L, "Maharashtra Higher Education Grant", "Education & Learning", "student;scholarship", "Maharashtra");
        when(schemes.findByActiveTrue()).thenReturn(List.of(stateSpecific, allIndia));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(21L)
                .rawNeed("I am a student seeking college scholarship.").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .containsExactly(3101L, 3102L);
    }

    @Test
    void candidateStarvationPrevention_FiltersOutOfStateBeforeSendingAllowedSchemeIds() throws Exception {
        AtomicReference<String> capturedBody = new AtomicReference<>();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 3202, \"semanticSimilarity\": 0.77}], \"embeddingCount\": 4703}",
                0,
                new AtomicInteger(),
                capturedBody
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme oos = scheme(3201L, "Bihar Health Scheme", "Health & Wellness", "surgery;medical", "Bihar");
        GovernmentScheme inState = scheme(3202L, "Maharashtra Critical Illness Support", "Health & Wellness", "surgery;medical", "Maharashtra");
        GovernmentScheme allIndia = scheme(3203L, "National Medical Aid", "Health & Wellness", "medical;hospital", "All India");
        GovernmentScheme inactive = GovernmentScheme.builder()
                .id(3204L).schemeName("Inactive Medical Fund").category("Health & Wellness")
                .state("Maharashtra").active(false).verified(true).source("MANUAL").build();

        when(schemes.findByActiveTrue()).thenReturn(List.of(oos, inState, allIndia, inactive));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(22L)
                .rawNeed("Need hospital surgery treatment in Maharashtra").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        Map<String, Object> payload = OBJECT_MAPPER.readValue(capturedBody.get(), new TypeReference<>() {});
        @SuppressWarnings("unchecked")
        List<Integer> sentIds = (List<Integer>) payload.get("allowedSchemeIds");
        assertThat(sentIds).containsExactlyInAnyOrder(3202, 3203).doesNotContain(3201, 3204);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .doesNotContain(3201L, 3204L);
    }

    @Test
    void inactiveSchemeReturnedBySemanticService_ExcludedFromRecommendations() throws Exception {
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 3301, \"semanticSimilarity\": 0.95}, {\"schemeId\": 3302, \"semanticSimilarity\": 0.72}], \"embeddingCount\": 4703}",
                0,
                new AtomicInteger(),
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme inactiveReturned = GovernmentScheme.builder()
                .id(3301L).schemeName("Retired Housing Grant").category("Housing & Shelter")
                .state("All India").active(false).verified(true).source("MANUAL").build();
        GovernmentScheme activeScheme = scheme(3302L, "PM Awas Housing Support", "Housing & Shelter", "housing;house", "All India");

        when(schemes.findByActiveTrue()).thenReturn(List.of(activeScheme));
        when(schemes.findAllById(any())).thenReturn(List.of(inactiveReturned));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(23L)
                .rawNeed("Need financial support to build a house").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(3302L);
    }

    @Test
    void wordBoundaryLexicalAndStateExtraction_RejectSubstringFalsePositivesAndPreservePhrases() {
        SchemeRecommendationService service = new SchemeRecommendationService(
                mock(GovernmentSchemeRepository.class),
                mock(WorkflowSchemeRepository.class),
                mock(BeneficiaryWorkflowRepository.class)
        );

        assertThat(service.requestedState("My goal is to fund tuition")).isNull();
        assertThat(service.requestedState("Looking for support in Goa")).isEqualTo("Goa");

        GovernmentScheme scholarship = scheme(3401L, "Merit Scholarship and Entrepreneurship Grant", "Education", "scholarship;student", "All India");
        WorkflowIntent gibberishIntent = new DeterministicIntentService().deriveIntent("quantum spaceship propulsion blueprint xyzzy");
        SchemeRecommendationService.LexicalAssessment assessment =
                service.assessLexicalRelevance(scholarship, gibberishIntent, null, "quantum spaceship propulsion blueprint xyzzy");
        assertThat(assessment.score()).isZero();

        GovernmentScheme pension = scheme(3402L, "Senior Citizen Old Age Pension", "Social Welfare", "senior citizen;old age;pension", "All India");
        WorkflowIntent seniorIntent = new DeterministicIntentService().deriveIntent("senior citizen seeking pension");
        assertThat(service.assessLexicalRelevance(pension, seniorIntent, null, "senior citizen seeking pension").score()).isPositive();
    }

    @Test
    void unrelatedQuery_ReturnsEmptyResultSetWhenBelowSemanticAndLexicalGuards() throws Exception {
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 3501, \"semanticSimilarity\": 0.2417}], \"embeddingCount\": 4703}",
                0,
                new AtomicInteger(),
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme scholarship = scheme(3501L, "National Scholarship and Entrepreneurship", "Education", "scholarship;entrepreneurship", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(scholarship));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(24L)
                .rawNeed("quantum spaceship propulsion blueprint xyzzy").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        verify(workflowSchemes, times(0)).save(any());
        assertThat(workflow.getStatus()).isEqualTo(WorkflowStatus.SCHEMES_RECOMMENDED);
    }

    @Test
    void malformedSemanticResponse_FallsBackToLexicalRecommendations() throws Exception {
        String baseUrl = startSemanticMockServer(
                200,
                "{malformed json",
                0,
                new AtomicInteger(),
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme agriculture = scheme(3601L, "Crop Loss Relief", "Agriculture", "farmer;crop", "All India");
        when(schemes.findByActiveTrue()).thenReturn(List.of(agriculture));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(25L)
                .rawNeed("Farmer facing paddy crop damage").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(3601L);
    }

    @Test
    void deterministicTieBreaking_OrdersByLexicalThenInStateBeforeCentralThenId() throws Exception {
        String baseUrl = startSemanticMockServer(
                200,
                """
                {
                  "results": [
                    {"schemeId": 3703, "semanticSimilarity": 0.80},
                    {"schemeId": 3701, "semanticSimilarity": 0.80},
                    {"schemeId": 3702, "semanticSimilarity": 0.80}
                  ],
                  "embeddingCount": 4703
                }
                """,
                0,
                new AtomicInteger(),
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme allIndiaEqual = scheme(3703L, "Crop Insurance Support", "Agriculture", "farmer;crop", "All India");
        GovernmentScheme tnHigherLexical = scheme(3702L, "Tamil Nadu Crop Relief Fund", "Agriculture", "farmer;crop", "Tamil Nadu");
        GovernmentScheme tnLowerLexical = scheme(3701L, "Regional Harvest Reserve", "Agriculture", "crop", "Tamil Nadu");

        when(schemes.findByActiveTrue()).thenReturn(List.of(allIndiaEqual, tnLowerLexical, tnHigherLexical));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(26L)
                .rawNeed("I am a farmer in Tamil Nadu looking for crop support").build();
        service.recommendSchemes(workflow, new DeterministicIntentService().deriveIntent(workflow.getRawNeed()));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(3)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .containsExactly(3702L, 3703L, 3701L);
    }

    @Test
    void overseasEducationQuery_RecommendsCentralOverseasSchemesAndExcludesDomesticIITStudyInIndiaAndNER() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        String baseUrl = startSemanticMockServer(
                200,
                """
                {
                  "results": [
                    {"schemeId": 2851, "semanticSimilarity": 0.5216},
                    {"schemeId": 1031, "semanticSimilarity": 0.5450},
                    {"schemeId": 2850, "semanticSimilarity": 0.4899},
                    {"schemeId": 2852, "semanticSimilarity": 0.4131}
                  ],
                  "embeddingCount": 4703
                }
                """,
                0,
                new AtomicInteger(),
                requestBody
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme tnIit = GovernmentScheme.builder()
                .id(3963L).schemeName("Scholarships to Students Studying in Central Government Institution like IIT, IIM, IIIT, NIT and Central Universities")
                .category("Education & Learning").state("Tamil Nadu").level("State")
                .description("Financial assistance to students studying at IIT, IIM, NIT in India.")
                .keywords("scholarship,iit,nit").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme studyInIndia = GovernmentScheme.builder()
                .id(4228L).schemeName("Study in India Programme")
                .category("Education & Learning").state("All India").level("Central")
                .eligibility("The applicant should be a foreign national seeking admission in India.")
                .keywords("study in india,foreign").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme nerMerit = GovernmentScheme.builder()
                .id(1430L).schemeName("Financial Support To The Students Of N.E.R For Higher Professional Courses (NEC Merit Scholarship)")
                .category("Education & Learning").state("All India").level("Central")
                .description("Merit scholarship for students of North Eastern Region.")
                .keywords("ner,scholarship").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme nspPg = GovernmentScheme.builder()
                .id(2864L).schemeName("National Scholarship For Post Graduate Studies")
                .category("Education & Learning").state("All India").level("Central")
                .description("Scholarship for regular postgraduate degree.")
                .keywords("scholarship,postgraduate").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme telanganaOverseas = GovernmentScheme.builder()
                .id(728L).schemeName("Chief Minister's Overseas Scholarship Scheme for Minorities")
                .category("Education & Learning").state("Telangana").level("State")
                .description("Overseas scholarship for Telangana minorities.")
                .keywords("overseas,scholarship").active(true).verified(true).source("IMPORTED").build();

        GovernmentScheme nosSc = GovernmentScheme.builder()
                .id(2850L).schemeName("National Overseas Scholarship For Scheduled Caste Etc. Candidates")
                .category("Education & Learning").state("All India").level("Central")
                .description("Scholarship to obtain higher education Masters or PhD in foreign universities abroad.")
                .casteCriteria("[\"SC\"]").incomeMax(800000L).officialLink("https://socialjustice.gov.in/schemes/28")
                .keywords("overseas,scholarship,abroad").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme nosSt = GovernmentScheme.builder()
                .id(2851L).schemeName("National Overseas Scholarship For Scheduled Tribes (ST) Students")
                .category("Education & Learning").state("All India").level("Central")
                .description("Scholarship for ST students pursuing Masters or PhD in foreign universities abroad.")
                .casteCriteria("[\"ST\"]").incomeMax(600000L).officialLink("https://www.myscheme.gov.in/schemes/css-nos-st")
                .keywords("overseas,scholarship,abroad").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme nosSwd = GovernmentScheme.builder()
                .id(2852L).schemeName("National Overseas Scholarship For Students With Disabilities")
                .category("Education & Learning").state("All India").level("Central")
                .description("Scholarship for students with disabilities for Master's or PhD courses from foreign universities.")
                .incomeMax(600000L).disabilityRequired(true).officialLink("https://www.myscheme.gov.in/schemes/nos-swd")
                .keywords("overseas,scholarship,disability").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme loanSub = GovernmentScheme.builder()
                .id(1031L).schemeName("Dr Ambedkar Central Sector Scheme of Interest Subsidy on Educational Loans for Overseas Studies for OBCs")
                .category("Education & Learning").state("All India").level("Central")
                .description("Interest subsidy on educational loans for overseas studies abroad.")
                .casteCriteria("[\"OBC\"]").incomeMax(800000L).officialLink("https://www.myscheme.gov.in/schemes/dacssiselosobcebc")
                .keywords("overseas,interest subsidy,loan").active(true).verified(true).source("IMPORTED").build();

        GovernmentScheme overseasBankDomestic = GovernmentScheme.builder()
                .id(2531L).schemeName("Moovalur Ramamirtham Ammaiyar Higher Education Assurance Scheme")
                .category("Education & Learning").state("Tamil Nadu").level("State")
                .description("Accounts opened in Indian Bank, Canara Bank, Indian Overseas Bank, and SBI for girl students in Tamil Nadu.")
                .keywords("higher education,girl").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme rpfAbroadExcluded = GovernmentScheme.builder()
                .id(3348L).schemeName("Prime Minister's Scholarship Scheme for Railway Protection Force")
                .category("Education & Learning").state("All India").level("Central")
                .eligibility("Students studying abroad are not eligible for this scheme.")
                .keywords("scholarship,rpf").active(true).verified(true).source("IMPORTED").build();

        when(schemes.findByActiveTrue()).thenReturn(List.of(tnIit, studyInIndia, nerMerit, nspPg, telanganaOverseas, overseasBankDomestic, rpfAbroadExcluded, nosSc, nosSt, nosSwd, loanSub));

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows, client);

        String query = "I am a student from Tamil Nadu. I want to pursue higher education in foreign countries, show me the schemes or scholarships given by the government.";
        WorkflowIntent intent = new DeterministicIntentService().deriveIntent(query);
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(9901L).rawNeed(query).build();

        service.recommendSchemes(workflow, intent);

        Map<String, Object> sent = OBJECT_MAPPER.readValue(requestBody.get(), new TypeReference<>() {});
        List<Integer> sentAllowed = (List<Integer>) sent.get("allowedSchemeIds");
        assertThat(sentAllowed).doesNotContain(3963, 4228, 1430, 728, 3348);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(4)).save(captor.capture());
        List<Long> recommendedIds = captor.getAllValues().stream().map(WorkflowScheme::getSchemeId).toList();
        assertThat(recommendedIds)
                .containsExactlyInAnyOrder(2850L, 2851L, 2852L, 1031L)
                .doesNotContain(3963L, 2864L, 4228L, 1430L, 728L, 2531L, 3348L);

        List<RecommendationExplanation> explanations = service.buildExplanations(List.of(nosSc), intent, query);
        assertThat(explanations).hasSize(1);
        assertThat(explanations.get(0).officialSourceUrl()).isEqualTo("https://socialjustice.gov.in/schemes/28");
        assertThat(explanations.get(0).matchReason()).doesNotContain("eligible to receive");
        assertThat(explanations.get(0).unknownAttributesRequiringVerification()).anyMatch(s -> s.contains("category") || s.contains("AIBERA"));
    }

    @Test
    void overseasEducationQuery_WhenNoOverseasSchemesExist_ReturnsZeroInsteadOfDomesticFiller() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme domesticOnly = GovernmentScheme.builder()
                .id(8801L).schemeName("National Scholarship Scheme")
                .category("Education").state("All India").level("Central")
                .description("Scholarship for domestic students in India.")
                .keywords("scholarship,student").active(true).verified(true).source("MANUAL").build();
        when(schemes.findByActiveTrue()).thenReturn(List.of(domesticOnly));

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        String query = "I am a student from Tamil Nadu. I want to pursue higher education in foreign countries.";
        service.recommendSchemes(BeneficiaryWorkflow.builder().id(9902L).rawNeed(query).build(),
                new DeterministicIntentService().deriveIntent(query));

        verify(workflowSchemes, times(0)).save(any());
    }

    @Test
    void crossDomainSubIntentConstraints_ExcludeIncompatibleNearMissSchemes() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme cropIns = GovernmentScheme.builder()
                .id(8901L).schemeName("Crop Insurance Scheme (PMFBY)")
                .category("Agriculture").state("Tamil Nadu").level("State")
                .description("Crop insurance protection against flood and crop loss.")
                .keywords("crop insurance,farmer").active(true).verified(true).source("MANUAL").build();
        GovernmentScheme tractorSub = GovernmentScheme.builder()
                .id(8902L).schemeName("Agricultural Machinery Tractor Subsidy")
                .category("Agriculture").state("Tamil Nadu").level("State")
                .description("Subsidy for purchasing tractor and agricultural equipment.")
                .keywords("tractor,machinery,farmer").active(true).verified(true).source("MANUAL").build();
        when(schemes.findByActiveTrue()).thenReturn(List.of(cropIns, tractorSub));

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        String query = "I am a farmer in Tamil Nadu looking for tractor and agricultural equipment subsidy.";
        service.recommendSchemes(BeneficiaryWorkflow.builder().id(9903L).rawNeed(query).build(),
                new DeterministicIntentService().deriveIntent(query));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(8902L);
    }

    @Test
    void directionAwareRules_ExcludeReturnToIndiaPermanentFacultyTravelDiscontinuedAndPureLoansOnScholarshipQuery() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme ramanujanReturnToIndia = GovernmentScheme.builder()
                .id(3478L).schemeName("Ramanujan Fellowship")
                .category("Education & Learning, Science, IT & Communications").state("All India").level("Central")
                .description("For brilliant Indian scientists and engineers from outside India to take up scientific research positions in India who want to return to India from abroad.")
                .keywords("fellowship,abroad,scientists").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme serbPermanentFaculty = GovernmentScheme.builder()
                .id(3991L).schemeName("SERB International Research Experience")
                .category("Education & Learning").state("All India").level("Central")
                .eligibility("The applicant must hold a permanent position in any Indian research and academic institution.")
                .description("Research exposure abroad for permanent Indian faculty.")
                .keywords("overseas,research").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme inaeTravelGrant = GovernmentScheme.builder()
                .id(1798L).schemeName("INAE Travel Grant Scheme for Engineering Students")
                .category("Education & Learning").state("All India").level("Central")
                .benefits("Reimbursement of 100% of the registration fee and visa fee for conferences abroad.")
                .keywords("travel grant,abroad").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme pureEducationLoan = GovernmentScheme.builder()
                .id(2254L).schemeName("Loan Based Schemes For Safai Karamchari - Education Loan")
                .category("Education & Learning").state("All India").level("Central")
                .description("Provides education loans for study in India and study abroad.")
                .keywords("loan,study abroad").active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme discontinuedPadhoPardesh = GovernmentScheme.builder()
                .id(3011L).schemeName("Padho Pardesh")
                .category("Education & Learning").state("All India").level("Central")
                .description("Interest subsidy on overseas educational loans.")
                .status("DISCONTINUED").availabilityStatus("DISCONTINUED").active(false).verified(true).source("IMPORTED").build();
        GovernmentScheme annalAmbedkarTn = GovernmentScheme.builder()
                .id(4704L).schemeName("Annal Ambedkar Overseas Higher Education Scholarship")
                .category("Education & Learning").state("Tamil Nadu").level("State")
                .description("Tamil Nadu scholarship for SC/ST/SCC students pursuing Masters or PhD in QS Top-1000 foreign universities abroad.")
                .incomeMax(1200000L).casteCriteria("[\"SC\",\"ST\",\"SCC\"]")
                .officialLink("https://www.tnadw.tn.gov.in/scholarships/overseas")
                .availabilityStatus("SUBJECT_TO_NOTIFICATION").active(true).verified(true).source("MANUAL").build();
        GovernmentScheme nosSc = GovernmentScheme.builder()
                .id(2850L).schemeName("National Overseas Scholarship For Scheduled Caste Etc. Candidates")
                .category("Education & Learning").state("All India").level("Central")
                .description("National overseas scholarship for studying abroad at Masters or PhD level.")
                .availabilityStatus("ACTIVE_OPEN").active(true).verified(true).source("IMPORTED").build();

        when(schemes.findByActiveTrue()).thenReturn(List.of(
                ramanujanReturnToIndia, serbPermanentFaculty, inaeTravelGrant, pureEducationLoan, annalAmbedkarTn, nosSc
        ));

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        String query = "I am a student from Tamil Nadu. I want to pursue higher education in foreign countries, show me the schemes or scholarships given by the government.";
        WorkflowIntent intent = new DeterministicIntentService().deriveIntent(query);
        service.recommendSchemes(BeneficiaryWorkflow.builder().id(9904L).rawNeed(query).build(), intent);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        List<Long> recommended = captor.getAllValues().stream().map(WorkflowScheme::getSchemeId).toList();
        assertThat(recommended)
                .containsExactly(4704L, 2850L)
                .doesNotContain(3478L, 3991L, 1798L, 2254L, 3011L);

        List<RecommendationExplanation> exps = service.buildExplanations(List.of(annalAmbedkarTn, discontinuedPadhoPardesh), intent, query);
        assertThat(exps.get(0).verificationStatus()).isEqualTo("VERIFIED");
        assertThat(exps.get(0).availabilityStatus()).isEqualTo("SUBJECT_TO_NOTIFICATION");
        assertThat(exps.get(1).availabilityStatus()).isEqualTo("DISCONTINUED");
    }

    @Test
    void nearDuplicateSchemeNames_DeduplicatedToSingleRecommendationSlot() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme importedPmjay = GovernmentScheme.builder()
                .id(490L).schemeName("Ayushman Bharat - Pradhan Mantri Jan Arogya Yojana")
                .category("Healthcare").state("All India").level("Central")
                .description("Cashless hospital health insurance coverage for families.")
                .keywords("healthcare,hospital,insurance").active(true).verified(false).source("IMPORTED").build();
        GovernmentScheme manualPmjay = GovernmentScheme.builder()
                .id(4694L).schemeName("Ayushman Bharat Pradhan Mantri Jan Arogya Yojana")
                .category("Healthcare").state("All India").level("Central")
                .description("Cashless hospital health insurance coverage.")
                .keywords("healthcare,hospital,insurance").active(true).verified(true).source("MANUAL").build();

        when(schemes.findByActiveTrue()).thenReturn(List.of(importedPmjay, manualPmjay));

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        String query = "Low income family seeking cashless hospital health insurance coverage.";
        service.recommendSchemes(BeneficiaryWorkflow.builder().id(9905L).rawNeed(query).build(),
                new DeterministicIntentService().deriveIntent(query));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
    }

    @Test
    void institutionalAndOfficialOnlySchemes_ExcludedBeforeSemanticRetrievalForIndividualStudents() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        AtomicReference<String> sentBody = new AtomicReference<>();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 2850, \"semanticSimilarity\": 0.78}], \"embeddingCount\": 4704}",
                0,
                callCount,
                sentBody
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme seminarInstitutional = GovernmentScheme.builder()
                .id(3537L)
                .schemeName("Research Study/Seminar (Grant-in-Aid Scheme)")
                .category("Education & Learning")
                .beneficiaryType("University / Institution, Individual")
                .state("All India").level("Central")
                .description("Financial assistance for organizing seminars, workshops and travel outside India.")
                .eligibility("Applicant must be a professional/research institution/organization engaged for at least 3 years. For Travel Grants Assistance, the applicant should be an official of the Central Government.")
                .benefits("Reimbursement of 100% of the registration fee for seminars held outside India.")
                .keywords("overseas,seminar,grant")
                .active(true).verified(true).source("IMPORTED").build();

        GovernmentScheme pmrcHostInstitution = GovernmentScheme.builder()
                .id(3341L)
                .schemeName("Prime Minister Research Chair - For Host Institutions")
                .category("Education & Learning")
                .beneficiaryType("Individual")
                .state("All India").level("Central")
                .description("Fellowship grant routed through Indian host institutions for returning faculty.")
                .eligibility("Eligibility is for Host Institutions inviting overseas scientists.")
                .keywords("overseas,fellowship")
                .active(true).verified(true).source("IMPORTED").build();

        GovernmentScheme vaibhavDiaspora = GovernmentScheme.builder()
                .id(4538L)
                .schemeName("VAIshwik BHArtiya Vaigyanik (VAIBHAV) Fellowship")
                .category("Education & Learning")
                .beneficiaryType("Individual, University / Institution")
                .state("All India").level("Central")
                .description("VAIBHAV Fellowship envisages collaboration between scientists of Indian Diaspora with Indian Higher Educational Institutions.")
                .eligibility("For applicants- VAIBHAV Fellow: NRI, PIO, OCI currently working abroad (but should not be a PhD or Post-doctoral fellow). For host Indian Institutions: Higher Educational Institution.")
                .keywords("overseas,fellowship")
                .active(true).verified(true).source("IMPORTED").build();

        GovernmentScheme domesticFundingOfficers = GovernmentScheme.builder()
                .id(1027L)
                .schemeName("Domestic Funding Of Foreign Training")
                .category("Education & Learning")
                .beneficiaryType("Individual")
                .state("All India").level("Central")
                .description("Objective to upgrade the knowledge & skills of Government officers.")
                .eligibility("All Indian Administrative Service (IAS) Officers / Group A officers.")
                .keywords("foreign,training,officers")
                .active(true).verified(true).source("IMPORTED").build();

        GovernmentScheme nos = GovernmentScheme.builder()
                .id(2850L)
                .schemeName("National Overseas Scholarship For Scheduled Caste Etc. Candidates")
                .category("Education & Learning")
                .beneficiaryType("Individual, Student")
                .state("All India").level("Central")
                .description("Direct overseas higher education scholarship for students studying Masters or PhD abroad.")
                .eligibility("Individual students pursuing Masters or PhD abroad.")
                .keywords("overseas,scholarship,student")
                .active(true).verified(true).source("IMPORTED").build();

        when(schemes.findByActiveTrue()).thenReturn(List.of(seminarInstitutional, pmrcHostInstitution, vaibhavDiaspora, domesticFundingOfficers, nos));

        SchemeRecommendationService service = new SchemeRecommendationService(
                schemes, workflowSchemes, workflows,
                new SemanticRetrievalClient(true, baseUrl, 2000, 30)
        );

        String query = "I am a student from Tamil Nadu. I want to pursue higher education in foreign countries, show me the schemes or scholarships.";
        service.recommendSchemes(
                BeneficiaryWorkflow.builder().id(9906L).rawNeed(query).build(),
                new DeterministicIntentService().deriveIntent(query)
        );

        assertThat(callCount.get()).isEqualTo(1);
        Map<String, Object> payload = OBJECT_MAPPER.readValue(sentBody.get(), new TypeReference<>() {});
        // Confirmed institutional / host-institution / govt-official-only schemes excluded BEFORE semantic retrieval
        assertThat(payload.get("allowedSchemeIds")).isEqualTo(List.of(2850));

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(2850L);
    }

    @Test
    void noMatchAndInsufficientQueries_ReturnZeroSchemesWithExplicitStatusAndClarifications() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        String baseUrl = startSemanticMockServer(
                200,
                "{\"results\": [{\"schemeId\": 5001, \"semanticSimilarity\": 0.41}, {\"schemeId\": 5002, \"semanticSimilarity\": 0.36}], \"embeddingCount\": 4704}",
                0,
                callCount,
                new AtomicReference<>()
        );

        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme genericFellowship = GovernmentScheme.builder()
                .id(5001L).schemeName("National Doctoral Fellowship In Engineering")
                .category("Education & Learning").state("All India").level("Central")
                .description("Fellowship for PhD students in Indian engineering colleges.")
                .keywords("fellowship,engineering,phd")
                .active(true).verified(true).source("IMPORTED").build();
        GovernmentScheme anotherFellowship = GovernmentScheme.builder()
                .id(5002L).schemeName("AICTE Research Promotion Scheme")
                .category("Education & Learning").state("All India").level("Central")
                .description("Research funding for domestic academic engineering institutions.")
                .keywords("fellowship,grant,engineering")
                .active(true).verified(true).source("IMPORTED").build();
        when(schemes.findByActiveTrue()).thenReturn(List.of(genericFellowship, anotherFellowship));

        SchemeRecommendationService service = new SchemeRecommendationService(
                schemes, workflowSchemes, workflows,
                new SemanticRetrievalClient(true, baseUrl, 2000, 30)
        );
        DeterministicIntentService intentService = new DeterministicIntentService();

        // 1) Impossible out-of-catalog query must NOT pad with generic fellowships
        String impossibleQuery = "Seeking nuclear submarine engineering fellowship grant in Antarctica";
        WorkflowIntent impossibleIntent = intentService.deriveIntent(impossibleQuery);
        service.recommendSchemes(BeneficiaryWorkflow.builder().id(9907L).rawNeed(impossibleQuery).build(), impossibleIntent);
        verify(workflowSchemes, times(0)).save(any());

        SchemeRecommendationService.StructuredRecommendationDetails noMatchDetails =
                service.buildStructuredDetails(List.of(), impossibleIntent, impossibleQuery);
        assertThat(noMatchDetails.retrievalStatus()).isEqualTo("NO_RELEVANT_MATCH");
        assertThat(noMatchDetails.clarificationQuestions()).isNotEmpty();

        // 2) Underspecified vague query triggers INSUFFICIENT_QUERY_INFO without calling semantic server
        int callsBefore = callCount.get();
        String vagueQuery = "I need help with schemes";
        WorkflowIntent vagueIntent = intentService.deriveIntent(vagueQuery);
        service.recommendSchemes(BeneficiaryWorkflow.builder().id(9908L).rawNeed(vagueQuery).build(), vagueIntent);
        assertThat(callCount.get()).isEqualTo(callsBefore);
        verify(workflowSchemes, times(0)).save(any());

        SchemeRecommendationService.StructuredRecommendationDetails insufficientDetails =
                service.buildStructuredDetails(List.of(), vagueIntent, vagueQuery);
        assertThat(insufficientDetails.retrievalStatus()).isEqualTo("INSUFFICIENT_QUERY_INFO");
        assertThat(insufficientDetails.clarificationQuestions()).isNotEmpty();
    }

    @Test
    void separatesPrimaryScholarshipsFromAlternativeLoansAndInterestSubsidies() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme interestSubsidy = GovernmentScheme.builder()
                .id(6001L).schemeName("Dr. Ambedkar Central Sector Scheme of Interest Subsidy on Educational Loans for Overseas Studies")
                .category("Education & Learning").state("All India").level("Central")
                .description("Provides interest subsidy on educational loan taken from banks for studying abroad.")
                .keywords("overseas,interest subsidy,education loan,abroad")
                .active(true).verified(true).source("IMPORTED").build();

        GovernmentScheme directScholarship = GovernmentScheme.builder()
                .id(4704L).schemeName("Annal Ambedkar Overseas Higher Education Scholarship")
                .category("Education & Learning").state("Tamil Nadu").level("State")
                .description("Direct overseas scholarship funding tuition and living expenses for study abroad in foreign universities.")
                .keywords("overseas,scholarship,study abroad")
                .active(true).verified(true).source("MANUAL").build();

        when(schemes.findByActiveTrue()).thenReturn(List.of(interestSubsidy, directScholarship));

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        String query = "I am a student from Tamil Nadu seeking overseas higher education scholarship in foreign countries.";
        WorkflowIntent intent = new DeterministicIntentService().deriveIntent(query);
        service.recommendSchemes(BeneficiaryWorkflow.builder().id(9909L).rawNeed(query).build(), intent);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        // Direct scholarship ranked strictly before interest subsidy alternative
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId))
                .containsExactly(4704L, 6001L);

        SchemeRecommendationService.StructuredRecommendationDetails structured =
                service.buildStructuredDetails(List.of(directScholarship, interestSubsidy), intent, query);
        assertThat(structured.retrievalStatus()).isEqualTo("STRONG_RELEVANT");
        assertThat(structured.primarySchemes()).extracting(GovernmentScheme::getId).containsExactly(4704L);
        assertThat(structured.alternativeSchemes()).extracting(GovernmentScheme::getId).containsExactly(6001L);
        assertThat(structured.explanations().get(0).recommendationTier()).isEqualTo("PRIMARY");
        assertThat(structured.explanations().get(1).recommendationTier()).isEqualTo("ALTERNATIVE");
        assertThat(structured.explanations().get(1).tierLabel()).containsIgnoringCase("Alternative");
    }

    private GovernmentScheme scheme(Long id, String name, String category, String keywords, String state) {
        return GovernmentScheme.builder()
                .id(id)
                .schemeName(name)
                .category(category)
                .keywords(keywords)
                .state(state)
                .active(true)
                .verified(true)
                .source("MANUAL")
                .build();
    }
}
