package com.example.beneficiary_system_v2.scheme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.opencsv.CSVReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStreamReader;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Robust Scheme Import Service supporting:
 *  - Modern Schemes.csv (4,600+ schemes with structured eligibility and URLs)
 *  - Legacy updated_data.csv format
 *  - JSON format
 */
@Service
public class SchemeImportService {

    private static final Logger log = LoggerFactory.getLogger(SchemeImportService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final GovernmentSchemeRepository repository;

    public SchemeImportService(GovernmentSchemeRepository repository) {
        this.repository = repository;
    }

    public ImportResult importFromFile(MultipartFile file) throws Exception {
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase();

        if (filename.endsWith(".json") || contentType.contains("json")) {
            return importJson(file);
        }
        return importCsv(file);
    }

    // -------------------------------------------------------------------------
    // CSV import
    // -------------------------------------------------------------------------
    private ImportResult importCsv(MultipartFile file) throws Exception {
        int imported = 0, updated = 0, skipped = 0;
        List<ImportResult.ImportError> errors = new ArrayList<>();

        try (CSVReader reader = new CSVReader(new InputStreamReader(file.getInputStream()))) {
            String[] headers = reader.readNext();
            if (headers == null) return new ImportResult(0, 0, 0, errors);

            for (int i = 0; i < headers.length; i++) headers[i] = headers[i].trim();

            String[] row;
            int rowNum = 1;
            while ((row = reader.readNext()) != null) {
                rowNum++;
                try {
                    Map<String, String> record = new HashMap<>();
                    for (int i = 0; i < headers.length && i < row.length; i++) {
                        record.put(headers[i], row[i]);
                    }
                    boolean wasNew = upsert(record);
                    if (wasNew) imported++; else updated++;
                } catch (SkipRecordException e) {
                    skipped++;
                    errors.add(new ImportResult.ImportError(rowNum, e.getMessage()));
                    log.warn("Skipping row {}: {}", rowNum, e.getMessage());
                } catch (Exception e) {
                    skipped++;
                    errors.add(new ImportResult.ImportError(rowNum, e.getMessage()));
                    log.warn("Error on row {}: {}", rowNum, e.getMessage());
                }
            }
        }
        return new ImportResult(imported, updated, skipped, errors);
    }

    // -------------------------------------------------------------------------
    // JSON import
    // -------------------------------------------------------------------------
    private ImportResult importJson(MultipartFile file) throws Exception {
        int imported = 0, updated = 0, skipped = 0;
        List<ImportResult.ImportError> errors = new ArrayList<>();

        JsonNode root = MAPPER.readTree(file.getInputStream());
        JsonNode array = root.isArray() ? root : findFirstArray(root);
        if (array == null) return new ImportResult(0, 0, 0, errors);

        int rowNum = 0;
        for (JsonNode node : array) {
            rowNum++;
            try {
                Map<String, String> record = new HashMap<>();
                node.fields().forEachRemaining(e -> record.put(e.getKey(), e.getValue().asText("")));
                boolean wasNew = upsert(record);
                if (wasNew) imported++; else updated++;
            } catch (SkipRecordException e) {
                skipped++;
                errors.add(new ImportResult.ImportError(rowNum, e.getMessage()));
                log.warn("Skipping record {}: {}", rowNum, e.getMessage());
            } catch (Exception e) {
                skipped++;
                errors.add(new ImportResult.ImportError(rowNum, e.getMessage()));
                log.warn("Error on record {}: {}", rowNum, e.getMessage());
            }
        }
        return new ImportResult(imported, updated, skipped, errors);
    }

    // -------------------------------------------------------------------------
    // Field mapping — supports both Schemes.csv and updated_data.csv
    // -------------------------------------------------------------------------
    private boolean upsert(Map<String, String> record) {
        String schemeName = cleanText(firstNonBlank(record, "name", "scheme_name", "schemeName"));
        if (schemeName == null || schemeName.isBlank()) {
            throw new SkipRecordException("Scheme name is blank — cannot upsert without a unique name");
        }

        String slug = cleanText(firstNonBlank(record, "slug"));
        String category = cleanText(firstNonBlank(record, "category", "schemeCategory"));
        String description = cleanText(firstNonBlank(record, "description", "details"));
        String benefits = cleanText(firstNonBlank(record, "benefits"));
        String eligibility = cleanText(firstNonBlank(record, "eligibility_text", "eligibility"));
        String documentsRequired = cleanText(firstNonBlank(record, "documents_required", "documents"));
        String application = cleanText(firstNonBlank(record, "application_process", "application"));
        String officialUrl = cleanText(firstNonBlank(record, "official_url", "official_link", "officialLink"));
        String applyUrl = cleanText(firstNonBlank(record, "apply_url", "application_link", "applicationLink", "applicationUrl"));
        String department = cleanText(firstNonBlank(record, "department"));
        String ministry = cleanText(firstNonBlank(record, "ministry"));
        String beneficiaryType = cleanText(firstNonBlank(record, "beneficiary_type", "beneficiaryType"));

        // Normalize state
        String rawState = cleanText(firstNonBlank(record, "state", "eligibility_state", "level"));
        String state = normalizeState(rawState);

        // Structured eligibility criteria
        Integer ageMin = parseInteger(firstNonBlank(record, "eligibility_age_min", "ageMin"));
        Integer ageMax = parseInteger(firstNonBlank(record, "eligibility_age_max", "ageMax"));
        Long incomeMax = parseLong(firstNonBlank(record, "eligibility_income_max", "incomeMax"));
        String genderCriteria = cleanText(firstNonBlank(record, "eligibility_gender", "genderCriteria"));
        String casteCriteria = cleanText(firstNonBlank(record, "eligibility_caste", "casteCriteria"));
        Boolean bplRequired = parseBoolean(firstNonBlank(record, "eligibility_bpl", "bplRequired"));
        Boolean disabilityRequired = parseBoolean(firstNonBlank(record, "eligibility_disability", "disabilityRequired"));
        String residenceCriteria = cleanText(firstNonBlank(record, "eligibility_residence", "residenceCriteria"));

        // Keywords: use existing tags or construct from category, beneficiaryType, and state
        String keywords = cleanText(firstNonBlank(record, "tags", "keywords"));
        if (keywords == null || keywords.isBlank()) {
            keywords = Stream.of(category, beneficiaryType, state, department)
                    .filter(s -> s != null && !s.isBlank())
                    .collect(Collectors.joining(", "));
        }

        boolean isNew = !repository.existsBySchemeNameIgnoreCase(schemeName);
        GovernmentScheme scheme = repository.findBySchemeNameIgnoreCase(schemeName);
        if (scheme == null) {
            scheme = GovernmentScheme.builder().build();
        }

        scheme.setSchemeName(schemeName);
        scheme.setSlug(slug);
        scheme.setCategory(category != null ? category : "General");
        scheme.setLevel(state != null && state.equalsIgnoreCase("All India") ? "Central" : "State");
        scheme.setDescription(description);
        scheme.setBenefits(benefits);
        scheme.setEligibility(eligibility);
        scheme.setDocumentsRequired(documentsRequired);
        scheme.setApplication(application);
        scheme.setOfficialLink(officialUrl);
        scheme.setApplicationLink(applyUrl);
        scheme.setApplicationUrl(applyUrl);
        scheme.setState(state != null ? state : "All India");
        scheme.setDepartment(department);
        scheme.setMinistry(ministry);
        scheme.setBeneficiaryType(beneficiaryType);
        scheme.setAgeMin(ageMin);
        scheme.setAgeMax(ageMax);
        scheme.setIncomeMax(incomeMax);
        scheme.setGenderCriteria(genderCriteria);
        scheme.setCasteCriteria(casteCriteria);
        scheme.setBplRequired(bplRequired);
        scheme.setDisabilityRequired(disabilityRequired);
        scheme.setResidenceCriteria(residenceCriteria);
        scheme.setKeywords(keywords);
        scheme.setStatus("OPEN");
        scheme.setActive(true);
        scheme.setRecommendationCount(scheme.getRecommendationCount() != null ? scheme.getRecommendationCount() : 0L);
        scheme.setLastUpdated(LocalDateTime.now());
        scheme.setSource("IMPORTED");
        scheme.setVerified(false);

        repository.save(scheme);
        return isNew;
    }

    private String firstNonBlank(Map<String, String> record, String... keys) {
        for (String key : keys) {
            String val = record.get(key);
            if (val != null && !val.isBlank() && !"null".equalsIgnoreCase(val.trim())) {
                return val.trim();
            }
        }
        return null;
    }

    private String cleanText(String s) {
        if (s == null) return null;
        String trimmed = s.trim();
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length() >= 2) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return (trimmed.isBlank() || "null".equalsIgnoreCase(trimmed)) ? null : trimmed;
    }

    private String normalizeState(String rawState) {
        if (rawState == null || rawState.isBlank() || "null".equalsIgnoreCase(rawState)) {
            return "All India";
        }
        String cleaned = rawState.trim();
        if (cleaned.startsWith("[") && cleaned.endsWith("]")) {
            cleaned = cleaned.substring(1, cleaned.length() - 1).replace("\"", "").trim();
        }
        if (cleaned.equalsIgnoreCase("Central") || cleaned.isBlank()) {
            return "All India";
        }
        return cleaned;
    }

    private Integer parseInteger(String s) {
        if (s == null) return null;
        String digits = s.replaceAll("[^0-9-]", "").trim();
        if (digits.isEmpty() || digits.equals("-")) return null;
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Long parseLong(String s) {
        if (s == null) return null;
        String digits = s.replaceAll("[^0-9-]", "").trim();
        if (digits.isEmpty() || digits.equals("-")) return null;
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Boolean parseBoolean(String s) {
        if (s == null) return null;
        String trimmed = s.trim().toLowerCase();
        if ("true".equals(trimmed) || "1".equals(trimmed) || "yes".equals(trimmed)) return Boolean.TRUE;
        if ("false".equals(trimmed) || "0".equals(trimmed) || "no".equals(trimmed)) return Boolean.FALSE;
        return null;
    }

    private JsonNode findFirstArray(JsonNode node) {
        var it = node.elements();
        while (it.hasNext()) {
            JsonNode child = it.next();
            if (child.isArray()) return child;
        }
        return null;
    }

    static class SkipRecordException extends RuntimeException {
        SkipRecordException(String msg) { super(msg); }
    }
}
