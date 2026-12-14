package com.example.beneficiary_system_v2.document;

import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class DocumentClassificationService {

    private static final Logger log = LoggerFactory.getLogger(DocumentClassificationService.class);
    private static final Pattern AADHAAR_NUMBER = Pattern.compile("(?<!\\d)(?:\\d{4}[\\s-]?){2}\\d{4}(?!\\d)");
    private static final Pattern PAN_NUMBER = Pattern.compile("\\b[A-Z]{5}\\d{4}[A-Z]\\b");
    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("(?i)\\b(?:ACCOUNT|ACC)\\s*(?:NO|NUMBER|#)?\\s*[:.-]?\\s*\\d{9,18}\\b");
    private static final Pattern IFSC_CODE = Pattern.compile("\\b[A-Z]{4}0[A-Z0-9]{6}\\b");

    public DocumentClassification classify(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return DocumentClassification.UNKNOWN;
        }

        String text = ocrText.toUpperCase(Locale.ROOT);
        if ((text.contains("AADHAAR") || text.contains("AADHAR")) && AADHAAR_NUMBER.matcher(ocrText).find()) {
            return logClassification(DocumentClassification.AADHAAR);
        }
        if ((text.contains("PERMANENT ACCOUNT NUMBER") || text.contains("INCOME TAX DEPARTMENT"))
                && PAN_NUMBER.matcher(text).find()) {
            return logClassification(DocumentClassification.PAN);
        }
        if (text.contains("INCOME CERTIFICATE")) {
            return logClassification(DocumentClassification.INCOME_CERTIFICATE);
        }
        if (text.contains("CASTE CERTIFICATE") || text.contains("COMMUNITY CERTIFICATE")) {
            return logClassification(DocumentClassification.CASTE_CERTIFICATE);
        }
        if (text.contains("RESIDENCE CERTIFICATE") || text.contains("DOMICILE CERTIFICATE")) {
            return logClassification(DocumentClassification.RESIDENCE_CERTIFICATE);
        }
        if (text.contains("12TH") || text.contains("CLASS XII") || text.contains("CLASS 12")
                || text.contains("INTERMEDIATE") || text.contains("HIGHER SECONDARY") || text.contains("SENIOR SECONDARY")) {
            if (text.contains("MARK") || text.contains("MARKSHEET") || text.contains("SCORE") || text.contains("RESULT") || text.contains("PASSING")) {
                return logClassification(DocumentClassification.MARKSHEET_12TH);
            }
        }
        if (text.contains("PREVIOUS YEAR") || text.contains("LAST SEMESTER") || text.contains("ANNUAL EXAMINATION")) {
            if (text.contains("MARK") || text.contains("MARKSHEET") || text.contains("GRADE") || text.contains("TRANSCRIPT")) {
                return logClassification(DocumentClassification.PREVIOUS_YEAR_MARKSHEET);
            }
        }
        if (text.contains("STUDENT CERTIFICATE")
                || text.contains("BONAFIDE CERTIFICATE")
                || (text.contains("STUDENT STATUS") && text.contains("ENROLLED"))
                || (text.contains("STUDENT NAME") && (text.contains("INSTITUTION") || text.contains("COLLEGE") || text.contains("SCHOOL") || text.contains("ACADEMIC YEAR")))) {
            return logClassification(DocumentClassification.STUDENT_CERTIFICATE);
        }
        if (text.contains("DISABILITY CERTIFICATE") || text.contains("PERSON WITH DISABILITY")) {
            return logClassification(DocumentClassification.DISABILITY_CERTIFICATE);
        }
        if (text.contains("BANK PASSBOOK")
                || text.contains("PASSBOOK")
                || (ACCOUNT_NUMBER.matcher(text).find() && IFSC_CODE.matcher(text).find())
                || (text.contains("SAVINGS ACCOUNT") && IFSC_CODE.matcher(text).find())) {
            return logClassification(DocumentClassification.BANK_PASSBOOK);
        }
        if (text.contains("ADANGAL")
                || text.contains("E-ADANGAL")
                || text.contains("CHITTA")
                || text.contains("PATTA")
                || text.contains("LAND RECORD")
                || text.contains("LAND POSSESSION CERTIFICATE")
                || text.contains("LAND OWNERSHIP CERTIFICATE")
                || text.contains("FARMER/LAND DETAILS")
                || text.contains("FARMER LAND DETAILS")
                || text.contains("LPC")) {
            return logClassification(DocumentClassification.FARMER_LAND_RECORD);
        }
        return DocumentClassification.UNKNOWN;
    }

    private DocumentClassification logClassification(DocumentClassification classification) {
        log.info("[DOCUMENT TYPE] {}", classification);
        return classification;
    }
}
