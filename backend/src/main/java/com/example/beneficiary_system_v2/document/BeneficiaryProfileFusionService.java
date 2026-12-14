package com.example.beneficiary_system_v2.document;

import com.example.beneficiary_system_v2.ai.BeneficiaryData;
import com.example.beneficiary_system_v2.ai.BeneficiaryExtractionService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;

@Service
public class BeneficiaryProfileFusionService {

    private static final Logger log = LoggerFactory.getLogger(BeneficiaryProfileFusionService.class);
    private final DocumentRepository documentRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public BeneficiaryProfileFusionService(DocumentRepository documentRepository) {
        this.documentRepository = documentRepository;
    }

    public BeneficiaryProfileResponse fuse(Long workflowId) {
        List<DocumentData> documents = documentRepository.findByWorkflowIdOrderByUploadTimeAsc(workflowId).stream()
                .filter(document -> document.getStatus() == DocumentStatus.CLASSIFIED_AND_EXTRACTED)
                .filter(document -> document.getBeneficiaryJson() != null && !document.getBeneficiaryJson().isBlank())
                .map(this::readDocumentData)
                .toList();
        List<ProfileConflict> conflicts = new ArrayList<>();

        BeneficiaryData fusedData = new BeneficiaryData(
                fuse("fullName", documents, DocumentData::data, BeneficiaryData::fullName, DocumentClassification.AADHAAR, conflicts),
                fuse("aadhaarNumber", documents.stream()
                        .filter(document -> document.classification() == DocumentClassification.AADHAAR)
                        .toList(), DocumentData::data, BeneficiaryData::aadhaarNumber, DocumentClassification.AADHAAR, conflicts),
                fuse("dateOfBirth", documents, DocumentData::data, BeneficiaryData::dateOfBirth, DocumentClassification.AADHAAR, conflicts),
                fuse("gender", documents, DocumentData::data, BeneficiaryData::gender, DocumentClassification.AADHAAR, conflicts),
                fuse("address", documents, DocumentData::data, BeneficiaryData::address, DocumentClassification.AADHAAR, conflicts),
                fuse("state", documents, DocumentData::data, BeneficiaryData::state, DocumentClassification.AADHAAR, conflicts),
                fuse("annualIncome", documents, DocumentData::data, BeneficiaryData::annualIncome, DocumentClassification.INCOME_CERTIFICATE, conflicts),
                fuse("occupation", documents, DocumentData::data, BeneficiaryData::occupation, null, conflicts),
                fuse("student", documents, DocumentData::data, BeneficiaryData::student, DocumentClassification.STUDENT_CERTIFICATE, conflicts),
                fuse("farmer", documents, DocumentData::data, BeneficiaryData::farmer, null, conflicts),
                fuse("category", documents, DocumentData::data, BeneficiaryData::category, DocumentClassification.CASTE_CERTIFICATE, conflicts),
                availableDocuments(documents),
                fuse("panNumber", documents, DocumentData::data, BeneficiaryData::panNumber, DocumentClassification.PAN, conflicts),
                fuse("accountHolderName", documents, DocumentData::data, BeneficiaryData::accountHolderName, DocumentClassification.BANK_PASSBOOK, conflicts),
                fuse("accountNumber", documents, DocumentData::data, BeneficiaryData::accountNumber, DocumentClassification.BANK_PASSBOOK, conflicts),
                fuse("ifscCode", documents, DocumentData::data, BeneficiaryData::ifscCode, DocumentClassification.BANK_PASSBOOK, conflicts),
                fuse("bankName", documents, DocumentData::data, BeneficiaryData::bankName, DocumentClassification.BANK_PASSBOOK, conflicts),
                fuse("branch", documents, DocumentData::data, BeneficiaryData::branch, DocumentClassification.BANK_PASSBOOK, conflicts)
        );
        BeneficiaryProfileResponse response = new BeneficiaryProfileResponse(fusedData, !conflicts.isEmpty(), conflicts);
        log.info("[FUSED BENEFICIARY PROFILE] {}", response);
        return response;
    }

    private <T> T fuse(
            String field,
            List<DocumentData> documents,
            Function<DocumentData, BeneficiaryData> dataAccessor,
            Function<BeneficiaryData, T> valueAccessor,
            DocumentClassification authoritativeSource,
            List<ProfileConflict> conflicts
    ) {
        List<FieldValue<T>> values = documents.stream()
                .map(document -> new FieldValue<>(valueAccessor.apply(dataAccessor.apply(document)), document.classification()))
                .filter(value -> value.value() != null)
                .toList();
        if (values.isEmpty()) {
            return null;
        }
        if (values.stream().map(FieldValue::value).distinct().count() > 1) {
            conflicts.add(new ProfileConflict(field, values.stream()
                    .distinct()
                    .map(value -> new ConflictValue(value.value(), value.source().name()))
                    .toList()));
        }
        return values.stream()
                .min(Comparator.comparingInt((FieldValue<T> value) -> priority(value.source(), authoritativeSource))
                        .thenComparing(value -> -values.indexOf(value)))
                .orElseThrow()
                .value();
    }

    private int priority(DocumentClassification source, DocumentClassification authoritativeSource) {
        if (source == authoritativeSource) {
            return 0;
        }
        return source == DocumentClassification.UNKNOWN ? 2 : 1;
    }

    private DocumentData newerDocument(DocumentData first, DocumentData second) {
        return Comparator.comparing(DocumentData::uploadTime)
                .thenComparing(DocumentData::id)
                .compare(first, second) >= 0 ? first : second;
    }

    private String availableDocuments(List<DocumentData> documents) {
        LinkedHashSet<String> documentTypes = new LinkedHashSet<>();
        for (DocumentData document : documents) {
            if (document.classification() != DocumentClassification.UNKNOWN) {
                documentTypes.add(document.classification().name());
            }
        }
        return documentTypes.isEmpty() ? null : String.join(",", documentTypes);
    }

    private DocumentData readDocumentData(Document document) {
        try {
            JsonNode json = objectMapper.readTree(document.getBeneficiaryJson());
            String documentTypes = documentTypes(json.get("availableDocuments"));
            String fullName = BeneficiaryExtractionService.cleanName(text(json, "fullName"));
            String dob = BeneficiaryExtractionService.cleanDateOfBirth(text(json, "dateOfBirth"));
            String gender = BeneficiaryExtractionService.cleanGender(text(json, "gender"));
            String state = text(json, "state");

            DocumentClassification cls = classification(documentTypes);
            Boolean student = bool(json, "student");
            if (cls == DocumentClassification.MARKSHEET_12TH) {
                // Invariant: A Class 12 marksheet must never establish active college enrollment
                student = null;
            } else if (cls == DocumentClassification.PREVIOUS_YEAR_MARKSHEET) {
                // Must validate collegiate context rather than assuming enrollment
                String rawText = null;
                if (document.getProcessedDocumentsJson() != null) {
                    try {
                        JsonNode pJson = objectMapper.readTree(document.getProcessedDocumentsJson());
                        rawText = pJson.has("rawText") ? pJson.get("rawText").asText()
                                : (pJson.has("extractedText") ? pJson.get("extractedText").asText() : null);
                    } catch (Exception ignored) {
                    }
                }
                student = BeneficiaryExtractionService.hasActiveCollegiateContext(rawText) ? Boolean.TRUE : null;
            }

            // If key profile attributes were not captured in stored beneficiaryJson, extract from raw OCR text
            if ((fullName == null || dob == null || gender == null || state == null) && document.getProcessedDocumentsJson() != null) {
                try {
                    JsonNode pJson = objectMapper.readTree(document.getProcessedDocumentsJson());
                    String rawText = pJson.has("rawText") ? pJson.get("rawText").asText()
                            : (pJson.has("extractedText") ? pJson.get("extractedText").asText() : null);
                    if (rawText != null && !rawText.isBlank()) {
                        boolean permitsName = (cls == DocumentClassification.MARKSHEET_12TH ||
                                cls == DocumentClassification.PREVIOUS_YEAR_MARKSHEET ||
                                cls == DocumentClassification.STUDENT_CERTIFICATE ||
                                cls == DocumentClassification.AADHAAR ||
                                cls == DocumentClassification.PAN ||
                                cls == DocumentClassification.FARMER_LAND_RECORD);
                        if (fullName == null && permitsName) {
                            fullName = BeneficiaryExtractionService.nameValue(rawText);
                        }
                        if (dob == null && (cls == DocumentClassification.AADHAAR || cls == DocumentClassification.MARKSHEET_12TH || cls == DocumentClassification.PREVIOUS_YEAR_MARKSHEET)) {
                            dob = BeneficiaryExtractionService.dateOfBirthValue(rawText);
                        }
                        if (gender == null && (cls == DocumentClassification.AADHAAR || cls == DocumentClassification.MARKSHEET_12TH || cls == DocumentClassification.PREVIOUS_YEAR_MARKSHEET)) {
                            gender = BeneficiaryExtractionService.genderValue(rawText);
                        }
                        if (state == null) {
                            state = BeneficiaryExtractionService.stateValue(rawText);
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            BeneficiaryData data = new BeneficiaryData(
                    fullName, text(json, "aadhaarNumber"), dob, gender,
                    text(json, "address"), state, decimal(json, "annualIncome"), text(json, "occupation"),
                    student, bool(json, "farmer"), text(json, "category"), documentTypes, text(json, "panNumber"),
                    text(json, "accountHolderName"), text(json, "accountNumber"), text(json, "ifscCode"),
                    text(json, "bankName"), text(json, "branch")
            );
            return new DocumentData(data, classification(documentTypes), document.getUploadTime(), document.getId());
        } catch (Exception exception) {
            throw new IllegalStateException("Could not read beneficiary data for document " + document.getId() + ".", exception);
        }
    }

    private static String documentTypes(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isArray()) {
            List<String> values = new ArrayList<>();
            node.forEach(value -> values.add(value.asText()));
            return String.join(",", values);
        }
        return node.asText();
    }

    private static DocumentClassification classification(String documentTypes) {
        if (documentTypes == null || documentTypes.isBlank()) {
            return DocumentClassification.UNKNOWN;
        }
        try {
            return DocumentClassification.valueOf(documentTypes.split(",")[0].trim());
        } catch (IllegalArgumentException exception) {
            return DocumentClassification.UNKNOWN;
        }
    }

    private static String text(JsonNode json, String field) {
        JsonNode value = json.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static BigDecimal decimal(JsonNode json, String field) {
        JsonNode value = json.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            return value.decimalValue();
        }
        String digits = value.asText().replaceAll("\\D", "");
        return digits.isEmpty() ? null : new BigDecimal(digits);
    }

    private static Boolean bool(JsonNode json, String field) {
        JsonNode value = json.get(field);
        return value == null || value.isNull() ? null : value.asBoolean();
    }

    private record DocumentData(BeneficiaryData data, DocumentClassification classification, java.time.LocalDateTime uploadTime, Long id) {
        
    }

    private record FieldValue<T>(T value, DocumentClassification source) {
    }
}
