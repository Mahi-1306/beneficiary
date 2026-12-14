package com.example.beneficiary_system_v2.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SemanticRetrievalClientTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private String startServer(int statusCode, String responseBody, long delayMs,
                               AtomicInteger requestCounter, AtomicReference<String> capturedBody,
                               AtomicReference<String> capturedPath) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/retrieve", exchange -> {
            requestCounter.incrementAndGet();
            capturedPath.set(exchange.getRequestURI().getPath());
            byte[] reqBytes = exchange.getRequestBody().readAllBytes();
            capturedBody.set(new String(reqBytes, StandardCharsets.UTF_8));

            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            byte[] respBytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statusCode, respBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(respBytes);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void successfulHttpResponse_ReturnsValidatedResponse() throws Exception {
        AtomicInteger count = new AtomicInteger();
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<String> path = new AtomicReference<>();
        String json = """
                {
                  "results": [
                    {"schemeId": 4699, "semanticSimilarity": 0.398517}
                  ],
                  "embeddingCount": 4703
                }
                """;
        String baseUrl = startServer(200, json, 0, count, body, path);

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        Optional<SemanticRetrievalResponse> result = client.retrieve("Heavy rain destroyed my paddy crop.");

        assertThat(count.get()).isEqualTo(1);
        assertThat(path.get()).isEqualTo("/api/v1/retrieve");
        assertThat(result).isPresent();
        assertThat(result.get().embeddingCount()).isEqualTo(4703);
        assertThat(result.get().results()).containsExactly(new SemanticCandidate(4699L, 0.398517));
    }

    @Test
    void multipleSemanticCandidates_PreservesAllCandidatesInOrder() throws Exception {
        AtomicInteger count = new AtomicInteger();
        String json = """
                {
                  "results": [
                    {"schemeId": 4693, "semanticSimilarity": 0.611005},
                    {"schemeId": 1310, "semanticSimilarity": 0.489016},
                    {"schemeId": 1262, "semanticSimilarity": 0.488723}
                  ],
                  "embeddingCount": 4703
                }
                """;
        String baseUrl = startServer(200, json, 0, count, new AtomicReference<>(), new AtomicReference<>());

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 3);
        Optional<SemanticRetrievalResponse> result = client.retrieve("I need financial support for my college education.");

        assertThat(result).isPresent();
        assertThat(result.get().results()).containsExactly(
                new SemanticCandidate(4693L, 0.611005),
                new SemanticCandidate(1310L, 0.489016),
                new SemanticCandidate(1262L, 0.488723)
        );
    }

    @Test
    void emptyCandidateList_HandledSafelyAsEmptyOptional() throws Exception {
        AtomicInteger count = new AtomicInteger();
        String json = """
                {
                  "results": [],
                  "embeddingCount": 4703
                }
                """;
        String baseUrl = startServer(200, json, 0, count, new AtomicReference<>(), new AtomicReference<>());

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        Optional<SemanticRetrievalResponse> result = client.retrieve("unrelated query");

        assertThat(count.get()).isEqualTo(1);
        assertThat(result).isEmpty();
    }

    @Test
    void http500Error_ReturnsEmptyWithoutRetrying() throws Exception {
        AtomicInteger count = new AtomicInteger();
        String baseUrl = startServer(500, "{\"detail\":\"Internal error\"}", 0, count, new AtomicReference<>(), new AtomicReference<>());

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        Optional<SemanticRetrievalResponse> result = client.retrieve("farmer crop loss");

        assertThat(result).isEmpty();
        assertThat(count.get()).isEqualTo(1);
    }

    @Test
    void connectionFailure_ReturnsEmptyGracefully() throws Exception {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            unusedPort = socket.getLocalPort();
        }

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, "http://127.0.0.1:" + unusedPort, 500, 30);
        Optional<SemanticRetrievalResponse> result = client.retrieve("college scholarship");

        assertThat(result).isEmpty();
    }

    @Test
    void requestTimeout_ReturnsEmptyWithoutRetrying() throws Exception {
        AtomicInteger count = new AtomicInteger();
        String json = """
                {
                  "results": [{"schemeId": 4699, "semanticSimilarity": 0.4}],
                  "embeddingCount": 4703
                }
                """;
        String baseUrl = startServer(200, json, 600, count, new AtomicReference<>(), new AtomicReference<>());

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 150, 30);
        Optional<SemanticRetrievalResponse> result = client.retrieve("elderly pension");

        assertThat(result).isEmpty();
        assertThat(count.get()).isEqualTo(1);
    }

    @Test
    void malformedJsonAndMissingFields_ReturnsEmptySafely() throws Exception {
        AtomicInteger count = new AtomicInteger();
        String baseUrl = startServer(200, "{not valid json", 0, count, new AtomicReference<>(), new AtomicReference<>());
        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        assertThat(client.retrieve("crop subsidy")).isEmpty();

        server.stop(0);
        baseUrl = startServer(200, "{\"results\": [{\"schemeId\": 10, \"semanticSimilarity\": 0.5}]}", 0,
                count, new AtomicReference<>(), new AtomicReference<>());
        client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
        assertThat(client.retrieve("crop subsidy")).isEmpty();
    }

    @Test
    void invalidSimilarityOrSchemeId_ReturnsEmptySafely() throws Exception {
        String[] badResponses = {
                "{\"results\": [{\"schemeId\": 4699, \"semanticSimilarity\": 1.25}], \"embeddingCount\": 4703}",
                "{\"results\": [{\"schemeId\": 4699, \"semanticSimilarity\": -1.05}], \"embeddingCount\": 4703}",
                "{\"results\": [{\"schemeId\": 4699, \"semanticSimilarity\": \"NaN\"}], \"embeddingCount\": 4703}",
                "{\"results\": [{\"schemeId\": 0, \"semanticSimilarity\": 0.50}], \"embeddingCount\": 4703}",
                "{\"results\": [{\"schemeId\": -5, \"semanticSimilarity\": 0.50}], \"embeddingCount\": 4703}"
        };

        for (String badJson : badResponses) {
            if (server != null) {
                server.stop(0);
            }
            String baseUrl = startServer(200, badJson, 0, new AtomicInteger(), new AtomicReference<>(), new AtomicReference<>());
            SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 30);
            assertThat(client.retrieve("scholarship support"))
                    .as("Expected empty Optional for payload: %s", badJson)
                    .isEmpty();
        }
    }

    @Test
    void featureDisabled_NeverCallsHttpEndpoint() throws Exception {
        AtomicInteger count = new AtomicInteger();
        String json = "{\"results\": [{\"schemeId\": 1, \"semanticSimilarity\": 0.8}], \"embeddingCount\": 4703}";
        String baseUrl = startServer(200, json, 0, count, new AtomicReference<>(), new AtomicReference<>());

        SemanticRetrievalClient client = new SemanticRetrievalClient(false, baseUrl, 2000, 30);
        Optional<SemanticRetrievalResponse> result = client.retrieve("I need crop insurance");

        assertThat(client.isEnabled()).isFalse();
        assertThat(result).isEmpty();
        assertThat(count.get()).isZero();
    }

    @Test
    void outgoingRequest_ContainsOnlyNeedAndTopK_NoSensitiveFields() throws Exception {
        AtomicInteger count = new AtomicInteger();
        AtomicReference<String> body = new AtomicReference<>();
        String json = "{\"results\": [{\"schemeId\": 4693, \"semanticSimilarity\": 0.61}], \"embeddingCount\": 4703}";
        String baseUrl = startServer(200, json, 0, count, body, new AtomicReference<>());

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 25);
        client.retrieve("  financial support for college education  ");

        assertThat(body.get()).isNotBlank();
        Map<String, Object> parsed = OBJECT_MAPPER.readValue(body.get(), new TypeReference<>() {});
        assertThat(parsed.keySet()).containsExactlyInAnyOrder("need", "topK");
        assertThat(parsed.get("need")).isEqualTo("financial support for college education");
        assertThat(parsed.get("topK")).isEqualTo(25);
    }

    @Test
    void search_DistinguishesEmptySuccessFromFailureAndDisabled() throws Exception {
        String emptyUrl = startServer(
                200,
                "{\"results\": [], \"embeddingCount\": 4703}",
                0,
                new AtomicInteger(),
                new AtomicReference<>(),
                new AtomicReference<>()
        );
        SemanticRetrievalClient enabledClient = new SemanticRetrievalClient(true, emptyUrl, 2000, 100);
        SemanticSearchOutcome emptyOutcome = enabledClient.search("quantum spaceship", java.util.List.of(10L, 20L));
        assertThat(emptyOutcome.status()).isEqualTo(SemanticSearchOutcome.Status.SUCCESS);
        assertThat(emptyOutcome.response().results()).isEmpty();

        server.stop(0);
        String errorUrl = startServer(500, "{\"detail\":\"boom\"}", 0, new AtomicInteger(), new AtomicReference<>(), new AtomicReference<>());
        SemanticSearchOutcome errorOutcome = new SemanticRetrievalClient(true, errorUrl, 2000, 100)
                .search("student scholarship", java.util.List.of(10L, 20L));
        assertThat(errorOutcome.status()).isEqualTo(SemanticSearchOutcome.Status.FAILURE);

        SemanticSearchOutcome disabledOutcome = new SemanticRetrievalClient(false, errorUrl, 2000, 100)
                .search("student scholarship", java.util.List.of(10L, 20L));
        assertThat(disabledOutcome.status()).isEqualTo(SemanticSearchOutcome.Status.DISABLED);
    }

    @Test
    void search_WithAllowedSchemeIds_SendsOnlyNeedTopKAndAllowedSchemeIds() throws Exception {
        AtomicReference<String> body = new AtomicReference<>();
        String json = "{\"results\": [{\"schemeId\": 3926, \"semanticSimilarity\": 0.72}], \"embeddingCount\": 4703}";
        String baseUrl = startServer(200, json, 0, new AtomicInteger(), body, new AtomicReference<>());

        SemanticRetrievalClient client = new SemanticRetrievalClient(true, baseUrl, 2000, 100);
        SemanticSearchOutcome outcome = client.search("college tuition fee waiver", java.util.List.of(3926L, 4693L, 3926L));

        assertThat(outcome.isSuccess()).isTrue();
        Map<String, Object> parsed = OBJECT_MAPPER.readValue(body.get(), new TypeReference<>() {});
        assertThat(parsed.keySet()).containsExactlyInAnyOrder("need", "topK", "allowedSchemeIds");
        assertThat(parsed.get("topK")).isEqualTo(100);
        assertThat(parsed.get("allowedSchemeIds")).isEqualTo(java.util.List.of(3926, 4693));
    }
}
