package com.example.beneficiary_system_v2.scheme;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Configuration
public class GovernmentSchemeSeedData {

    private static final Logger log = LoggerFactory.getLogger(GovernmentSchemeSeedData.class);

    @Bean
    CommandLineRunner seedGovernmentSchemes(GovernmentSchemeRepository repository, SchemeImportService importService) {
        return args -> {
            ClassPathResource csv = new ClassPathResource("Schemes.csv");
            if (!csv.exists()) {
                csv = new ClassPathResource("updated_data.csv");
            }
            if (repository.count() == 0 && csv.exists()) {
                try {
                    log.info("Starting auto-import of dataset: {}", csv.getFilename());
                    MultipartFile file = new ClassPathMultipartFile(csv);
                    ImportResult result = importService.importFromFile(file);
                    log.info("Auto-imported dataset: imported={}, updated={}, skipped={}, errors={}",
                            result.imported(), result.updated(), result.skipped(), result.errors().size());
                } catch (Exception e) {
                    log.error("Dataset auto-import failed: {}", e.getMessage(), e);
                    throw e;
                }
            }

            seedCoreSchemes(repository);
            seedManualTamilNaduAgricultureSchemes(repository);
            seedManualTamilNaduWelfareSchemes(repository);
            seedVerifiedV3Schemes(repository);
        };
    }

    void seedCoreSchemes(GovernmentSchemeRepository repository) {
        LocalDateTime seededAt = LocalDateTime.now();
        List<GovernmentScheme> coreSchemes = List.of(
                GovernmentScheme.builder()
                        .schemeName("National Scholarship Scheme")
                        .category("Education")
                        .description("Financial support for eligible students pursuing studies after Class VIII.")
                        .benefits("Annual scholarship assistance for education-related expenses.")
                        .eligibility("Indian students studying in a recognized institution who meet the applicable family-income and academic requirements may apply. Applicants must provide valid identity, income, and student-status records.")
                        .documentsRequired("AADHAAR,INCOME_CERTIFICATE,STUDENT_CERTIFICATE")
                        .officialLink("https://scholarships.gov.in/")
                        .applicationLink("https://scholarships.gov.in/")
                        .state("All India")
                        .department("Ministry of Education")
                        .keywords("scholarship,student,education,income")
                        .status("OPEN")
                        .launchDate(LocalDate.of(2015, 1, 1))
                        .eligibilityScore(80)
                        .active(true)
                        .verified(true)
                        .source("MANUAL")
                        .recommendationCount(0L)
                        .lastUpdated(seededAt)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Pradhan Mantri Ujjwala Yojana")
                        .category("Social Welfare")
                        .description("Provides support for eligible households to obtain an LPG connection.")
                        .benefits("Deposit-free LPG connection support for eligible beneficiaries.")
                        .eligibility("Eligible adult women from qualifying households without an existing LPG connection may apply, subject to scheme verification.")
                        .documentsRequired("AADHAAR,RATION_CARD,BANK_ACCOUNT")
                        .officialLink("https://www.pmuy.gov.in/")
                        .applicationLink("https://www.pmuy.gov.in/")
                        .state("All India")
                        .department("Ministry of Petroleum and Natural Gas")
                        .keywords("lpg,gas,household,women")
                        .status("OPEN")
                        .launchDate(LocalDate.of(2016, 5, 1))
                        .eligibilityScore(75)
                        .active(true)
                        .verified(true)
                        .source("MANUAL")
                        .recommendationCount(0L)
                        .lastUpdated(seededAt)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Ayushman Bharat Pradhan Mantri Jan Arogya Yojana")
                        .category("Healthcare")
                        .description("Health assurance scheme for eligible families to access covered hospital care.")
                        .benefits("Cashless treatment coverage at empanelled hospitals, subject to scheme rules.")
                        .eligibility("Families identified under the applicable deprivation and occupational criteria may be eligible after beneficiary-record verification.")
                        .documentsRequired("AADHAAR,RATION_CARD,FAMILY_ID")
                        .officialLink("https://pmjay.gov.in/")
                        .applicationLink("https://beneficiary.nha.gov.in/")
                        .state("All India")
                        .department("National Health Authority")
                        .keywords("healthcare,insurance,hospital,family")
                        .status("OPEN")
                        .launchDate(LocalDate.of(2018, 9, 23))
                        .eligibilityScore(85)
                        .active(true)
                        .verified(true)
                        .source("MANUAL")
                        .recommendationCount(0L)
                        .lastUpdated(seededAt)
                        .build()
        );

        for (GovernmentScheme scheme : coreSchemes) {
            if (repository.existsBySchemeNameIgnoreCase(scheme.getSchemeName())) {
                GovernmentScheme existing = repository.findBySchemeNameIgnoreCase(scheme.getSchemeName());
                if (existing != null) {
                    existing.setActive(true);
                    existing.setVerified(true);
                    existing.setSource("MANUAL");
                    existing.setCategory(scheme.getCategory());
                    existing.setDocumentsRequired(scheme.getDocumentsRequired());
                    if (existing.getKeywords() == null || existing.getKeywords().isBlank()) {
                        existing.setKeywords(scheme.getKeywords());
                    }
                    repository.save(existing);
                }
            } else {
                repository.save(scheme);
                log.info("Inserted core scheme: {}", scheme.getSchemeName());
            }
        }
    }

    void seedManualTamilNaduAgricultureSchemes(GovernmentSchemeRepository repository) {
        List<GovernmentScheme> manualSchemes = List.of(
                GovernmentScheme.builder()
                        .schemeName("Kuruvai Special Package - 2026")
                        .category("Agriculture")
                        .level("STATE")
                        .description("Tamil Nadu government agriculture support package for promoting Kuruvai paddy cultivation in Delta and non-Delta districts.")
                        .benefits("Agricultural input and cultivation support under the Kuruvai Special Package 2026, subject to applicable component and farmer eligibility conditions.")
                        .eligibility("Farmers undertaking eligible Kuruvai paddy cultivation in the notified areas/districts and satisfying the applicable agriculture department conditions.")
                        .documentsRequired("Aadhaar card; Bank passbook; Farmer/Land details")
                        .officialLink("https://www.tnagrisnet.tn.gov.in/")
                        .applicationLink("https://www.tnagrisnet.tn.gov.in/")
                        .applicationUrl("https://www.tnagrisnet.tn.gov.in/")
                        .state("Tamil Nadu")
                        .department("Department of Agriculture and Farmers Welfare, Government of Tamil Nadu")
                        .keywords("Tamil Nadu;farmer;agriculture;Kuruvai;Kuruvai paddy;paddy cultivation;crop cultivation;agricultural assistance;input subsidy")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Chief Minister's Uzhavar Pathukappu Thittam - Tamil Nadu")
                        .category("Agriculture")
                        .level("STATE")
                        .description("Social security and welfare support for agricultural workers, allied agricultural workers and eligible small or marginal farmers and cultivating tenants in Tamil Nadu.")
                        .benefits("Social security and welfare assistance for eligible agricultural workers, farmers and their dependents according to the applicable scheme provisions.")
                        .eligibility("Agricultural labourers and persons engaged in agriculture and allied activities; eligible small and marginal farmers and cultivating tenants satisfying the applicable landholding, occupation and age conditions.")
                        .documentsRequired("Aadhaar card; Bank passbook; Farmer/Land details")
                        .officialLink("https://www.tn.gov.in/scheme/data_view/6853")
                        .applicationLink("https://www.tnesevai.tn.gov.in/")
                        .applicationUrl("https://www.tnesevai.tn.gov.in/")
                        .state("Tamil Nadu")
                        .department("Government of Tamil Nadu - Revenue Administration and Disaster Management")
                        .keywords("Tamil Nadu;farmer;agriculture;agricultural labourer;small farmer;marginal farmer;cultivating tenant;farmer welfare;social security;Uzhavar Pathukappu")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Tamil Nadu Mission for Sustainable Dry Land Development (TNMSDD)")
                        .category("Agriculture")
                        .level("STATE")
                        .description("Tamil Nadu agriculture initiative supporting sustainable development and improved productivity of dry-land farming areas.")
                        .benefits("Agricultural development and support activities for eligible dry-land farmers according to notified components.")
                        .eligibility("Farmers cultivating eligible dry-land areas and satisfying the applicable agriculture department conditions.")
                        .documentsRequired("Aadhaar card; Bank passbook; Farmer/Land details")
                        .officialLink("https://www.tnagrisnet.tn.gov.in/")
                        .applicationLink("https://www.tnagrisnet.tn.gov.in/")
                        .applicationUrl("https://www.tnagrisnet.tn.gov.in/")
                        .state("Tamil Nadu")
                        .department("Department of Agriculture and Farmers Welfare, Government of Tamil Nadu")
                        .keywords("Tamil Nadu;farmer;agriculture;dry land;dryland;cultivation;soil;water conservation;agricultural development;TNMSDD")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Collective Farming - Tamil Nadu")
                        .category("Agriculture")
                        .level("STATE")
                        .description("Tamil Nadu agriculture initiative supporting farmers through collective farming and organized farmer groups for improved agricultural productivity and access to services.")
                        .benefits("Support for collective farming activities and eligible farmer groups according to applicable agriculture department components.")
                        .eligibility("Eligible farmers and farmer groups participating in collective farming activities in Tamil Nadu.")
                        .documentsRequired("Aadhaar card; Bank passbook; Farmer/Land details")
                        .officialLink("https://www.tnagrisnet.tn.gov.in/")
                        .applicationLink("https://www.tnagrisnet.tn.gov.in/")
                        .applicationUrl("https://www.tnagrisnet.tn.gov.in/")
                        .state("Tamil Nadu")
                        .department("Department of Agriculture and Farmers Welfare, Government of Tamil Nadu")
                        .keywords("Tamil Nadu;farmer;agriculture;collective farming;farmer group;cultivation;agricultural productivity;farmer organization")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Crop Insurance Scheme (PMFBY) - Tamil Nadu")
                        .category("Agriculture")
                        .level("STATE")
                        .description("Crop insurance support implemented in Tamil Nadu for eligible notified crops and farmers against specified crop losses and natural calamity risks under the applicable PMFBY provisions.")
                        .benefits("Crop insurance coverage and compensation for eligible notified crop losses according to applicable scheme and season conditions.")
                        .eligibility("Eligible farmers cultivating notified crops in notified areas and satisfying the applicable crop insurance conditions.")
                        .documentsRequired("Aadhaar card; Bank passbook; Farmer/Land details")
                        .officialLink("https://pmfby.gov.in/")
                        .applicationLink("https://pmfby.gov.in/")
                        .applicationUrl("https://pmfby.gov.in/")
                        .state("Tamil Nadu")
                        .department("Department of Agriculture and Farmers Welfare, Government of Tamil Nadu")
                        .keywords("Tamil Nadu;farmer;agriculture;crop insurance;PMFBY;crop loss;crop protection;cultivation;notified crop;insurance")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build()
        );

        for (GovernmentScheme scheme : manualSchemes) {
            if (repository.existsBySchemeNameIgnoreCase(scheme.getSchemeName())) {
                log.info("Skipping existing scheme record: {}", scheme.getSchemeName());
                continue;
            }
            repository.save(scheme);
            log.info("Inserted manual agriculture scheme: {}", scheme.getSchemeName());
        }
    }

    void seedManualTamilNaduWelfareSchemes(GovernmentSchemeRepository repository) {
        List<GovernmentScheme> manualSchemes = List.of(
                GovernmentScheme.builder()
                        .schemeName("Indira Gandhi National Old Age Pension Scheme (IGNOAPS) - Tamil Nadu")
                        .category("Senior Citizen")
                        .level("STATE")
                        .department("Revenue Administration and Disaster Management, Government of Tamil Nadu")
                        .description("Social security pension support for eligible destitute elderly persons in Tamil Nadu under the Indira Gandhi National Old Age Pension Scheme.")
                        .benefits("Old-age social security pension for eligible beneficiaries.")
                        .eligibility("Destitute persons aged 60 years and above who satisfy the applicable poverty and social security eligibility conditions.")
                        .documentsRequired("Aadhaar card; Age proof; Bank passbook")
                        .applicationUrl("https://www.tn.gov.in/department/30")
                        .state("Tamil Nadu")
                        .keywords("Tamil Nadu;senior citizen;senior citizens;elderly;old age;old age pension;elderly pension;IGNOAPS;social security;pension;60 years")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Differently Abled Pension Scheme (DAPS) - Tamil Nadu")
                        .category("Disability")
                        .level("STATE")
                        .department("Commissionerate for Welfare of Differently Abled Persons, Government of Tamil Nadu")
                        .description("Tamil Nadu social security pension support for eligible differently abled persons.")
                        .benefits("Monthly pension assistance for eligible differently abled persons.")
                        .eligibility("Eligible differently abled persons aged 18 years and above satisfying the applicable disability and income/employment conditions.")
                        .documentsRequired("Aadhaar card; Disability certificate; Bank passbook")
                        .applicationUrl("https://www.scd.tn.gov.in/index.php")
                        .state("Tamil Nadu")
                        .keywords("Tamil Nadu;disability;disabled;differently abled;disability pension;DAPS;welfare;social security;disability certificate;40 percent disability")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Indira Gandhi National Disability Pension Scheme (IGNDPS) - Tamil Nadu")
                        .category("Disability")
                        .level("STATE")
                        .department("Revenue Administration and Disaster Management, Government of Tamil Nadu")
                        .description("Social security pension assistance for eligible severely differently abled persons under the National Social Assistance Programme.")
                        .benefits("Disability pension assistance for eligible beneficiaries.")
                        .eligibility("Eligible destitute persons aged 18 years and above with the applicable disability level and poverty/social-security conditions.")
                        .documentsRequired("Aadhaar card; Disability certificate; Bank passbook")
                        .applicationUrl("https://www.tn.gov.in/department/30")
                        .state("Tamil Nadu")
                        .keywords("Tamil Nadu;disability;differently abled;disabled;disability pension;IGNDPS;social security;80 percent disability;disability certificate;pension")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build(),
                GovernmentScheme.builder()
                        .schemeName("Maintenance Allowance for Intellectually Disabled Persons - Tamil Nadu")
                        .category("Disability")
                        .level("STATE")
                        .department("Commissionerate for Welfare of Differently Abled Persons, Government of Tamil Nadu")
                        .description("Maintenance allowance for eligible intellectually disabled persons in Tamil Nadu.")
                        .benefits("Monthly maintenance allowance for eligible persons satisfying the applicable disability percentage and scheme conditions.")
                        .eligibility("Intellectually disabled persons with disability of 40 percent or above, subject to applicable scheme conditions.")
                        .documentsRequired("Aadhaar card; Disability certificate; Bank passbook")
                        .applicationUrl("https://www.scd.tn.gov.in/index.php")
                        .state("Tamil Nadu")
                        .keywords("Tamil Nadu;disability;differently abled;intellectual disability;maintenance allowance;disability certificate;40 percent;welfare")
                        .status("ACTIVE")
                        .active(true)
                        .source("MANUAL")
                        .verified(true)
                        .build()
        );

        for (GovernmentScheme scheme : manualSchemes) {
            if (repository.existsBySchemeNameIgnoreCase(scheme.getSchemeName())) {
                if ("Indira Gandhi National Old Age Pension Scheme (IGNOAPS) - Tamil Nadu".equalsIgnoreCase(scheme.getSchemeName())) {
                    GovernmentScheme existing = repository.findBySchemeNameIgnoreCase(scheme.getSchemeName());
                    if (existing != null) {
                    existing.setDocumentsRequired(scheme.getDocumentsRequired());
                    existing.setApplicationUrl(scheme.getApplicationUrl());
                    existing.setOfficialLink(scheme.getOfficialLink());
                    existing.setApplicationLink(scheme.getApplicationLink());
                    repository.save(existing);
                    log.info("Repaired existing scheme links and requirements: {}", existing.getSchemeName());
                    }
                }
                log.info("Skipping existing scheme record: {}", scheme.getSchemeName());
                continue;
            }
            repository.save(scheme);
            log.info("Inserted manual welfare scheme: {}", scheme.getSchemeName());
        }
    }

    void seedVerifiedV3Schemes(GovernmentSchemeRepository repository) {
        GovernmentScheme annalAmbedkar = GovernmentScheme.builder()
                .schemeName("Annal Ambedkar Overseas Higher Education Scholarship")
                .category("Education & Learning")
                .level("State")
                .department("Adi Dravidar and Tribal Welfare Department, Government of Tamil Nadu")
                .description("Tamil Nadu state overseas scholarship supporting Adi Dravidar (SC), Scheduled Tribe (ST), and Adi Dravidar Christian Convert (SCC) students domiciled in Tamil Nadu to pursue Master's, Ph.D., or Post-Doctoral research programmes at foreign universities ranked within the top 1,000 in the QS World University Rankings.")
                .benefits("Slab 1 (annual family income up to Rs. 8,00,000): up to Rs. 36.00 lakh per annum; Slab 2 (annual family income Rs. 8,00,001 to Rs. 12,00,000): up to Rs. 24.00 lakh per annum covering tuition fees, living expenses, visa charges, medical insurance, one-time economy airfare, and equipment allowance.")
                .eligibility("1. Permanent resident/domicile of Tamil Nadu belonging to Adi Dravidar (SC), Scheduled Tribe (ST), or Adi Dravidar Christian Convert (SCC) community.\n2. Secured admission in Master's, Ph.D., or Post-Doctoral course at a foreign university ranked in the latest QS World University Rankings Top 1,000.\n3. Annual family income <= Rs. 12,00,000 (Slab 1 <= Rs. 8,00,000; Slab 2 Rs. 8,00,001–12,00,000).\n4. Must apply before proceeding abroad; limited to one beneficiary per family.")
                .documentsRequired("Community Certificate; Income Certificate; Foreign University Admission Offer Letter (QS Top 1,000); Proof of QS World University Ranking; Academic Mark Sheets and Degree Certificates; Passport Copy; Bank Account Details; Undertaking / Surety Bond")
                .incomeMax(1200000L)
                .casteCriteria("[\"SC\",\"ST\",\"SCC\"]")
                .officialLink("https://www.tnadw.tn.gov.in/scholarships/overseas")
                .applicationLink("https://tnadw.tn.gov.in")
                .applicationUrl("https://tnadwscholarship.in")
                .state("Tamil Nadu")
                .beneficiaryType("STUDENT")
                .keywords("Tamil Nadu;Annal Ambedkar;overseas;abroad;foreign university;higher education;scholarship;Master;PhD;QS Top 1000;SC;ST;SCC;TNADW")
                .status("OPEN")
                .availabilityStatus("SUBJECT_TO_NOTIFICATION")
                .verificationDate(LocalDate.of(2026, 12, 25))
                .verificationSource("tn.gov.in (G.O. (Ms) No. 105 & G.O. (Ms) No. 23) / tnadw.tn.gov.in/scholarships/overseas")
                .active(true)
                .source("MANUAL")
                .verified(true)
                .build();

        if (!repository.existsBySchemeNameIgnoreCase(annalAmbedkar.getSchemeName())) {
            repository.save(annalAmbedkar);
            log.info("Inserted V3 verified scheme: {}", annalAmbedkar.getSchemeName());
        }
    }
}
