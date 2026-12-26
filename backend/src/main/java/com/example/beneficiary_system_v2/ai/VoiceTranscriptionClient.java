package com.example.beneficiary_system_v2.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Resilience- and privacy-preserving HTTP client delegating citizen speech audio
 * to the local FastAPI faster-whisper transcription endpoint.
 */
@Service
public class VoiceTranscriptionClient {

    private static final Logger log = LoggerFactory.getLogger(VoiceTranscriptionClient.class);
    private static final String TRANSCRIBE_PATH = "/api/v1/transcribe";
    private static final Set<String> SUPPORTED_LANGUAGES = Set.of("auto", "en", "ta", "hi", "ta-en");
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("webm", "wav", "mp3", "ogg", "oga", "m4a", "mp4", "flac");
    private static final long DEFAULT_TIMEOUT_MS = 65_000L;
    private static final long DEFAULT_MAX_BYTES = 10L * 1024L * 1024L;

    private final boolean enabled;
    private final String baseUrl;
    private final long timeoutMs;
    private final long maxFileBytes;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public VoiceTranscriptionClient(
            @Value("${app.voice.enabled:true}") boolean enabled,
            @Value("${app.voice.base-url:${app.ml.base-url:http://127.0.0.1:8000}}") String baseUrl,
            @Value("${app.voice.timeout-ms:65000}") long timeoutMs,
            @Value("${app.voice.max-file-bytes:10485760}") long maxFileBytes
    ) {
        this.enabled = enabled;
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.timeoutMs = timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS;
        this.maxFileBytes = maxFileBytes > 0 ? maxFileBytes : DEFAULT_MAX_BYTES;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(this.timeoutMs, 5000L)))
                .build();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public VoiceTranscriptionResponse transcribe(MultipartFile audioFile, String language, boolean translateToEnglish) {
        if (!enabled) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Voice transcription is disabled. Please type your need manually."
            );
        }
        if (audioFile == null || audioFile.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A non-empty audio recording is required.");
        }
        if (audioFile.getSize() > maxFileBytes) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Audio file exceeds the maximum allowed size of " + (maxFileBytes / (1024 * 1024)) + " MB."
            );
        }

        String normalizedLang = (language == null || language.isBlank())
                ? "auto"
                : language.trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_LANGUAGES.contains(normalizedLang)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported speech language '" + normalizedLang + "'. Choose auto, en, ta, hi, or ta-en."
            );
        }

        String originalName = sanitizeFilename(audioFile.getOriginalFilename());
        String ext = extractExtension(originalName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported audio format '." + ext + "'. Supported formats: WebM, WAV, MP3, OGG, M4A."
            );
        }

        byte[] audioBytes;
        try {
            audioBytes = audioFile.getBytes();
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read uploaded audio recording.");
        }

        return sendMultipartToFastApi(audioBytes, originalName, audioFile.getContentType(), normalizedLang, translateToEnglish);
    }

    VoiceTranscriptionResponse sendMultipartToFastApi(
            byte[] audioBytes,
            String filename,
            String contentType,
            String language,
            boolean translateToEnglish
    ) {
        if (baseUrl.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Speech service URL is not configured. Please type your need manually."
            );
        }

        String boundary = "SmartBenefitVoiceBoundary-" + UUID.randomUUID();
        byte[] multipartBody = buildMultipartPayload(boundary, audioBytes, filename, contentType, language, translateToEnglish);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + TRANSCRIBE_PATH))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .header("Accept", "application/json")
                    .timeout(Duration.ofMillis(timeoutMs))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 400 || status == 422) {
                String detail = extractDetail(response.body(), "Invalid audio recording. Please record again.");
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, detail);
            }
            if (status == 504) {
                throw new ResponseStatusException(
                        HttpStatus.GATEWAY_TIMEOUT,
                        "Speech recognition timed out. Please try a shorter recording or type manually."
                );
            }
            if (status == 503 || status == 500 || status == 502) {
                log.warn("Voice transcription service returned HTTP {}", status);
                String detail = extractDetail(
                        response.body(),
                        "Speech recognition service is currently unavailable. Please type your need manually."
                );
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, detail);
            }
            if (status != 200) {
                log.warn("Voice transcription service returned HTTP {}", status);
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Speech recognition service is currently unavailable. Please type your need manually."
                );
            }

            VoiceTranscriptionResponse parsed = parseResponse(response.body());
            log.info("[VOICE PROXY] lang={} durationSec={} latencyMs={}",
                    parsed.detectedLanguage(), parsed.durationSeconds(), parsed.inferenceLatencyMs());
            return parsed;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (HttpTimeoutException ex) {
            log.warn("Voice transcription timed out after {} ms", timeoutMs);
            throw new ResponseStatusException(
                    HttpStatus.GATEWAY_TIMEOUT,
                    "Speech recognition timed out. Please try a shorter recording or type manually."
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Speech transcription was interrupted. Please try again."
            );
        } catch (IOException | IllegalArgumentException ex) {
            log.warn("Voice transcription service unreachable: {}", ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Voice recognition service is currently offline. Please type your need manually."
            );
        }
    }

    private VoiceTranscriptionResponse parseResponse(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            if (root == null || !root.isObject() || !root.has("originalText") || !root.has("normalizedEnglishText")) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Malformed response from speech service.");
            }
            List<String> entities = new ArrayList<>();
            JsonNode entNode = root.get("preservedEntities");
            if (entNode != null && entNode.isArray()) {
                entNode.forEach(item -> entities.add(item.asText()));
            }
            List<String> warnings = new ArrayList<>();
            JsonNode warnNode = root.get("ambiguityWarnings");
            if (warnNode != null && warnNode.isArray()) {
                warnNode.forEach(item -> warnings.add(item.asText()));
            }
            return new VoiceTranscriptionResponse(
                    root.path("originalText").asText(""),
                    root.path("normalizedEnglishText").asText(""),
                    root.path("detectedLanguage").asText("auto"),
                    root.path("requestedLanguage").asText("auto"),
                    root.path("durationSeconds").asDouble(0.0),
                    root.path("inferenceLatencyMs").asDouble(0.0),
                    root.path("normalizationApplied").asBoolean(false),
                    root.path("normalizationMethod").asText("UNKNOWN"),
                    List.copyOf(entities),
                    root.path("needsManualVerification").asBoolean(false),
                    root.path("modelName").asText("faster-whisper"),
                    root.path("fallbackUsed").asBoolean(false),
                    List.copyOf(warnings)
            );
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not parse speech recognition response.");
        }
    }

    private String extractDetail(String body, String fallback) {
        if (body == null || body.isBlank()) return fallback;
        try {
            JsonNode node = objectMapper.readTree(body);
            if (node != null && node.hasNonNull("detail")) {
                return node.get("detail").asText(fallback);
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private static byte[] buildMultipartPayload(
            String boundary,
            byte[] audioBytes,
            String filename,
            String contentType,
            String language,
            boolean translateToEnglish
    ) {
        String safeMime = (contentType == null || contentType.isBlank()) ? "audio/webm" : contentType.replaceAll("[\\r\\n]", "");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Disposition: form-data; name=\"audio\"; filename=\"" + filename + "\"\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Type: " + safeMime + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(audioBytes);
            out.write("\r\n".getBytes(StandardCharsets.UTF_8));

            writeFormField(out, boundary, "language", language);
            writeFormField(out, boundary, "translateToEnglish", Boolean.toString(translateToEnglish));
            out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to assemble voice multipart payload.", ex);
        }
    }

    private static void writeFormField(ByteArrayOutputStream out, String boundary, String name, String value) throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    private static String sanitizeFilename(String raw) {
        String base = (raw == null || raw.isBlank()) ? "recording.webm" : raw.replaceAll("[^a-zA-Z0-9._-]", "_");
        return base.contains(".") ? base : base + ".webm";
    }

    private static String extractExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        return (idx >= 0 && idx < filename.length() - 1) ? filename.substring(idx + 1).toLowerCase(Locale.ROOT) : "";
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String t = raw.trim();
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        return t;
    }
}
