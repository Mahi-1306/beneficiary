package com.example.beneficiary_system_v2.workflow;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rule-based fine-grained intent parser across all welfare domains.
 * Extracts broad domain, sub-intent, requested benefit type, explicitly stated category,
 * home domicile, occupation, education level, target activity, explicit requirements,
 * negative constraints, and missing attributes without inventing personal details.
 */
@Service
public class DeterministicIntentService {

    private static final Set<String> STOP_WORDS = Set.of(
            "for", "in", "the", "a", "an", "and", "or", "to", "of", "my", "i", "am", "looking",
            "seeking", "need", "want", "help", "with", "please", "me", "is", "are", "by", "at", "on", "from",
            "show", "given", "give", "pursue", "countries", "country", "get", "some", "any", "do", "does"
    );

    private static final Set<String> GENERIC_QUERY_TERMS = Set.of(
            "support", "benefit", "benefits", "scheme", "schemes", "subsidy", "assistance", "aid",
            "government", "financial", "welfare", "service", "program", "programme", "money", "fund", "funds",
            "yojana", "available", "eligible", "eligibility", "apply", "online", "details", "information"
    );

    private static final List<String> INDIAN_STATES = List.of(
            "Andaman and Nicobar Islands", "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar",
            "Chandigarh", "Chhattisgarh", "Dadra & Nagar Haveli and Daman & Diu", "Delhi", "Goa",
            "Gujarat", "Haryana", "Himachal Pradesh", "Jammu and Kashmir", "Jharkhand", "Karnataka",
            "Kerala", "Ladakh", "Lakshadweep", "Madhya Pradesh", "Maharashtra", "Manipur",
            "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Puducherry", "Punjab", "Rajasthan",
            "Sikkim", "Tamil Nadu", "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal"
    );

    private static final Pattern INCOME_CUE = Pattern.compile(
            "(?:\\brs\\.?\\s*\\d+|\\binr\\b\\s*\\d+|₹\\s*\\d+|\\b\\d+\\s*(?:lakh|lakhs|thousand|k)\\b|\\bincome\\b[^\\n.]{0,30}\\d+|\\b\\d{5,}\\b)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern AGE_CUE = Pattern.compile(
            "(?:\\baged?\\s+\\d{1,3}\\b|\\b\\d{1,3}\\s*(?:years?\\s*old|yrs)\\b)",
            Pattern.CASE_INSENSITIVE
    );

    public WorkflowIntent deriveIntent(String need) {
        if (need == null || need.isBlank()) {
            return new WorkflowIntent("GENERAL", "GENERAL", "GENERAL_SUPPORT", List.of());
        }

        String normalizedNeed = normalizeText(need);
        List<String> keywords = new ArrayList<>();
        Set<String> explicitRequirements = new LinkedHashSet<>();
        Set<String> negativeConstraints = new LinkedHashSet<>();
        Set<String> unknownAttributes = new LinkedHashSet<>();

        String homeState = extractHomeState(normalizedNeed);
        String beneficiaryCategory = extractExplicitBeneficiaryCategory(normalizedNeed);
        String educationLevel = extractEducationLevel(normalizedNeed);

        String category = "GENERAL";
        String subIntent = "GENERAL";
        String beneficiaryType = "GENERAL";
        String applicantType = extractApplicantType(normalizedNeed);
        String benefitType = "GENERAL_SUPPORT";
        String occupation = "UNSPECIFIED";
        String targetActivity = "UNSPECIFIED";

        boolean hasEducation = containsAnyWhole(normalizedNeed,
                "student", "students", "education", "school", "college", "scholarship", "scholarships",
                "university", "universities", "ug", "pg", "phd", "doctoral", "masters", "fellowship",
                "freeship", "study", "studying");
        boolean hasOverseas = containsAnyWhole(normalizedNeed,
                "overseas", "abroad", "foreign", "foreign countries", "foreign country",
                "foreign university", "foreign universities", "study abroad", "studying abroad",
                "international higher education", "international university", "outside india");
        boolean hasLoan = containsAnyWhole(normalizedNeed,
                "loan", "loans", "bank loan", "education loan", "educational loan", "credit", "mudra", "interest subsidy");
        boolean hasScholarship = containsAnyWhole(normalizedNeed,
                "scholarship", "scholarships", "fellowship", "freeship", "stipend");
        boolean hasFarmer = containsAnyWhole(normalizedNeed,
                "farmer", "farmers", "farm", "farming", "crop", "crops", "agriculture", "agricultural", "cultivation", "paddy");
        boolean hasCropInsurance = containsAnyWhole(normalizedNeed,
                "crop insurance", "pmfby", "fasal bima", "crop loss", "crop damage", "rain damaged", "flood", "drought");
        boolean hasAgriEquipment = containsAnyWhole(normalizedNeed,
                "tractor", "machinery", "equipment", "implements", "harvester", "pump", "sprayer", "drip irrigation", "sprinkler");
        boolean hasDisability = containsAnyWhole(normalizedNeed,
                "disability", "disabled", "differently abled", "handicapped", "divyang");
        boolean hasPension = containsAnyWhole(normalizedNeed,
                "pension", "old age pension", "elderly pension", "disability pension", "widow pension");
        boolean hasSenior = containsAnyWhole(normalizedNeed,
                "senior citizen", "senior citizens", "elderly", "old age", "aged");
        boolean hasMaternity = containsAnyWhole(normalizedNeed,
                "maternity", "pregnant", "pregnancy", "delivery", "lactating", "expecting mother", "newborn");
        boolean hasHealth = containsAnyWhole(normalizedNeed,
                "health", "healthcare", "hospital", "hospitalization", "medical", "treatment", "surgery", "medicine");
        boolean hasBusiness = containsAnyWhole(normalizedNeed,
                "small business", "business", "entrepreneur", "entrepreneurship", "startup", "enterprise", "msme", "self employment");
        boolean hasEmploymentTraining = containsAnyWhole(normalizedNeed,
                "employment", "job", "jobs", "unemployed", "skill training", "skill", "apprenticeship", "vocational", "placement");
        boolean hasHousing = containsAnyWhole(normalizedNeed,
                "housing", "house", "home", "shelter", "pmay", "awas");
        boolean hasWomen = containsAnyWhole(normalizedNeed,
                "women", "woman", "female", "widow", "girl", "girl child", "single girl");
        boolean hasLpg = containsAnyWhole(normalizedNeed,
                "gas", "lpg", "cylinder", "cooking");

        // Primary fine-grained domain resolution (most specific sub-intents first)
        if (hasEducation && hasOverseas) {
            category = "Education";
            subIntent = hasLoan && !hasScholarship ? "EDUCATION_LOAN" : "OVERSEAS_EDUCATION";
            beneficiaryType = "STUDENT";
            occupation = "STUDENT";
            benefitType = hasScholarship ? "SCHOLARSHIP" : (hasLoan ? "EDUCATION_LOAN" : "SCHOLARSHIP");
            targetActivity = "STUDY_ABROAD";
            if ("UNSPECIFIED".equals(educationLevel)) {
                educationLevel = containsAnyWhole(normalizedNeed, "higher education", "higher studies")
                        ? "HIGHER_EDUCATION" : "HIGHER_EDUCATION";
            }
            addKeywords(keywords, "overseas", "abroad", "foreign", "study abroad", "higher education",
                    "scholarship", "student", "education");
            explicitRequirements.add("overseas_higher_education");
            explicitRequirements.add("study_abroad");
            if (hasScholarship) {
                explicitRequirements.add("scholarship_or_grant");
            }
            negativeConstraints.add("domestic_only_institutions");
            negativeConstraints.add("foreign_nationals_inbound");
            negativeConstraints.add("school_pre_matric_or_diploma_only");
            if (!hasLoan) {
                negativeConstraints.add("prefer_direct_scholarship_over_loan_only");
            }
            if ("UNSPECIFIED".equals(beneficiaryCategory)) {
                unknownAttributes.add("Community / Social Category (SC/ST/OBC/EBC/Minority)");
            }
            if (!hasDisability) {
                unknownAttributes.add("Disability status (applicable for PwD overseas scholarship)");
            }
            unknownAttributes.add("Annual family income");
            unknownAttributes.add("Age and target degree (Masters / PhD / Post-Doc)");
            unknownAttributes.add("Unconditional admission offer from recognized foreign university");
        } else if (hasEducation && hasLoan && !hasScholarship && !hasBusiness) {
            category = "Education";
            subIntent = "EDUCATION_LOAN";
            beneficiaryType = "STUDENT";
            occupation = "STUDENT";
            benefitType = "EDUCATION_LOAN";
            targetActivity = "EDUCATION_FINANCING";
            addKeywords(keywords, "education loan", "loan", "interest subsidy", "student", "college", "higher education");
            explicitRequirements.add("education_loan");
            negativeConstraints.add("grant_only_without_loan");
            unknownAttributes.add("Annual family income");
            unknownAttributes.add("Institution and course admission status");
        } else if (hasEducation) {
            category = "Education";
            subIntent = "DOMESTIC_EDUCATION";
            beneficiaryType = "STUDENT";
            occupation = "STUDENT";
            benefitType = hasScholarship ? "SCHOLARSHIP" : "GENERAL_SUPPORT";
            targetActivity = "DOMESTIC_STUDY";
            addKeywords(keywords, "student", "education", "scholarship", "college", "higher education", "financial assistance");
            unknownAttributes.add("Annual family income");
            unknownAttributes.add("Current course / institutional enrollment");
            if ("UNSPECIFIED".equals(beneficiaryCategory)) {
                unknownAttributes.add("Community / Social Category");
            }
        } else if (hasFarmer && hasAgriEquipment) {
            category = "Agriculture";
            subIntent = "AGRI_EQUIPMENT_SUBSIDY";
            beneficiaryType = "FARMER";
            occupation = "FARMER";
            benefitType = "SUBSIDY";
            targetActivity = "FARM_MECHANIZATION";
            addKeywords(keywords, "farmer", "agriculture", "tractor", "machinery", "equipment", "subsidy");
            explicitRequirements.add("agricultural_equipment_subsidy");
            negativeConstraints.add("crop_insurance_only");
            unknownAttributes.add("Landholding size / farmer registration");
        } else if (hasFarmer) {
            category = "Agriculture";
            subIntent = hasCropInsurance ? "CROP_INSURANCE" : "AGRI_SUPPORT";
            beneficiaryType = "FARMER";
            occupation = "FARMER";
            benefitType = hasCropInsurance ? "SUBSIDY" : "GENERAL_SUPPORT";
            targetActivity = hasCropInsurance ? "CROP_LOSS_RELIEF" : "FARMING_ASSISTANCE";
            addKeywords(keywords, "farmer", "agriculture", "crop", "crop insurance");
            if (hasCropInsurance) {
                explicitRequirements.add("crop_insurance_or_loss_relief");
                negativeConstraints.add("machinery_equipment_only");
            }
            unknownAttributes.add("Landholding / notified crop cultivation record");
        } else if (hasDisability && (hasPension || !hasSenior)) {
            category = "Social Welfare";
            subIntent = hasPension ? "DISABILITY_PENSION" : "DISABILITY_SUPPORT";
            beneficiaryType = "GENERAL";
            beneficiaryCategory = "UNSPECIFIED".equals(beneficiaryCategory) ? "DISABLED" : beneficiaryCategory;
            benefitType = hasPension ? "PENSION" : "FINANCIAL_ASSISTANCE";
            targetActivity = hasPension ? "DISABILITY_PENSION" : "DISABILITY_ASSISTANCE";
            addKeywords(keywords, "disability", "differently abled", hasPension ? "pension" : "welfare");
            explicitRequirements.add("disability_support");
            if (hasPension) {
                explicitRequirements.add("disability_pension");
                negativeConstraints.add("old_age_only_pension");
            }
            unknownAttributes.add("Disability percentage certificate (UDID)");
            unknownAttributes.add("Annual income");
        } else if (hasSenior || hasPension) {
            category = "Social Welfare";
            subIntent = hasWomen && containsAnyWhole(normalizedNeed, "widow") ? "WIDOW_PENSION" : "OLD_AGE_PENSION";
            beneficiaryType = "SENIOR_CITIZEN";
            benefitType = hasPension ? "PENSION" : "GENERAL_SUPPORT";
            targetActivity = "PENSION_SUPPORT";
            addKeywords(keywords, "senior citizen", "elderly", "pension", "old age");
            if (hasPension && !hasDisability) {
                negativeConstraints.add("disability_only_pension");
            }
            unknownAttributes.add("Age verification");
            unknownAttributes.add("BPL / annual income status");
        } else if (hasMaternity) {
            category = "Women and Child";
            subIntent = "MATERNITY_ASSISTANCE";
            beneficiaryType = "WOMAN";
            benefitType = "FINANCIAL_ASSISTANCE";
            targetActivity = "MATERNITY_CARE";
            addKeywords(keywords, "maternity", "pregnant", "pregnancy", "women", "health", "financial assistance");
            explicitRequirements.add("maternity_benefit");
            unknownAttributes.add("Pregnancy / childbirth registration");
        } else if (hasBusiness || (hasLoan && !hasEmploymentTraining)) {
            category = "Business & Entrepreneurship";
            subIntent = "BUSINESS_LOAN";
            beneficiaryType = "GENERAL";
            occupation = "ENTREPRENEUR";
            benefitType = "FINANCIAL_ASSISTANCE";
            targetActivity = "BUSINESS_CREDIT";
            addKeywords(keywords, "loan", "bank loan", "business", "entrepreneurship", "msme");
            if (hasLoan) {
                explicitRequirements.add("business_loan_or_credit");
                negativeConstraints.add("training_only_without_credit");
            }
            unknownAttributes.add("Business registration / project proposal");
        } else if (hasEmploymentTraining) {
            category = "Skills & Employment";
            subIntent = "EMPLOYMENT_TRAINING";
            occupation = "UNEMPLOYED";
            benefitType = "SKILL_TRAINING";
            targetActivity = "SKILL_TRAINING";
            addKeywords(keywords, "employment", "job", "skills", "training");
            explicitRequirements.add("skill_training_or_employment");
            negativeConstraints.add("business_loan_only");
            unknownAttributes.add("Age and educational qualification");
        } else if (hasHousing) {
            category = "Housing & Shelter";
            subIntent = "HOUSING_ASSISTANCE";
            benefitType = "FINANCIAL_ASSISTANCE";
            targetActivity = "HOUSING_CONSTRUCTION_OR_PURCHASE";
            addKeywords(keywords, "housing", "house", "shelter");
            unknownAttributes.add("Existing pucca house ownership status");
            unknownAttributes.add("Annual household income");
        } else if (hasWomen) {
            category = "Women and Child";
            subIntent = "WOMEN_WELFARE";
            beneficiaryType = "WOMAN";
            targetActivity = "WOMEN_EMPOWERMENT";
            addKeywords(keywords, "women", "woman", "female");
        } else if (hasHealth) {
            category = "Healthcare";
            subIntent = containsAnyWhole(normalizedNeed, "insurance", "cashless", "card") ? "HEALTH_INSURANCE" : "HEALTH_TREATMENT";
            benefitType = "HEALTHCARE_SUPPORT";
            targetActivity = "MEDICAL_CARE";
            addKeywords(keywords, "healthcare", "hospital", "health", "medical");
            negativeConstraints.add("maternity_only");
            unknownAttributes.add("Household income / ration card / BPL status");
        } else if (hasLpg) {
            category = "Social Welfare";
            subIntent = "HOUSEHOLD_ENERGY";
            addKeywords(keywords, "lpg", "gas", "household");
        }

        if ("GENERAL".equals(beneficiaryType) && hasEducation) {
            beneficiaryType = "STUDENT";
            occupation = "STUDENT";
        }
        if ("GENERAL".equals(category) && containsAnyWhole(normalizedNeed, "financial", "assistance", "fund", "money", "scholarship", "freeship")) {
            benefitType = "FINANCIAL_ASSISTANCE";
        }

        if (!"UNSPECIFIED".equals(beneficiaryCategory)) {
            explicitRequirements.add("category_" + beneficiaryCategory.toLowerCase(Locale.ROOT));
        }
        if (INCOME_CUE.matcher(need).find()) {
            unknownAttributes.remove("Annual family income");
            unknownAttributes.remove("Annual household income");
            unknownAttributes.remove("Annual income");
        }
        if (AGE_CUE.matcher(need).find()) {
            unknownAttributes.remove("Age verification");
        }

        // Detect explicit negations ("not a loan", "no collateral", "without institutional sponsorship", etc.)
        if (containsAnyWhole(normalizedNeed, "not a loan", "no loan", "without loan", "not loan", "no credit")) {
            negativeConstraints.add("exclude_loan_only");
        }
        if (containsAnyWhole(normalizedNeed, "not for school", "college only", "not school")) {
            negativeConstraints.add("school_pre_matric_or_diploma_only");
        }
        if (containsAnyWhole(normalizedNeed, "without disability", "not disabled")) {
            negativeConstraints.add("disability_only_restriction");
        }

        if ("GENERAL".equals(applicantType)) {
            applicantType = refineApplicantType(normalizedNeed, beneficiaryType, hasEducation, hasFarmer);
        }

        List<String> distinctiveSubjectTokens = new ArrayList<>();
        String[] tokens = normalizedNeed.split("\\s+");
        for (String token : tokens) {
            if (token.length() >= 2 && !STOP_WORDS.contains(token) && !GENERIC_QUERY_TERMS.contains(token)) {
                addKeywords(keywords, token);
                if (token.length() >= 3 && !isStateToken(homeState, token)) {
                    distinctiveSubjectTokens.add(token);
                }
            }
        }

        String queryClarity = "CLEAR";
        List<String> clarificationQuestions = new ArrayList<>();
        if ("GENERAL".equals(category) && "GENERAL".equals(subIntent) && distinctiveSubjectTokens.isEmpty()) {
            queryClarity = "INSUFFICIENT_INFO";
            clarificationQuestions.add("Which type of government support are you looking for (e.g., scholarship, farmer crop support, healthcare, pension, housing, or employment/business)?");
            clarificationQuestions.add("Who is the primary applicant (e.g., student, farmer, senior citizen, woman, researcher, NGO, or institution)?");
            if ("UNSPECIFIED".equals(homeState)) {
                clarificationQuestions.add("Which state or union territory do you reside in?");
            }
        }

        return new WorkflowIntent(
                category,
                subIntent,
                beneficiaryType,
                applicantType,
                beneficiaryCategory,
                benefitType,
                homeState,
                occupation,
                educationLevel,
                targetActivity,
                queryClarity,
                keywords,
                new ArrayList<>(explicitRequirements),
                new ArrayList<>(negativeConstraints),
                new ArrayList<>(unknownAttributes),
                clarificationQuestions
        );
    }

    private String extractApplicantType(String normalizedNeed) {
        if (containsAnyWhole(normalizedNeed,
                "we are a university", "we are an institution", "we are a college", "we are a school",
                "our university", "our college", "our school", "educational institution", "host institution",
                "university department", "institute seeking", "college seeking", "school seeking")) {
            return "EDUCATIONAL_INSTITUTION";
        }
        if (containsAnyWhole(normalizedNeed,
                "we are an ngo", "our ngo", "non governmental organization", "non profit organization",
                "voluntary organization", "voluntary organisation", "charitable trust", "registered society",
                "ngo seeking", "trust seeking")) {
            return "NGO_ORGANIZATION";
        }
        if (containsAnyWhole(normalizedNeed,
                "our company", "private limited", "msme unit", "manufacturing unit", "factory",
                "business enterprise", "enterprise seeking", "company seeking", "corporate entity")) {
            return "BUSINESS_ENTERPRISE";
        }
        if (containsAnyWhole(normalizedNeed,
                "postdoc", "post doctoral", "postdoctoral", "principal investigator",
                "research scientist", "faculty member", "assistant professor", "professor", "researcher")) {
            return "RESEARCHER";
        }
        if (containsAnyWhole(normalizedNeed,
                "salaried employee", "government employee", "in service officer", "factory worker",
                "epf", "esic", "labourer", "construction worker", "wage worker", "employee")) {
            return "EMPLOYEE";
        }
        return "GENERAL";
    }

    private String refineApplicantType(String normalizedNeed, String beneficiaryType, boolean hasEducation, boolean hasFarmer) {
        if (hasFarmer || "FARMER".equalsIgnoreCase(beneficiaryType)) {
            return "FARMER";
        }
        if (hasEducation || "STUDENT".equalsIgnoreCase(beneficiaryType)) {
            return "STUDENT";
        }
        if (!"GENERAL".equalsIgnoreCase(beneficiaryType)
                || containsAnyWhole(normalizedNeed, "citizen", "resident", "person", "individual", "family", "household", "widow", "mother", "father")) {
            return "INDIVIDUAL_CITIZEN";
        }
        return "GENERAL";
    }

    private boolean isStateToken(String homeState, String token) {
        if (homeState == null || "UNSPECIFIED".equals(homeState)) {
            return false;
        }
        String normState = " " + normalizeText(homeState) + " ";
        return normState.contains(" " + token + " ");
    }

    private String extractHomeState(String normalizedNeed) {
        for (String state : INDIAN_STATES) {
            if (containsAnyWhole(normalizedNeed, normalizeText(state))) {
                return state;
            }
        }
        return "UNSPECIFIED";
    }

    private String extractExplicitBeneficiaryCategory(String normalizedNeed) {
        if (containsAnyWhole(normalizedNeed, "scheduled caste", "adi dravidar", "sc")) {
            return "SC";
        }
        if (containsAnyWhole(normalizedNeed, "scheduled tribe", "st")) {
            return "ST";
        }
        if (containsAnyWhole(normalizedNeed, "other backward", "obc", "mbc", "dnc", "sebc", "backward class")) {
            return "OBC";
        }
        if (containsAnyWhole(normalizedNeed, "ebc", "economically backward", "ews")) {
            return "EBC";
        }
        if (containsAnyWhole(normalizedNeed, "minority", "minorities")) {
            return "MINORITY";
        }
        return "UNSPECIFIED";
    }

    private String extractEducationLevel(String normalizedNeed) {
        if (containsAnyWhole(normalizedNeed, "phd", "doctoral", "post doctoral", "postdoctoral")) {
            return "DOCTORAL";
        }
        if (containsAnyWhole(normalizedNeed, "postgraduate", "post graduate", "masters", "master degree", "pg", "mphil")) {
            return "POSTGRADUATE";
        }
        if (containsAnyWhole(normalizedNeed, "undergraduate", "bachelor", "bachelors", "btech", "b tech", "degree", "ug")) {
            return "UNDERGRADUATE";
        }
        if (containsAnyWhole(normalizedNeed, "higher education", "higher studies", "college", "university")) {
            return "HIGHER_EDUCATION";
        }
        if (containsAnyWhole(normalizedNeed, "diploma", "polytechnic", "iti")) {
            return "DIPLOMA";
        }
        if (containsAnyWhole(normalizedNeed, "school", "class viii", "class ix", "class x", "class xii", "10th", "12th", "pre matric", "higher secondary")) {
            return "SCHOOL";
        }
        return "UNSPECIFIED";
    }

    private boolean containsAnyWhole(String normalizedText, String... phrases) {
        String padded = " " + normalizedText + " ";
        for (String phrase : phrases) {
            String normPhrase = normalizeText(phrase);
            if (!normPhrase.isBlank() && padded.contains(" " + normPhrase + " ")) {
                return true;
            }
        }
        return false;
    }

    private String normalizeText(String raw) {
        return raw == null ? "" : raw.toLowerCase(Locale.ROOT)
                .replace('&', ' ')
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private void addKeywords(List<String> keywords, String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank() && !keywords.contains(value)) {
                keywords.add(value);
            }
        }
    }
}
