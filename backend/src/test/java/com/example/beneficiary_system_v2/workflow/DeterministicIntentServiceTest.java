package com.example.beneficiary_system_v2.workflow;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeterministicIntentServiceTest {

    private final DeterministicIntentService service = new DeterministicIntentService();

    @Test
    void classifiesCollegeStudentEducationRequest() {
        WorkflowIntent intent = service.deriveIntent("I am a college student from Tamil Nadu and I need financial assistance for my higher education.");

        assertThat(intent.category()).isEqualTo("Education");
        assertThat(intent.beneficiaryType()).isEqualTo("STUDENT");
        assertThat(intent.benefitType()).isEqualTo("GENERAL_SUPPORT");
        assertThat(intent.keywords()).contains("student", "education", "scholarship", "college", "higher education");
    }

    @Test
    void classifiesFarmerCropInsuranceRequest() {
        WorkflowIntent intent = service.deriveIntent("I am a farmer from Tamil Nadu and I need financial help for crop insurance.");

        assertThat(intent.category()).isEqualTo("Agriculture");
        assertThat(intent.beneficiaryType()).isEqualTo("FARMER");
        assertThat(intent.keywords()).contains("farmer", "agriculture", "crop", "crop insurance");
    }

    @Test
    void classifiesSeniorCitizenRequest() {
        WorkflowIntent intent = service.deriveIntent("I am a senior citizen and need financial assistance.");

        assertThat(intent.category()).isEqualTo("Social Welfare");
        assertThat(intent.beneficiaryType()).isEqualTo("SENIOR_CITIZEN");
    }

    @Test
    void classifiesBankLoanBusinessRequest() {
        WorkflowIntent intent = service.deriveIntent("I need a bank loan to start my small business.");

        assertThat(intent.category()).isEqualTo("Business & Entrepreneurship");
        assertThat(intent.benefitType()).isEqualTo("FINANCIAL_ASSISTANCE");
        assertThat(intent.keywords()).contains("loan", "bank loan", "business");
    }
}
