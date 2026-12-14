package com.example.beneficiary_system_v2.document;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BeneficiaryProfileFusionServiceTest {

    @Test
    void prefersNewestSuccessfullyExtractedCasteCertificate() {
        DocumentRepository repository = mock(DocumentRepository.class);
        when(repository.findByWorkflowIdOrderByUploadTimeAsc(48L)).thenReturn(List.of(
                document(65L, LocalDateTime.of(2026, 8, 17, 14, 15), "CERTIFICATE"),
                document(84L, LocalDateTime.of(2026, 8, 17, 20, 53), "General")
        ));

        BeneficiaryProfileResponse response = new BeneficiaryProfileFusionService(repository).fuse(48L);

        assertEquals("General", response.beneficiaryData().category());
    }

    @Test
    void propagatesBankFieldsIntoTheFusedProfileResponse() {
        DocumentRepository repository = mock(DocumentRepository.class);
        when(repository.findByWorkflowIdOrderByUploadTimeAsc(49L)).thenReturn(List.of(
                Document.builder()
                        .id(85L)
                        .workflowId(49L)
                        .fileName("bank.pdf")
                        .fileType("application/pdf")
                        .fileSize(1L)
                        .uploadTime(LocalDateTime.of(2026, 8, 18, 10, 0))
                        .status(DocumentStatus.CLASSIFIED_AND_EXTRACTED)
                        .beneficiaryJson("""
                                {"panNumber":"SB-DEMO-000123","accountHolderName":"ARUN KUMAR",
                                 "accountNumber":"000000123456","ifscCode":"DEMO0000123",
                                 "bankName":"DEMO NATIONAL BANK","branch":"SAMPLE MAIN BRANCH",
                                 "availableDocuments":"BANK_PASSBOOK"}
                                """)
                        .build()
        ));

        BeneficiaryProfileResponse response = new BeneficiaryProfileFusionService(repository).fuse(49L);

        assertEquals("SB-DEMO-000123", response.beneficiaryData().panNumber());
        assertEquals("ARUN KUMAR", response.beneficiaryData().accountHolderName());
        assertEquals("000000123456", response.beneficiaryData().accountNumber());
        assertEquals("DEMO0000123", response.beneficiaryData().ifscCode());
        assertEquals("DEMO NATIONAL BANK", response.beneficiaryData().bankName());
        assertEquals("SAMPLE MAIN BRANCH", response.beneficiaryData().branch());
    }

    @Test
    void propagatesAadhaarOccupationIntoTheFusedProfileResponse() {
        DocumentRepository repository = mock(DocumentRepository.class);
        when(repository.findByWorkflowIdOrderByUploadTimeAsc(50L)).thenReturn(List.of(
                Document.builder()
                        .id(86L)
                        .workflowId(50L)
                        .fileName("aadhaar.pdf")
                        .fileType("application/pdf")
                        .fileSize(1L)
                        .uploadTime(LocalDateTime.of(2026, 8, 18, 11, 0))
                        .status(DocumentStatus.CLASSIFIED_AND_EXTRACTED)
                        .beneficiaryJson("""
                                {"fullName":"Ravi Kumar","occupation":"Farmer","farmer":true,
                                 "annualIncome":150000,"category":"General","availableDocuments":"AADHAAR"}
                                """)
                        .build()
        ));

        BeneficiaryProfileResponse response = new BeneficiaryProfileFusionService(repository).fuse(50L);

        assertEquals("Farmer", response.beneficiaryData().occupation());
        assertEquals(Boolean.TRUE, response.beneficiaryData().farmer());
    }

    private static Document document(Long id, LocalDateTime uploadTime, String category) {
        return Document.builder()
                .id(id)
                .workflowId(48L)
                .fileName("caste.pdf")
                .fileType("application/pdf")
                .fileSize(1L)
                .uploadTime(uploadTime)
                .status(DocumentStatus.CLASSIFIED_AND_EXTRACTED)
                .beneficiaryJson("{\"category\":\"" + category + "\",\"availableDocuments\":\"CASTE_CERTIFICATE\"}")
                .build();
    }
}
