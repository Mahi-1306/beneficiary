package com.example.beneficiary_system_v2.workflow;

import com.example.beneficiary_system_v2.scheme.GovernmentScheme;
import com.example.beneficiary_system_v2.scheme.GovernmentSchemeRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

class SchemeRecommendationServiceTest {

    @Test
    void recommendsImportedActiveSchemeWhenCategoryContainsIntentCategory() {
        GovernmentSchemeRepository governmentSchemeRepository = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemeRepository = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository beneficiaryWorkflowRepository = mock(BeneficiaryWorkflowRepository.class);

        GovernmentScheme scheme = GovernmentScheme.builder()
                .id(1L)
                .schemeName("Education Assistance Scheme")
                .category("Education & Learning")
                .keywords("Student, Scholarship, Education")
                .active(true)
                .source("IMPORTED")
                .verified(false)
                .build();

        when(governmentSchemeRepository.findByActiveTrue()).thenReturn(List.of(scheme));

        SchemeRecommendationService service = new SchemeRecommendationService(
                governmentSchemeRepository,
                workflowSchemeRepository,
                beneficiaryWorkflowRepository
        );

        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(99L).build();
        WorkflowIntent intent = new WorkflowIntent(
                "Education",
                "STUDENT",
                "FINANCIAL_ASSISTANCE",
                List.of("student", "scholarship", "education")
        );

        service.recommendSchemes(workflow, intent);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemeRepository).save(captor.capture());
        assertThat(captor.getValue().getSchemeId()).isEqualTo(1L);
        assertThat(captor.getValue().isRecommended()).isTrue();
    }

    @Test
    void ranksTamilNaduStudentScholarshipFirstAndCapsResultsAtFive() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);
        GovernmentScheme tamilNaduScholarship = scheme(3401L, "Post-Matric Scholarship Scheme - College Students - Tamil Nadu", "Education", "tamil nadu;student;scholarship;education;college", "Tamil Nadu");
        GovernmentScheme allIndiaScholarship = scheme(3402L, "National Student Scholarship", "Education & Learning", "student;scholarship;education", "All India");
        GovernmentScheme agriculture = scheme(3403L, "Crop Insurance Subsidy", "Agriculture,Rural & Environment", "farmer;crop;agriculture;subsidy", "Tamil Nadu");
        GovernmentScheme unrelatedState = scheme(3404L, "Kerala Merit Scholarship", "Education", "student;scholarship;merit", "Kerala");
        GovernmentScheme anotherTamilScholarship = scheme(3405L, "Tamil Nadu Education Assistance", "Education", "tamil nadu;student;education;scholarship", "Tamil Nadu");
        GovernmentScheme anotherAgriculture = scheme(3406L, "Tamil Nadu Farmer Support Scheme", "Agriculture", "farmer;agriculture;crop;subsidy", "Tamil Nadu");
        List<GovernmentScheme> extraScholarships = IntStream.range(0, 11)
                .mapToObj(index -> scheme(3500L + index, "Tamil Nadu Student Scholarship " + index, "Education", "student;scholarship;education;college", "Tamil Nadu"))
                .toList();
        when(schemes.findByActiveTrue()).thenReturn(Stream.concat(Stream.of(tamilNaduScholarship, allIndiaScholarship, agriculture, unrelatedState, anotherTamilScholarship, anotherAgriculture), extraScholarships.stream()).toList());

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(100L)
                .rawNeed("I am a college student from Tamil Nadu and I need financial assistance for my higher education.").build();
        WorkflowIntent intent = new DeterministicIntentService().deriveIntent(workflow.getRawNeed());

        service.recommendSchemes(workflow, intent);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(5)).save(captor.capture());
        List<Long> recommendedIds = captor.getAllValues().stream().map(WorkflowScheme::getSchemeId).toList();
        assertThat(recommendedIds).hasSize(5).startsWith(3401L).doesNotContain(3403L, 3406L);
        assertThat(recommendedIds.get(0)).isEqualTo(3401L);
    }

    @Test
    void agricultureIntentPrioritizesAgricultureOverStudentSchemes() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);
        GovernmentScheme agriculture = scheme(5001L, "Farmer Crop Support Scheme", "Agriculture", "farmer;crop;agriculture;subsidy;soil", "Tamil Nadu");
        GovernmentScheme scholarship = scheme(5002L, "Post-Matric Scholarship Scheme", "Education", "student;scholarship;education;college", "Tamil Nadu");
        when(schemes.findByActiveTrue()).thenReturn(List.of(agriculture, scholarship));

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(101L).rawNeed("I am a farmer looking for crop and agriculture support.").build();
        WorkflowIntent intent = new DeterministicIntentService().deriveIntent(workflow.getRawNeed());

        service.recommendSchemes(workflow, intent);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId)).containsExactly(5001L);
    }

    @Test
    void seniorCitizenIntentPrioritizesSeniorCitizenSchemes() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);
        GovernmentScheme seniorCitizen = scheme(6001L, "Senior Citizen Pension Support", "Social Welfare", "senior citizen;elderly;pension;support", "Tamil Nadu");
        GovernmentScheme student = scheme(6002L, "Education Scholarship Scheme", "Education", "student;scholarship;education", "Tamil Nadu");
        when(schemes.findByActiveTrue()).thenReturn(List.of(seniorCitizen, student));

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(102L).rawNeed("I am a senior citizen in Tamil Nadu looking for pension and support.").build();
        WorkflowIntent intent = new DeterministicIntentService().deriveIntent(workflow.getRawNeed());

        service.recommendSchemes(workflow, intent);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(1)).save(captor.capture());
        assertThat(captor.getAllValues().stream().map(WorkflowScheme::getSchemeId)).containsExactly(6001L);
    }

    @Test
    void freeshipIntentRanksUttarakhandFreeshipSchemeFirst() {
        GovernmentSchemeRepository schemes = mock(GovernmentSchemeRepository.class);
        WorkflowSchemeRepository workflowSchemes = mock(WorkflowSchemeRepository.class);
        BeneficiaryWorkflowRepository workflows = mock(BeneficiaryWorkflowRepository.class);
        GovernmentScheme freeshipUttarakhand = scheme(6L, "Freeship less than ₹1,00,000 (UG students only)", "Education & Learning", "freeship;ug;student;education", "Uttarakhand");
        GovernmentScheme allIndiaScholarship = scheme(4693L, "National Scholarship Scheme", "Education & Learning", "student;scholarship;education", "All India");
        GovernmentScheme otherStateScheme = scheme(3401L, "Post-Matric Scholarship Scheme - Tamil Nadu", "Education", "tamil nadu;student;scholarship", "Tamil Nadu");

        when(schemes.findByActiveTrue()).thenReturn(List.of(allIndiaScholarship, freeshipUttarakhand, otherStateScheme));

        SchemeRecommendationService service = new SchemeRecommendationService(schemes, workflowSchemes, workflows);
        BeneficiaryWorkflow workflow = BeneficiaryWorkflow.builder().id(103L).rawNeed("Freeship for UG students in Uttarakhand").build();
        WorkflowIntent intent = new DeterministicIntentService().deriveIntent(workflow.getRawNeed());

        service.recommendSchemes(workflow, intent);

        ArgumentCaptor<WorkflowScheme> captor = ArgumentCaptor.forClass(WorkflowScheme.class);
        verify(workflowSchemes, times(2)).save(captor.capture());
        List<Long> ids = captor.getAllValues().stream().map(WorkflowScheme::getSchemeId).toList();
        assertThat(ids.get(0)).isEqualTo(6L);
        assertThat(ids).doesNotContain(3401L);
    }

    private GovernmentScheme scheme(Long id, String name, String category, String keywords, String state) {
        return GovernmentScheme.builder().id(id).schemeName(name).category(category).keywords(keywords).state(state)
                .active(true).verified(true).source("MANUAL").build();
    }
}
