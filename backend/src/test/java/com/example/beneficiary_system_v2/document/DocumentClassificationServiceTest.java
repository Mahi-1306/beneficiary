package com.example.beneficiary_system_v2.document;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DocumentClassificationServiceTest {

    private final DocumentClassificationService service = new DocumentClassificationService();

    @Test
    void classifiesValidBankPassbook() {
        String ocrText = "BANK PASSBOOK\nACCOUNT NUMBER: 123456789012\nIFSC: SBIN0001234";

        assertEquals(DocumentClassification.BANK_PASSBOOK, service.classify(ocrText));
    }

    @Test
    void leavesUnrelatedTextUnknown() {
        assertEquals(DocumentClassification.UNKNOWN, service.classify("Meeting notes for the savings campaign"));
    }
}
