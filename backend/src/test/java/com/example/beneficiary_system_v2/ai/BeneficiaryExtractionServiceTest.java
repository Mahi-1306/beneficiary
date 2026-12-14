package com.example.beneficiary_system_v2.ai;

import com.example.beneficiary_system_v2.document.DocumentClassification;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BeneficiaryExtractionServiceTest {

    private final BeneficiaryExtractionService service = new BeneficiaryExtractionService();

    @Test
    void extractsBankPassbookDetails() {
        BeneficiaryData data = service.extract("""
                BANK PASSBOOK
                ACCOUNT HOLDER NAME: Anjali Sharma
                ACCOUNT NUMBER: 1234 5678 9012
                IFSC CODE: SBIN0001234
                BANK NAME: State Bank of India
                BRANCH: Civil Lines
                """, DocumentClassification.BANK_PASSBOOK);

        assertEquals("123456789012", data.accountNumber());
        assertEquals("SBIN0001234", data.ifscCode());
        assertEquals("State Bank of India", data.bankName());
        assertEquals("BANK_PASSBOOK", data.availableDocuments());
    }

    @Test
    void extractsSyntheticCompactBankLabelsWithoutValidation() {
        BeneficiaryData data = service.extract("""
                BANK PASSBOOK
                PANNUMBER: SB-DEMO-000123
                ACCOUNTHOLDERNAME: ARUN KUMAR
                ACCOUNTNUMBER: 000000123456
                IFSCCODE: DEMO0000123
                BANKNAME: DEMO NATIONAL BANK
                BRANCH: SAMPLE MAIN BRANCH
                """, DocumentClassification.BANK_PASSBOOK);

        assertEquals("SB-DEMO-000123", data.panNumber());
        assertEquals("ARUN KUMAR", data.accountHolderName());
        assertEquals("000000123456", data.accountNumber());
        assertEquals("DEMO0000123", data.ifscCode());
        assertEquals("DEMO NATIONAL BANK", data.bankName());
        assertEquals("SAMPLE MAIN BRANCH", data.branch());
    }

    @Test
    void doesNotExtractTwelveDigitPassbookAccountNumberAsAadhaar() {
        BeneficiaryData data = service.extract("""
                BANK PASSBOOK
                ACCOUNT NUMBER: 000012345678
                """, DocumentClassification.BANK_PASSBOOK);

        assertEquals("000012345678", data.accountNumber());
        assertNull(data.aadhaarNumber());
    }

    @Test
    void extractsWhitespaceDelimitedAadhaarAndResidenceLabels() {
        BeneficiaryData aadhaar = service.extract("""
                AADHAAR CARD
                Name TEST STUDENT
                Aadhaar Number 2345 6789 0123
                Date of Birth 15/08/2004
                Gender Female
                Address 123 Test Street, Coimbatore
                State Tamil Nadu
                """, DocumentClassification.AADHAAR);
        BeneficiaryData residence = service.extract("""
                RESIDENCE CERTIFICATE
                Address 123 Test Street, Coimbatore
                STATE Tamil Nadu
                """, DocumentClassification.RESIDENCE_CERTIFICATE);

        assertEquals("TEST STUDENT", aadhaar.fullName());
        assertEquals("Female", aadhaar.gender());
        assertEquals("123 Test Street, Coimbatore", aadhaar.address());
        assertEquals("Tamil Nadu", aadhaar.state());
        assertEquals("123 Test Street, Coimbatore", residence.address());
        assertEquals("Tamil Nadu", residence.state());
    }

    @Test
    void extractsOccupationAndFarmerFlagFromAadhaarText() {
        BeneficiaryData data = service.extract("""
                Name: Ravi Kumar
                Date of Birth : 12/03/1980
                Aadhaar Number : 1234 5678 9012
                Gender: Male
                State: Tamil Nadu
                Annual Income: 150000
                Occupation: Farmer
                Category: General
                Address :
                Trichy , Tamil Nadu
                """, DocumentClassification.AADHAAR);

        assertEquals("Farmer", data.occupation());
        assertEquals(Boolean.TRUE, data.farmer());
        assertEquals(new java.math.BigDecimal("150000"), data.annualIncome());
        assertEquals("General", data.category());
    }

    @Test
    void extractsNamesOnlyFromDocumentsThatPermitThem() {
        BeneficiaryData student = service.extract("FULL NAME TEST STUDENT", DocumentClassification.STUDENT_CERTIFICATE);
        BeneficiaryData pan = service.extract("""
                Name TEST STUDENT
                Permanent Account ABCDE1234F
                """, DocumentClassification.PAN);
        BeneficiaryData income = service.extract("FULL NAME TEST STUDENT", DocumentClassification.INCOME_CERTIFICATE);

        assertEquals("TEST STUDENT", student.fullName());
        assertEquals("TEST STUDENT", pan.fullName());
        assertEquals("ABCDE1234F", pan.panNumber());
        assertNull(income.fullName());
    }

    @Test
    void extractsWhitespaceDelimitedIncomeCasteAndPassbookLabels() {
        BeneficiaryData income = service.extract("Annual Income 200000", DocumentClassification.INCOME_CERTIFICATE);
        BeneficiaryData caste = service.extract("Category General", DocumentClassification.CASTE_CERTIFICATE);
        BeneficiaryData passbook = service.extract("""
                BANK PASSBOOK / BANK ACCOUNT DETAILS
                Account Holder TEST STUDENT
                Bank TEST BANK
                Account Number 000012345678
                IFSC TEST0000123
                Branch Coimbatore
                """, DocumentClassification.BANK_PASSBOOK);

        assertEquals(0, income.annualIncome().compareTo(new java.math.BigDecimal("200000")));
        assertEquals("General", caste.category());
        assertEquals("TEST STUDENT", passbook.accountHolderName());
        assertEquals("TEST BANK", passbook.bankName());
        assertEquals("Coimbatore", passbook.branch());
        assertNull(passbook.aadhaarNumber());
    }

    @Test
    void extractsAnnualIncomeAfterIncomeCertificateHeading() {
        BeneficiaryData whitespaceDelimited = service.extract("""
                INCOME CERTIFICATE
                Annual Income 200000
                """, DocumentClassification.INCOME_CERTIFICATE);
        BeneficiaryData colonDelimited = service.extract("""
                INCOME CERTIFICATE
                Annual Income: 200000
                """, DocumentClassification.INCOME_CERTIFICATE);

        assertEquals(new java.math.BigDecimal("200000"), whitespaceDelimited.annualIncome());
        assertEquals(new java.math.BigDecimal("200000"), colonDelimited.annualIncome());
    }

    @Test
    void ignoresIncomeCertificateHeadingWithoutAnIncomeValue() {
        BeneficiaryData data = service.extract("INCOME CERTIFICATE", DocumentClassification.INCOME_CERTIFICATE);

        assertNull(data.annualIncome());
    }

    @Test
    void extractsCategoryAfterCasteCertificateHeading() {
        BeneficiaryData whitespaceDelimited = service.extract("""
                CASTE CERTIFICATE
                Category General
                """, DocumentClassification.CASTE_CERTIFICATE);
        BeneficiaryData colonDelimited = service.extract("""
                CASTE CERTIFICATE
                Category: General
                """, DocumentClassification.CASTE_CERTIFICATE);

        assertEquals("General", whitespaceDelimited.category());
        assertEquals("General", colonDelimited.category());
    }

    @Test
    void ignoresCasteCertificateHeadingWithoutACategoryValue() {
        BeneficiaryData data = service.extract("CASTE CERTIFICATE", DocumentClassification.CASTE_CERTIFICATE);

        assertNull(data.category());
    }

    @Test
    void marksFarmerLandRecordAsFarmer() {
        BeneficiaryData data = service.extract("FARMER LAND RECORD\nName: Test Farmer", DocumentClassification.FARMER_LAND_RECORD);

        assertEquals(Boolean.TRUE, data.farmer());
    }
}
