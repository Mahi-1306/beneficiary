package com.example.beneficiary_system_v2.ai;

import com.example.beneficiary_system_v2.workflow.BeneficiaryWorkflow;
import com.example.beneficiary_system_v2.workflow.BeneficiaryWorkflowController;
import com.example.beneficiary_system_v2.workflow.BeneficiaryWorkflowRepository;
import com.example.beneficiary_system_v2.workflow.CreateWorkflowRequest;
import com.example.beneficiary_system_v2.workflow.DeterministicIntentService;
import com.example.beneficiary_system_v2.workflow.SchemeRecommendationService;
import com.example.beneficiary_system_v2.workflow.SchemeSelectionService;
import com.example.beneficiary_system_v2.workflow.WorkflowStatus;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import com.example.beneficiary_system_v2.workflow.WorkflowSchemeRepository;
import com.example.beneficiary_system_v2.algorithm.EligibilityRankingService;
import com.example.beneficiary_system_v2.document.BeneficiaryProfileFusionService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VoiceTranscriptionClientTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private String startMockFastApi(int status, String body, long delayMs, AtomicReference<String> capturedBody) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/transcribe", exchange -> {
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] resp = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void transcribeSuccess_ReturnsOriginalAndNormalizedEnglishWithoutAsrConfidenceLeak() throws Exception {
        AtomicReference<String> body = new AtomicReference<>();
        String json = """
                {
                  "originalText": "நான் தமிழ்நாடு விவசாயி",
                  "normalizedEnglishText": "I am a farmer in Tamil Nadu looking for crop insurance.",
                  "detectedLanguage": "ta",
                  "requestedLanguage": "ta",
                  "languageProbability": 0.99,
                  "durationSeconds": 4.2,
                  "inferenceLatencyMs": 4200.5,
                  "normalizationApplied": true,
                  "normalizationMethod": "WHISPER_TRANSLATE_PLUS_ENTITY_GUARD",
                  "preservedEntities": ["Tamil Nadu", "farmer agriculture"],
                  "needsManualVerification": true,
                  "modelName": "faster-whisper-base-int8",
                  "fallbackUsed": true,
                  "ambiguityWarnings": ["Low language confidence (43%)"]
                }
                """;
        String url = startMockFastApi(200, json, 0, body);
        VoiceTranscriptionClient client = new VoiceTranscriptionClient(true, url, 5000, 1024 * 1024);

        MockMultipartFile audio = new MockMultipartFile("audio", "voice.webm", "audio/webm", new byte[]{1, 2, 3, 4});
        VoiceTranscriptionResponse resp = client.transcribe(audio, "ta", true);

        assertThat(resp.originalText()).isEqualTo("நான் தமிழ்நாடு விவசாயி");
        assertThat(resp.normalizedEnglishText()).contains("Tamil Nadu").contains("farmer");
        assertThat(resp.detectedLanguage()).isEqualTo("ta");
        assertThat(resp.normalizationApplied()).isTrue();
        assertThat(resp.modelName()).isEqualTo("faster-whisper-base-int8");
        assertThat(resp.fallbackUsed()).isTrue();
        assertThat(resp.ambiguityWarnings()).containsExactly("Low language confidence (43%)");
        assertThat(resp.preservedEntities()).containsExactly("Tamil Nadu", "farmer agriculture");
        assertThat(body.get()).contains("name=\"language\"\r\n\r\nta");
    }

    @Test
    void transcribeRejectsInvalidExtensionEmptyFileAndUnsupportedLanguage() {
        VoiceTranscriptionClient client = new VoiceTranscriptionClient(true, "http://127.0.0.1:8000", 2000, 1024);

        MockMultipartFile empty = new MockMultipartFile("audio", "a.wav", "audio/wav", new byte[0]);
        assertThatThrownBy(() -> client.transcribe(empty, "en", true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        MockMultipartFile badExt = new MockMultipartFile("audio", "a.exe", "application/octet-stream", new byte[]{1, 2});
        assertThatThrownBy(() -> client.transcribe(badExt, "en", true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        MockMultipartFile valid = new MockMultipartFile("audio", "a.wav", "audio/wav", new byte[]{1, 2, 3});
        assertThatThrownBy(() -> client.transcribe(valid, "de", true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void transcribeServiceDownAndTimeoutReturnGracefulServiceErrors() throws Exception {
        int deadPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            deadPort = socket.getLocalPort();
        }
        VoiceTranscriptionClient offlineClient = new VoiceTranscriptionClient(true, "http://127.0.0.1:" + deadPort, 1000, 1024);
        MockMultipartFile audio = new MockMultipartFile("audio", "q.wav", "audio/wav", new byte[]{1, 2, 3});

        assertThatThrownBy(() -> offlineClient.transcribe(audio, "en", true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        String slowUrl = startMockFastApi(200, "{}", 500, new AtomicReference<>());
        VoiceTranscriptionClient timeoutClient = new VoiceTranscriptionClient(true, slowUrl, 100, 1024);
        assertThatThrownBy(() -> timeoutClient.transcribe(audio, "en", true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT));

        server.stop(0);
        server = null;
        String oomUrl = startMockFastApi(503, "{\"detail\":\"Insufficient system memory to load speech model (tried 'small' and fallback 'base').\"}", 0, new AtomicReference<>());
        VoiceTranscriptionClient oomClient = new VoiceTranscriptionClient(true, oomUrl, 2000, 1024);
        assertThatThrownBy(() -> oomClient.transcribe(audio, "en", true))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(rse.getReason()).contains("Insufficient system memory");
                });
    }

    @Test
    void voiceWorkflowCreation_ReusesSameIntentAndRecommendationPipelinePreservingOriginalNeed() {
        BeneficiaryWorkflowRepository workflowRepo = mock(BeneficiaryWorkflowRepository.class);
        WorkflowSchemeRepository workflowSchemeRepo = mock(WorkflowSchemeRepository.class);
        GovernmentSchemeRepository schemeRepo = mock(GovernmentSchemeRepository.class);
        GeminiIntentService gemini = mock(GeminiIntentService.class);
        SchemeRecommendationService recommender = mock(SchemeRecommendationService.class);
        SchemeSelectionService selector = mock(SchemeSelectionService.class);
        BeneficiaryProfileFusionService fusion = mock(BeneficiaryProfileFusionService.class);
        EligibilityRankingService aibera = mock(EligibilityRankingService.class);

        when(workflowRepo.save(any(BeneficiaryWorkflow.class))).thenAnswer(inv -> {
            BeneficiaryWorkflow wf = inv.getArgument(0);
            wf.setId(999L);
            wf.setStatus(WorkflowStatus.SCHEMES_RECOMMENDED);
            return wf;
        });
        when(workflowRepo.findById(999L)).thenAnswer(inv -> Optional.of(BeneficiaryWorkflow.builder()
                .id(999L)
                .rawNeed("I am a farmer in Tamil Nadu looking for crop insurance")
                .originalNeed("நான் தமிழ்நாடு விவசாயி")
                .inputMode("VOICE")
                .spokenLanguage("ta")
                .intentJson("{\"category\":\"Agriculture\"}")
                .status(WorkflowStatus.SCHEMES_RECOMMENDED)
                .build()));

        BeneficiaryWorkflowController controller = new BeneficiaryWorkflowController(
                workflowRepo,
                workflowSchemeRepo,
                schemeRepo,
                new DeterministicIntentService(),
                gemini,
                recommender,
                selector,
                fusion,
                aibera
        );

        CreateWorkflowRequest req = new CreateWorkflowRequest(
                "I am a farmer in Tamil Nadu looking for crop insurance",
                "நான் தமிழ்நாடு விவசாயி",
                "VOICE",
                "ta"
        );
        BeneficiaryWorkflow created = controller.createWorkflow(req);

        ArgumentCaptor<BeneficiaryWorkflow> savedCaptor = ArgumentCaptor.forClass(BeneficiaryWorkflow.class);
        verify(workflowRepo).save(savedCaptor.capture());
        assertThat(savedCaptor.getValue().getRawNeed()).contains("Tamil Nadu").contains("crop insurance");
        assertThat(savedCaptor.getValue().getOriginalNeed()).isEqualTo("நான் தமிழ்நாடு விவசாயி");
        assertThat(savedCaptor.getValue().getInputMode()).isEqualTo("VOICE");
        assertThat(savedCaptor.getValue().getSpokenLanguage()).isEqualTo("ta");
        verify(recommender).recommendSchemes(any(BeneficiaryWorkflow.class), any());
        assertThat(created.getId()).isEqualTo(999L);
    }
}
