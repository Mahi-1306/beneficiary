package com.example.beneficiary_system_v2.document;

import java.util.Locale;

public enum DocumentClassification {
    AADHAAR,
    PAN,
    INCOME_CERTIFICATE,
    CASTE_CERTIFICATE,
    RESIDENCE_CERTIFICATE,
    STUDENT_CERTIFICATE,
    DISABILITY_CERTIFICATE,
    BANK_PASSBOOK,
    FARMER_LAND_RECORD,
    MARKSHEET_12TH,
    PREVIOUS_YEAR_MARKSHEET,
    UNKNOWN;

    public static DocumentClassification canonicalize(String value) {
        if (value == null || value.isBlank()) {
            return UNKNOWN;
        }
        String normalized = value.toLowerCase(Locale.ROOT)
                .trim()
                .replaceAll("[\\s\\-/\\.]+", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");

        for (DocumentClassification dc : values()) {
            if (dc != UNKNOWN && dc.name().equalsIgnoreCase(normalized)) {
                return dc;
            }
        }

        if (normalized.contains("12th_mark") || normalized.contains("class_12") || normalized.contains("class_xii")
                || normalized.contains("senior_secondary_mark") || normalized.contains("higher_secondary_mark")
                || normalized.contains("intermediate_mark") || normalized.contains("hsc_mark")) {
            return MARKSHEET_12TH;
        }
        if (normalized.contains("previous_year_mark") || normalized.contains("previous_semester_mark")
                || normalized.contains("last_year_mark") || normalized.contains("renewal_mark")) {
            return PREVIOUS_YEAR_MARKSHEET;
        }
        if (normalized.equals("aadhaar") || normalized.equals("aadhaar_card") || normalized.contains("aadhaar") || normalized.contains("aadhar") || normalized.equals("uidai")) {
            return AADHAAR;
        }
        if (normalized.equals("passbook") || normalized.equals("bank_passbook") || normalized.contains("bank_passbook") || normalized.contains("bank_account") || normalized.contains("pass_book")) {
            return BANK_PASSBOOK;
        }
        if (normalized.contains("caste") || normalized.contains("community_certificate") || normalized.contains("category_certificate") || normalized.contains("community_caste")) {
            return CASTE_CERTIFICATE;
        }
        if (normalized.contains("income_certificate") || normalized.contains("family_income") || normalized.contains("annual_income") || normalized.equals("income")) {
            return INCOME_CERTIFICATE;
        }
        if (normalized.contains("bonafide") || normalized.contains("student_certificate") || normalized.contains("student_id")
                || normalized.contains("college_bonafide") || normalized.contains("enrollment_certificate") || normalized.contains("admission_letter")) {
            return STUDENT_CERTIFICATE;
        }
        if (normalized.contains("residence") || normalized.contains("domicile") || normalized.contains("nativity") || normalized.contains("resident_certificate")) {
            return RESIDENCE_CERTIFICATE;
        }
        if (normalized.contains("disability") || normalized.contains("handicap") || normalized.contains("pwd") || normalized.contains("physically_handicapped") || normalized.contains("divyang")) {
            return DISABILITY_CERTIFICATE;
        }
        if (normalized.contains("farmer") || normalized.contains("land_record") || normalized.contains("patta") || normalized.contains("chitta") || normalized.contains("adangal") || normalized.contains("khasra")) {
            return FARMER_LAND_RECORD;
        }
        if (normalized.equals("pan") || normalized.equals("pan_card") || normalized.contains("permanent_account")) {
            return PAN;
        }

        return UNKNOWN;
    }

    public static String canonicalName(String value) {
        DocumentClassification dc = canonicalize(value);
        return dc == UNKNOWN ? null : dc.name();
    }
}
