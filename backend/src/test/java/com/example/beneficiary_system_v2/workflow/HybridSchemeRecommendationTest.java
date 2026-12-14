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
