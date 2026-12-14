package com.example.beneficiary_system_v2.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Resilience-safe HTTP client for the isolated Python FastAPI semantic retrieval service.
 *
 * <p>Privacy &amp; Architectural Boundaries:
 * <ul>
 *   <li>Transmits ONLY natural-language {@code need} and bounded {@code topK}.</li>
 *   <li>Never transmits beneficiary profile attributes, demographics, PII, or documents.</li>
 *   <li>Never retries failed calls, never throws on downstream outages, and never impacts startup.</li>
 * </ul>
 */
@Service
public class SemanticRetrievalClient {

    private static final Logger log = LoggerFactory.getLogger(SemanticRetrievalClient.class);
    private static final String RETRIEVE_PATH = "/api/v1/retrieve";
    private static final int MIN_TOP_K = 1;
    private static final int MAX_TOP_K = 100;
    private static final long DEFAULT_TIMEOUT_MS = 2000L;

    private final boolean enabled;
    private final String baseUrl;
    private final long timeoutMs;
    private final int defaultTopK;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SemanticRetrievalClient(
            @Value("${app.ml.enabled:false}") boolean enabled,
            @Value("${app.ml.base-url:http://127.0.0.1:8000}") String baseUrl,
            @Value("${app.ml.timeout-ms:2000}") long timeoutMs,
            @Value("${app.ml.top-k:30}") int defaultTopK
    ) {
        this.enabled = enabled;
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.timeoutMs = timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS;
        this.defaultTopK = clampTopK(defaultTopK);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(this.timeoutMs))
                .build();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getDefaultTopK() {
        return defaultTopK;
    }

    public Optional<SemanticRetrievalResponse> retrieve(String need) {
        return retrieve(need, defaultTopK);
    }

    public Optional<SemanticRetrievalResponse> retrieve(String need, int topK) {
        SemanticSearchOutcome outcome = search(need, topK, null);
        if (!outcome.isSuccess() || outcome.response().results().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(outcome.response());
    }

    public SemanticSearchOutcome search(String need, Collection<Long> allowedSchemeIds) {
        return search(need, defaultTopK, allowedSchemeIds);
    }

    public SemanticSearchOutcome search(String need, int topK, Collection<Long> allowedSchemeIds) {
        if (!enabled) {
            log.debug("Semantic retrieval is disabled (app.ml.enabled=false).");
            return SemanticSearchOutcome.disabled();
        }
        if (need == null || need.isBlank()) {
            log.debug("Skipping semantic retrieval for blank query need.");
            return SemanticSearchOutcome.success(new SemanticRetrievalResponse(List.of(), 0));
        }
        if (baseUrl.isBlank()) {
            log.warn("Semantic retrieval base URL is blank; returning failure.");
            return SemanticSearchOutcome.failure("Blank semantic retrieval base URL");
        }
        if (topK < MIN_TOP_K || topK > MAX_TOP_K) {
            log.warn("Invalid topK={} (must be between {} and {}); returning failure.", topK, MIN_TOP_K, MAX_TOP_K);
            return SemanticSearchOutcome.failure("Invalid topK=" + topK);
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("need", need.trim());
            payload.put("topK", topK);
            if (allowedSchemeIds != null && !allowedSchemeIds.isEmpty()) {
                Set<Long> cleanIds = new LinkedHashSet<>();
                for (Long id : allowedSchemeIds) {
                    if (id != null && id > 0) {
                        cleanIds.add(id);
                    }
                }
                if (!cleanIds.isEmpty()) {
                    payload.put("allowedSchemeIds", List.copyOf(cleanIds));
                }
            }

            String requestBody = objectMapper.writeValueAsString(payload);
            URI endpoint = URI.create(baseUrl + RETRIEVE_PATH);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(endpoint)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .timeout(Duration.ofMillis(timeoutMs))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                log.warn("Semantic retrieval service returned HTTP {} — falling back safely.", response.statusCode());
                return SemanticSearchOutcome.failure("HTTP " + response.statusCode());
            }

            Optional<SemanticRetrievalResponse> parsed = parseAndValidateResponseAllowingEmpty(response.body());
            return parsed.map(SemanticSearchOutcome::success)
                    .orElseGet(() -> SemanticSearchOutcome.failure("Invalid semantic response payload"));

        } catch (HttpTimeoutException e) {
            log.warn("Semantic retrieval timed out after {} ms ({}) — falling back safely.", timeoutMs, e.getMessage());
            return SemanticSearchOutcome.failure("Timeout after " + timeoutMs + " ms");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Semantic retrieval interrupted — falling back safely.");
            return SemanticSearchOutcome.failure("Interrupted");
        } catch (IOException | IllegalArgumentException e) {
            log.warn("Semantic retrieval failed ({}) — falling back safely.", e.getMessage());
            return SemanticSearchOutcome.failure(e.getClass().getSimpleName() + ": " + e.getMessage());
        } catch (Exception e) {
            log.warn("Unexpected semantic retrieval error ({}) — falling back safely.", e.getMessage());
            return SemanticSearchOutcome.failure(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private Optional<SemanticRetrievalResponse> parseAndValidateResponseAllowingEmpty(String body) {
        if (body == null || body.isBlank()) {
            log.warn("Semantic retrieval returned empty response body.");
            return Optional.empty();
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (Exception e) {
            log.warn("Semantic retrieval returned malformed JSON: {}", e.getMessage());
            return Optional.empty();
        }

        if (root == null || !root.isObject()) {
            log.warn("Semantic retrieval response root is not a JSON object.");
            return Optional.empty();
        }

        JsonNode resultsNode = root.get("results");
        JsonNode embeddingCountNode = root.get("embeddingCount");
        if (resultsNode == null || !resultsNode.isArray()
                || embeddingCountNode == null || !embeddingCountNode.isIntegralNumber()) {
            log.warn("Semantic retrieval response missing required fields 'results' or 'embeddingCount'.");
            return Optional.empty();
        }

        int embeddingCount = embeddingCountNode.asInt();
        if (embeddingCount < 0) {
            log.warn("Semantic retrieval response had negative embeddingCount={}.", embeddingCount);
            return Optional.empty();
        }

        List<SemanticCandidate> candidates = new ArrayList<>();
        for (JsonNode item : resultsNode) {
            if (item == null || !item.isObject()) {
                log.warn("Semantic retrieval candidate item is not a JSON object.");
                return Optional.empty();
            }

            JsonNode idNode = item.get("schemeId");
            JsonNode simNode = item.get("semanticSimilarity");

            if (idNode == null || !idNode.isIntegralNumber()
                    || simNode == null || !simNode.isNumber()) {
                log.warn("Semantic retrieval candidate missing valid 'schemeId' or numeric 'semanticSimilarity'.");
                return Optional.empty();
            }

            long schemeId = idNode.asLong();
            if (schemeId <= 0) {
                log.warn("Semantic retrieval candidate had non-positive schemeId={}.", schemeId);
                return Optional.empty();
            }

            double similarity = simNode.asDouble();
            if (!Double.isFinite(similarity) || similarity < -1.0 || similarity > 1.0) {
                log.warn("Semantic retrieval candidate schemeId={} had invalid similarity={}.", schemeId, similarity);
                return Optional.empty();
            }

            candidates.add(new SemanticCandidate(schemeId, similarity));
        }

        if (candidates.isEmpty()) {
            log.info("Semantic retrieval returned an empty candidate list.");
        }

        return Optional.of(new SemanticRetrievalResponse(List.copyOf(candidates), embeddingCount));
    }

    private static String normalizeBaseUrl(String rawBaseUrl) {
        if (rawBaseUrl == null || rawBaseUrl.isBlank()) {
            return "";
        }
        String trimmed = rawBaseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static int clampTopK(int topK) {
        if (topK < MIN_TOP_K) return MIN_TOP_K;
        if (topK > MAX_TOP_K) return MAX_TOP_K;
        return topK;
    }
}
