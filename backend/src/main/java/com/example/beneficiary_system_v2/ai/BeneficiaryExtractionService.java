package com.example.beneficiary_system_v2.ai;

import com.example.beneficiary_system_v2.document.DocumentClassification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class BeneficiaryExtractionService {

    private static final Logger log = LoggerFactory.getLogger(BeneficiaryExtractionService.class);
    private static final Pattern AADHAAR_NUMBER = Pattern.compile("(?<!\\d)((?:\\d{4}[\\s-]?){2}\\d{4})(?!\\d)");
    private static final Pattern PAN_NUMBER = Pattern.compile("\\b([A-Z]{5}\\d{4}[A-Z])\\b");
    private static final Pattern DATE_OF_BIRTH = Pattern.compile("(?i)\\b(?:DOB|DATE\\s+OF\\s+BIRTH)\\s*[:.-]?\\s*(\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4})");
    private static final Pattern NAME = Pattern.compile("(?im)^\\s*(?:(?:FULL\\s*|STUDENT\\s*)?NAME|BENEFICIARY|CANDIDATE\\s*NAME|NAME\\s+OF\\s+(?:THE\\s+)?CANDIDATE)(?:\\s*:\\s*|\\s+)(.+?)\\s*$");
    private static final Pattern GENDER = labeledValue("GENDER|SEX");
    private static final Pattern GENDER_LINE = Pattern.compile("(?im)^\\s*(?:GENDER|SEX)\\s*[:.-]?\\s*([a-zA-Z]+)");
    private static final Pattern ADDRESS = labeledValue("ADDRESS");
    private static final Pattern STATE = labeledValue("STATE");
    private static final Pattern STATE_LINE = Pattern.compile("(?im)^\\s*STATE\\b(?!MENT)(?:\\s+OF\\s+(?:RESIDENCE|DOMICILE))?\\s*[:.-]?\\s*([a-zA-Z ]+?)\\s*$");
    private static final List<String> KNOWN_STATES = List.of(
            "Tamil Nadu", "Kerala", "Karnataka", "Andhra Pradesh", "Telangana",
            "Maharashtra", "Gujarat", "Delhi", "Uttar Pradesh", "Rajasthan",
            "Punjab", "Madhya Pradesh", "West Bengal", "Bihar", "Odisha",
            "Assam", "Haryana", "Jharkhand", "Chhattisgarh", "Himachal Pradesh",
            "Uttarakhand", "Goa"
    );
    private static final Pattern INCOME = Pattern.compile("(?i)^\\s*ANNUAL\\s+(?:FAMILY\\s+)?INCOME(?:\\s*:\\s*|\\s+)(?:RS\\.?|INR|₹)?\\s*(\\d[\\d,\\s]*)(?:/-)?\\s*$");
    private static final Pattern OCCUPATION = labeledValue("OCCUPATION");
    private static final Pattern CATEGORY = Pattern.compile("(?i)^\\s*(?:CATEGORY|CASTE)(?:\\s*:\\s*|\\s+)(?!CERTIFICATE\\b)(.+?)\\s*$");
    private static final Pattern ACCOUNT_HOLDER_NAME = labeledValue("ACCOUNT\\s*HOLDER(?:\\s*NAME)?");
    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("(?im)^\\s*(?:ACCOUNT|ACC|A/C)\\s*(?:NO\\.?|NUMBER|#)?\\s*[:.-]?\\s*([0-9][0-9\\s-]{7,22}[0-9])\\s*$");
    private static final Pattern IFSC_CODE = Pattern.compile("(?i)\\b(?:IFSC(?:\\s*CODE)?)\\s*[:.-]?\\s*([A-Z]{4}0[A-Z0-9]{6})\\b");
    private static final Pattern BANK_NAME = Pattern.compile("(?im)^\\s*BANK(?:\\s*NAME)?(?!\\s*PASSBOOK\\b)(?:\\s*:\\s*|\\s+)(.+?)\\s*$");
    private static final Pattern PAN_LABEL = labeledValue("PAN(?:\\s*NUMBER)?|PERMANENT\\s+ACCOUNT\\s+NUMBER");
    private static final Pattern BRANCH = labeledValue("BRANCH");

    public BeneficiaryData extract(String ocrText, DocumentClassification classification) {
        String text = ocrText == null ? "" : ocrText;
        DocumentClassification documentType = classification == null ? DocumentClassification.UNKNOWN : classification;
        String normalizedUpperText = text.toUpperCase(Locale.ROOT);

        BeneficiaryData data = switch (documentType) {
            case AADHAAR -> aadhaarData(text);
            case INCOME_CERTIFICATE -> incomeCertificateData(text);
            case CASTE_CERTIFICATE -> casteCertificateData(text);
            case STUDENT_CERTIFICATE -> studentCertificateData(text);
            case MARKSHEET_12TH -> marksheet12thData(text);
            case PREVIOUS_YEAR_MARKSHEET -> previousYearMarksheetData(text);
            case PAN -> panData(text, normalizedUpperText);
            case BANK_PASSBOOK -> bankPassbookData(text, normalizedUpperText);
            case RESIDENCE_CERTIFICATE -> residenceCertificateData(text);
            case FARMER_LAND_RECORD -> farmerLandRecordData(text);
            default -> emptyData(documentType);
        };
        log.info("[EXTRACTED BENEFICIARY DATA] {}", data);
        return data;
    }

    private static BeneficiaryData aadhaarData(String text) {
        String occupation = value(OCCUPATION, text);
        return new BeneficiaryData(
                nameValue(text), normalizedMatch(AADHAAR_NUMBER, text), dateOfBirthValue(text),
                genderValue(text), value(ADDRESS, text), stateValue(text), incomeValue(text), occupation, null,
                occupation != null && occupation.equalsIgnoreCase("Farmer"), lineValue(CATEGORY, text),
                DocumentClassification.AADHAAR.name(), null, null, null, null, null, null
        );
    }

    private static BeneficiaryData incomeCertificateData(String text) {
        return new BeneficiaryData(
                null, null, null, null, null, stateValue(text), incomeValue(text), null, null, null, null,
                DocumentClassification.INCOME_CERTIFICATE.name(), null, null, null, null, null, null
        );
    }

    private static BeneficiaryData casteCertificateData(String text) {
        return new BeneficiaryData(
                null, null, null, null, null, null, null, null, null, null, lineValue(CATEGORY, text),
                DocumentClassification.CASTE_CERTIFICATE.name(), null, null, null, null, null, null
        );
    }

    private static BeneficiaryData studentCertificateData(String text) {
        return new BeneficiaryData(
                nameValue(text), null, null, null, null, null, null, null, true, null, null,
                DocumentClassification.STUDENT_CERTIFICATE.name(), null, null, null, null, null, null
        );
    }

    private static BeneficiaryData marksheet12thData(String text) {
        return new BeneficiaryData(
                nameValue(text), null, dateOfBirthValue(text), genderValue(text), null, stateValue(text), null, null, null, null, null,
                DocumentClassification.MARKSHEET_12TH.name(), null, null, null, null, null, null
        );
    }

    private static BeneficiaryData previousYearMarksheetData(String text) {
        Boolean collegeStudent = hasActiveCollegiateContext(text) ? Boolean.TRUE : null;
        return new BeneficiaryData(
                nameValue(text), null, dateOfBirthValue(text), genderValue(text), null, stateValue(text), null, null, collegeStudent, null, null,
                DocumentClassification.PREVIOUS_YEAR_MARKSHEET.name(), null, null, null, null, null, null
        );
    }

    public static boolean hasActiveCollegiateContext(String text) {
        if (text == null || text.isBlank()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        boolean hasCollegiateTerm = lower.contains("college") || lower.contains("university")
                || lower.contains("institute") || lower.contains("semester")
                || lower.contains("undergraduate") || lower.contains("degree")
                || lower.contains("b.tech") || lower.contains("b.e.") || lower.contains("b.sc")
                || lower.contains("b.com") || lower.contains("b.a.") || lower.contains("postgraduate");
        boolean hasEnrollmentOrCurrentTerm = lower.contains("currently studying") || lower.contains("bonafide")
                || lower.contains("enrolled") || lower.contains("regular student") || lower.contains("provisional admission")
                || lower.contains("academic year 20");
        return hasCollegiateTerm && hasEnrollmentOrCurrentTerm;
    }

    private static BeneficiaryData panData(String text, String normalizedUpperText) {
        return new BeneficiaryData(
                nameValue(text), null, null, null, null, null, null, null, null, null, null,
                DocumentClassification.PAN.name(), panValue(text, normalizedUpperText), null, null, null, null, null
        );
    }

    private static BeneficiaryData bankPassbookData(String text, String normalizedUpperText) {
        return new BeneficiaryData(
                null, null, null, null, null, null, null, null, null, null, null,
                DocumentClassification.BANK_PASSBOOK.name(), value(PAN_LABEL, text),
                value(ACCOUNT_HOLDER_NAME, text), normalizedMatch(ACCOUNT_NUMBER, text),
                normalizedMatch(IFSC_CODE, normalizedUpperText), value(BANK_NAME, text), value(BRANCH, text)
        );
    }

    private static BeneficiaryData residenceCertificateData(String text) {
        return new BeneficiaryData(
                null, null, null, null, value(ADDRESS, text), stateValue(text), null, null, null, null, null,
                DocumentClassification.RESIDENCE_CERTIFICATE.name(), null, null, null, null, null, null
        );
    }

    private static BeneficiaryData farmerLandRecordData(String text) {
        return new BeneficiaryData(
                nameValue(text), null, null, null, value(ADDRESS, text), stateValue(text), null, null, null, true, null,
                DocumentClassification.FARMER_LAND_RECORD.name(), null, null, null, null, null, null
        );
    }

    private static BeneficiaryData emptyData(DocumentClassification documentType) {
        return new BeneficiaryData(
                null, null, null, null, null, null, null, null, null, null, null,
                documentType == DocumentClassification.UNKNOWN ? null : documentType.name(), null, null, null, null, null, null
        );
    }

    private static Pattern labeledValue(String label) {
        return Pattern.compile("(?im)^\\s*(?:" + label + ")(?:\\s*:\\s*|\\s+)(.+?)\\s*$");
    }

    private static String value(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : null;
    }

    private static String lineValue(Pattern pattern, String text) {
        for (String line : text.split("\\R")) {
            Matcher matcher = pattern.matcher(line);
            if (matcher.matches()) {
                return matcher.group(1).trim();
            }
        }
        return null;
    }

    private static String normalizedMatch(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).replaceAll("[\\s-]", "") : null;
    }

    private static String panValue(String text, String normalizedUpperText) {
        String labeledPan = value(PAN_LABEL, text);
        return labeledPan != null ? labeledPan : normalizedMatch(PAN_NUMBER, normalizedUpperText);
    }

    private static BigDecimal incomeValue(String text) {
        String income = lineValue(INCOME, text);
        if (income == null) {
            Matcher m = INCOME.matcher(text);
            if (m.find()) {
                income = m.group(1);
            }
        }
        if (income == null) {
            return null;
        }
        String digits = income.replaceAll("\\D", "");
        return digits.isEmpty() ? null : new BigDecimal(digits);
    }

    public static String cleanName(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim();
        // Remove leading label artifacts
        s = s.replaceAll("(?i)^(?:name\\s+)?(?:of\\s+the\\s+candidate|of\\s+candidate|of\\s+the\\s+student|of\\s+student|candidate|student)\\s*[:.-]?\\s*", "");
        // Remove honorifics
        s = s.replaceAll("(?i)^(?:selvi|shri|smt|mr|ms|miss|mrs)\\.?\\s+", "");
        // Remove trailing punctuation and OCR artifacts like dashes
        s = s.replaceAll("[\\s—\\-_:.,]+$", "");
        s = s.replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? null : s;
    }

    public static String nameValue(String text) {
        String raw = value(NAME, text);
        return cleanName(raw);
    }

    public static String extractName(String text) {
        return nameValue(text);
    }

    public static String cleanDateOfBirth(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Matcher matcher = Pattern.compile("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})").matcher(raw.trim());
        if (matcher.find()) {
            String day = matcher.group(1);
            String month = matcher.group(2);
            String year = matcher.group(3);
            if (day.length() == 1) day = "0" + day;
            if (month.length() == 1) month = "0" + month;
            if (year.length() == 2) year = "20" + year;
            return day + "/" + month + "/" + year;
        }
        return raw.trim();
    }

    public static String dateOfBirthValue(String text) {
        String val = value(DATE_OF_BIRTH, text);
        return cleanDateOfBirth(val);
    }

    public static String extractDateOfBirth(String text) {
        return dateOfBirthValue(text);
    }

    public static String cleanGender(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String g = raw.trim().replaceAll("[^a-zA-Z]", "");
        if (g.equalsIgnoreCase("female")) return "Female";
        if (g.equalsIgnoreCase("male")) return "Male";
        if (g.equalsIgnoreCase("transgender") || g.equalsIgnoreCase("other")) return "Other";
        return g.substring(0, 1).toUpperCase(Locale.ROOT) + (g.length() > 1 ? g.substring(1).toLowerCase(Locale.ROOT) : "");
    }

    public static String genderValue(String text) {
        Matcher matcher = GENDER_LINE.matcher(text);
        if (matcher.find()) {
            return cleanGender(matcher.group(1));
        }
        return cleanGender(value(GENDER, text));
    }

    public static String extractGender(String text) {
        return genderValue(text);
    }

    public static String stateValue(String text) {
        if (text == null || text.isBlank()) return null;
        Matcher matcher = STATE_LINE.matcher(text);
        if (matcher.find()) {
            String val = matcher.group(1).trim();
            if (val.length() > 2) return val;
        }
        String val = value(STATE, text);
        if (val != null && !val.isBlank() && !val.toUpperCase(Locale.ROOT).contains("STATEMENT")) {
            return val;
        }
        for (String ks : KNOWN_STATES) {
            Pattern p = Pattern.compile("(?i)\\b" + Pattern.quote(ks) + "\\b");
            if (p.matcher(text).find()) {
                return ks;
            }
        }
        return null;
    }

    public static String extractState(String text) {
        return stateValue(text);
    }

}
