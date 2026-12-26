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
        assertThat(intent.subIntent()).isEqualTo("BUSINESS_LOAN");
        assertThat(intent.benefitType()).isEqualTo("FINANCIAL_ASSISTANCE");
        assertThat(intent.keywords()).contains("loan", "bank loan", "business");
    }

    @Test
    void classifiesOverseasHigherEducationFromTamilNaduDistinctFromDomestic() {
        WorkflowIntent intent = service.deriveIntent(
                "I am a student from Tamil Nadu. I want to pursue higher education in foreign countries, show me the schemes or scholarships given by the government."
        );

        assertThat(intent.category()).isEqualTo("Education");
        assertThat(intent.subIntent()).isEqualTo("OVERSEAS_EDUCATION");
        assertThat(intent.beneficiaryType()).isEqualTo("STUDENT");
        assertThat(intent.benefitType()).isEqualTo("SCHOLARSHIP");
        assertThat(intent.homeState()).isEqualTo("Tamil Nadu");
        assertThat(intent.occupation()).isEqualTo("STUDENT");
        assertThat(intent.educationLevel()).isEqualTo("HIGHER_EDUCATION");
        assertThat(intent.targetActivity()).isEqualTo("STUDY_ABROAD");
        assertThat(intent.beneficiaryCategory()).isEqualTo("UNSPECIFIED");
        assertThat(intent.keywords()).contains("overseas", "abroad", "foreign", "study abroad", "scholarship");
        assertThat(intent.explicitRequirements()).contains("overseas_higher_education", "study_abroad", "scholarship_or_grant");
        assertThat(intent.negativeConstraints()).contains("domestic_only_institutions", "foreign_nationals_inbound");
        assertThat(intent.unknownAttributes()).anyMatch(s -> s.contains("Income") || s.contains("income"));
    }

    @Test
    void distinguishesFineGrainedSubIntentsAcrossDomains() {
        WorkflowIntent loan = service.deriveIntent("I am a student seeking an education loan for college.");
        assertThat(loan.subIntent()).isEqualTo("EDUCATION_LOAN");

        WorkflowIntent tractor = service.deriveIntent("I am a farmer needing tractor and agricultural equipment subsidy.");
        assertThat(tractor.subIntent()).isEqualTo("AGRI_EQUIPMENT_SUBSIDY");

        WorkflowIntent disPension = service.deriveIntent("I am a differently abled person needing disability pension.");
        assertThat(disPension.subIntent()).isEqualTo("DISABILITY_PENSION");

        WorkflowIntent maternity = service.deriveIntent("Pregnant woman seeking maternity nutrition assistance.");
        assertThat(maternity.category()).isEqualTo("Women and Child");
        assertThat(maternity.subIntent()).isEqualTo("MATERNITY_ASSISTANCE");

        WorkflowIntent training = service.deriveIntent("Unemployed youth looking for skill training for a job.");
        assertThat(training.category()).isEqualTo("Skills & Employment");
        assertThat(training.subIntent()).isEqualTo("EMPLOYMENT_TRAINING");
    }

    @Test
    void detectsApplicantTypesAndInsufficientQueriesWithoutInventingAttributes() {
        WorkflowIntent college = service.deriveIntent("We are an engineering college seeking infrastructure funding in Tamil Nadu.");
        assertThat(college.applicantType()).isEqualTo("EDUCATIONAL_INSTITUTION");

        WorkflowIntent ngo = service.deriveIntent("Our NGO registered under societies act is seeking grant in aid for elderly shelter.");
        assertThat(ngo.applicantType()).isEqualTo("NGO_ORGANIZATION");

        WorkflowIntent researcher = service.deriveIntent("Postdoctoral researcher seeking international collaborative fellowship grant.");
        assertThat(researcher.applicantType()).isEqualTo("RESEARCHER");

        WorkflowIntent underspecified = service.deriveIntent("I need government schemes help");
        assertThat(underspecified.queryClarity()).isEqualTo("INSUFFICIENT_INFO");
        assertThat(underspecified.clarificationQuestions()).isNotEmpty();

        WorkflowIntent studentNoLoan = service.deriveIntent("Student in Tamil Nadu seeking scholarship, not a loan.");
        assertThat(studentNoLoan.applicantType()).isEqualTo("STUDENT");
        assertThat(studentNoLoan.negativeConstraints()).contains("exclude_loan_only");
    }
}
