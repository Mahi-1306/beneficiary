package com.example.beneficiary_system_v2.ai;

import com.example.beneficiary_system_v2.workflow.WorkflowIntent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Service
public class GeminiIntentService {

    private static final Logger log = LoggerFactory.getLogger(GeminiIntentService.class);
    private static final String ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key=";

    private static final String PROMPT_TEMPLATE = """
            You are a government scheme classification assistant.
            Given a beneficiary's stated need, extract the intent as JSON with these fields:
            - category: one of "Education", "Agriculture", "Healthcare", "Social Welfare", "Skills & Employment", "Business & Entrepreneurship", "Housing & Shelter", "Women and Child", "GENERAL"
            - subIntent: concise fine-grained tag such as "OVERSEAS_EDUCATION", "DOMESTIC_EDUCATION", "EDUCATION_LOAN", "CROP_INSURANCE", "AGRI_EQUIPMENT_SUBSIDY", "OLD_AGE_PENSION", "DISABILITY_PENSION", "MATERNITY_ASSISTANCE", "HEALTH_INSURANCE", "BUSINESS_LOAN", "EMPLOYMENT_TRAINING", "HOUSING_ASSISTANCE", or "GENERAL"
            - beneficiaryType: one of "STUDENT", "FARMER", "WOMAN", "SENIOR_CITIZEN", "GENERAL"
            - applicantType: one of "STUDENT", "FARMER", "EMPLOYEE", "RESEARCHER", "EDUCATIONAL_INSTITUTION", "NGO_ORGANIZATION", "BUSINESS_ENTERPRISE", "INDIVIDUAL_CITIZEN", "GENERAL"
            - benefitType: one of "SCHOLARSHIP", "EDUCATION_LOAN", "FINANCIAL_ASSISTANCE", "HEALTHCARE_SUPPORT", "SUBSIDY", "PENSION", "SKILL_TRAINING", "GENERAL_SUPPORT"
            - targetActivity: short snake_case activity (e.g. "STUDY_ABROAD", "DOMESTIC_STUDY", "CROP_LOSS_RELIEF")
            - educationLevel: one of "SCHOOL", "DIPLOMA", "UNDERGRADUATE", "HIGHER_EDUCATION", "POSTGRADUATE", "DOCTORAL", "UNSPECIFIED"
            - keywords: a JSON array of 3-8 lowercase relevant keywords
            - explicitRequirements: a JSON array of explicit user constraints (do NOT guess missing attributes)

            Respond with ONLY the raw JSON object, no markdown, no explanation.

            Need: "%s"
            """;

    private final String apiKey;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GeminiIntentService(@Value("${app.gemini.api-key:}") String apiKey) {
        this.apiKey = apiKey;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * Calls Gemini to derive a WorkflowIntent from free-text need.
     * Returns null on any failure (missing key, network error, bad JSON, timeout)
     * so the caller can fall back to the deterministic service.
     */
    public WorkflowIntent deriveIntent(String need) {
        if (apiKey == null || apiKey.isBlank()) {
            log.debug("Gemini API key not configured — skipping LLM intent derivation.");
            return null;
        }
        try {
            String prompt = PROMPT_TEMPLATE.formatted(need.replace("\"", "\\\""));
            String requestBody = """
                    {"contents":[{"parts":[{"text":%s}]}]}
                    """.formatted(objectMapper.writeValueAsString(prompt));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ENDPOINT + apiKey))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .timeout(Duration.ofSeconds(10))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                log.warn("Gemini returned HTTP {} — falling back to deterministic intent.", response.statusCode());
                return null;
            }

            return parseIntent(response.body());

        } catch (Exception e) {
            log.warn("Gemini intent call failed ({}) — falling back to deterministic intent.", e.getMessage());
            return null;
        }
    }

    private WorkflowIntent parseIntent(String responseBody) throws Exception {
        JsonNode root = objectMapper.readTree(responseBody);
        // Extract the text content from candidates[0].content.parts[0].text
        JsonNode textNode = root.path("candidates").path(0)
                .path("content").path("parts").path(0).path("text");
        if (textNode.isMissingNode()) {
            log.warn("Gemini response missing expected text node — falling back.");
            return null;
        }

        String text = textNode.asText().trim();
        // Strip markdown code fences if Gemini wraps the JSON anyway
        if (text.startsWith("```")) {
            text = text.replaceAll("(?s)^```[a-z]*\\n?", "").replaceAll("```$", "").trim();
        }

        JsonNode intent = objectMapper.readTree(text);
        String category = stringOrDefault(intent, "category", "GENERAL");
        String subIntent = stringOrDefault(intent, "subIntent", "GENERAL");
        String beneficiaryType = stringOrDefault(intent, "beneficiaryType", "GENERAL");
        String applicantType = stringOrDefault(intent, "applicantType", "GENERAL");
        String benefitType = stringOrDefault(intent, "benefitType", "GENERAL_SUPPORT");
        String educationLevel = stringOrDefault(intent, "educationLevel", "UNSPECIFIED");
        String targetActivity = stringOrDefault(intent, "targetActivity", "UNSPECIFIED");

        List<String> keywords = new ArrayList<>();
        JsonNode kw = intent.path("keywords");
        if (kw.isArray()) {
            kw.forEach(k -> keywords.add(k.asText().toLowerCase()));
        }
        List<String> explicitReqs = new ArrayList<>();
        JsonNode reqNode = intent.path("explicitRequirements");
        if (reqNode.isArray()) {
            reqNode.forEach(r -> explicitReqs.add(r.asText().toLowerCase()));
        }

        return new WorkflowIntent(
                category,
                subIntent,
                beneficiaryType,
                applicantType,
                "UNSPECIFIED",
                benefitType,
                "UNSPECIFIED",
                "GENERAL".equalsIgnoreCase(beneficiaryType) ? "UNSPECIFIED" : beneficiaryType,
                educationLevel,
                targetActivity,
                "CLEAR",
                keywords,
                explicitReqs,
                List.of(),
                List.of(),
                List.of()
        );
    }

    private static String stringOrDefault(JsonNode node, String field, String defaultValue) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? defaultValue : value.asText();
    }
}
