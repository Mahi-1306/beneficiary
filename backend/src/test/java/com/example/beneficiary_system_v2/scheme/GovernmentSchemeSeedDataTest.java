package com.example.beneficiary_system_v2.scheme;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class GovernmentSchemeSeedDataTest {

    @Test
    void seedManualAgricultureSchemes_shouldAddAllFiveTamilNaduSchemesWhenMissing() {
        GovernmentSchemeRepository repository = mock(GovernmentSchemeRepository.class);
        when(repository.existsBySchemeNameIgnoreCase(anyString())).thenReturn(false);

        GovernmentSchemeSeedData seedData = new GovernmentSchemeSeedData();

        seedData.seedManualTamilNaduAgricultureSchemes(repository);

        ArgumentCaptor<GovernmentScheme> captor = ArgumentCaptor.forClass(GovernmentScheme.class);
        verify(repository, times(5)).save(captor.capture());

        List<String> names = captor.getAllValues().stream().map(GovernmentScheme::getSchemeName).toList();
        assertEquals(5, names.size());
        assertTrue(names.contains("Kuruvai Special Package - 2026"));
        assertTrue(names.contains("Chief Minister's Uzhavar Pathukappu Thittam - Tamil Nadu"));
        assertTrue(names.contains("Tamil Nadu Mission for Sustainable Dry Land Development (TNMSDD)"));
        assertTrue(names.contains("Collective Farming - Tamil Nadu"));
        assertTrue(names.contains("Crop Insurance Scheme (PMFBY) - Tamil Nadu"));

        for (GovernmentScheme scheme : captor.getAllValues()) {
            assertEquals("Tamil Nadu", scheme.getState());
            assertEquals("Agriculture", scheme.getCategory());
            assertEquals("MANUAL", scheme.getSource());
            assertTrue(Boolean.TRUE.equals(scheme.getVerified()));
            assertTrue(Boolean.TRUE.equals(scheme.getActive()));
            assertEquals("ACTIVE", scheme.getStatus());
            assertNotNull(scheme.getKeywords());
            assertFalse(scheme.getKeywords().isBlank());
        }
    }

    @Test
    void seedManualAgricultureSchemes_shouldSkipExistingSchemeNames() {
        GovernmentSchemeRepository repository = mock(GovernmentSchemeRepository.class);
        when(repository.existsBySchemeNameIgnoreCase(anyString())).thenAnswer(invocation -> {
            String name = invocation.getArgument(0, String.class);
            return "Kuruvai Special Package - 2026".equalsIgnoreCase(name);
        });

        GovernmentSchemeSeedData seedData = new GovernmentSchemeSeedData();

        seedData.seedManualTamilNaduAgricultureSchemes(repository);

        verify(repository, times(4)).save(any(GovernmentScheme.class));
    }

    @Test
    void seedManualWelfareSchemes_shouldAddFourTamilNaduSchemesWhenMissing() {
        GovernmentSchemeRepository repository = mock(GovernmentSchemeRepository.class);
        when(repository.existsBySchemeNameIgnoreCase(anyString())).thenReturn(false);

        GovernmentSchemeSeedData seedData = new GovernmentSchemeSeedData();

        seedData.seedManualTamilNaduWelfareSchemes(repository);

        ArgumentCaptor<GovernmentScheme> captor = ArgumentCaptor.forClass(GovernmentScheme.class);
        verify(repository, times(4)).save(captor.capture());

        List<String> names = captor.getAllValues().stream().map(GovernmentScheme::getSchemeName).toList();
        assertTrue(names.contains("Indira Gandhi National Old Age Pension Scheme (IGNOAPS) - Tamil Nadu"));
        assertTrue(names.contains("Differently Abled Pension Scheme (DAPS) - Tamil Nadu"));
        assertTrue(names.contains("Indira Gandhi National Disability Pension Scheme (IGNDPS) - Tamil Nadu"));
        assertTrue(names.contains("Maintenance Allowance for Intellectually Disabled Persons - Tamil Nadu"));

        for (GovernmentScheme scheme : captor.getAllValues()) {
            assertEquals("Tamil Nadu", scheme.getState());
            assertTrue(scheme.getCategory().equals("Senior Citizen") || scheme.getCategory().equals("Disability"));
            assertEquals("MANUAL", scheme.getSource());
            assertTrue(Boolean.TRUE.equals(scheme.getVerified()));
            assertTrue(Boolean.TRUE.equals(scheme.getActive()));
            assertEquals("ACTIVE", scheme.getStatus());
            assertNotNull(scheme.getApplicationUrl());
            assertFalse(scheme.getDocumentsRequired().isBlank());
            assertFalse(scheme.getKeywords().isBlank());
        }
    }

    @Test
    void seedManualWelfareSchemes_shouldSkipExistingSchemeNames() {
        GovernmentSchemeRepository repository = mock(GovernmentSchemeRepository.class);
        when(repository.existsBySchemeNameIgnoreCase(anyString())).thenAnswer(invocation ->
                "Differently Abled Pension Scheme (DAPS) - Tamil Nadu"
                        .equalsIgnoreCase(invocation.getArgument(0, String.class)));

        GovernmentSchemeSeedData seedData = new GovernmentSchemeSeedData();

        seedData.seedManualTamilNaduWelfareSchemes(repository);

        verify(repository, times(3)).save(any(GovernmentScheme.class));
    }
}
