package com.example.beneficiary_system_v2.workflow;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class DeterministicIntentService {

    private static final Set<String> STOP_WORDS = Set.of(
            "for", "in", "the", "a", "an", "and", "or", "to", "of", "my", "i", "am", "looking",
            "need", "want", "help", "with", "please", "me", "is", "are", "by", "at", "on", "from"
    );

    private static final Set<String> GENERIC_QUERY_TERMS = Set.of(
            "support", "benefit", "scheme", "subsidy", "assistance", "aid", "government",
            "financial", "welfare", "service", "program"
    );

    public WorkflowIntent deriveIntent(String need) {
        String normalizedNeed = need.toLowerCase(Locale.ROOT);
        List<String> keywords = new ArrayList<>();

        String category = "GENERAL";
        String beneficiaryType = "GENERAL";
        String benefitType = "GENERAL_SUPPORT";
        if (containsAny(normalizedNeed, "student", "education", "school", "college", "scholarship", "university", "ug", "freeship")) {
            category = "Education";
            beneficiaryType = "STUDENT";
            benefitType = "GENERAL_SUPPORT";
            addKeywords(keywords, "student", "education", "scholarship", "college", "higher education", "financial assistance");
        } else if (containsAny(normalizedNeed, "farmer", "farm", "crop", "agriculture", "cultivation")) {
            category = "Agriculture";
            beneficiaryType = "FARMER";
            benefitType = containsAny(normalizedNeed, "insurance") ? "SUBSIDY" : "GENERAL_SUPPORT";
            addKeywords(keywords, "farmer", "agriculture", "crop", "crop insurance");
        } else if (containsAny(normalizedNeed, "senior citizen", "elderly", "old age", "pension")) {
            category = "Social Welfare";
            beneficiaryType = "SENIOR_CITIZEN";
            addKeywords(keywords, "senior citizen", "elderly", "pension");
        } else if (containsAny(normalizedNeed, "loan", "bank loan", "small business", "business", "entrepreneur")) {
            category = "Business & Entrepreneurship";
            benefitType = "FINANCIAL_ASSISTANCE";
            addKeywords(keywords, "loan", "bank loan", "business", "entrepreneurship");
        } else if (containsAny(normalizedNeed, "disability", "disabled", "differently abled")) {
            category = "Social Welfare";
            addKeywords(keywords, "disability", "differently abled");
        } else if (containsAny(normalizedNeed, "employment", "job", "unemployed", "skill training")) {
            category = "Skills & Employment";
            addKeywords(keywords, "employment", "job", "skills", "training");
        } else if (containsAny(normalizedNeed, "housing", "house", "home", "shelter")) {
            category = "Housing & Shelter";
            addKeywords(keywords, "housing", "house", "shelter");
        } else if (containsAny(normalizedNeed, "women", "woman", "female", "widow")) {
            category = "Women and Child";
            beneficiaryType = "WOMAN";
            addKeywords(keywords, "women", "woman", "female");
        } else if (containsAny(normalizedNeed, "health", "hospital", "medical", "treatment")) {
            category = "Healthcare";
            addKeywords(keywords, "healthcare", "hospital", "health");
        } else if (containsAny(normalizedNeed, "gas", "lpg", "cylinder", "cooking")) {
            category = "Social Welfare";
            addKeywords(keywords, "lpg", "gas", "household");
        }

        if ("GENERAL".equals(beneficiaryType) && containsAny(normalizedNeed, "student", "school", "college", "ug", "freeship")) {
            beneficiaryType = "STUDENT";
        }
        if ("GENERAL".equals(category) && containsAny(normalizedNeed, "financial", "assistance", "fund", "money", "scholarship", "freeship")) {
            benefitType = "FINANCIAL_ASSISTANCE";
        }

        // Add extracted words from user's need as direct keywords
        String[] tokens = normalizedNeed.replaceAll("[^a-z0-9\\s]", " ").split("\\s+");
        for (String token : tokens) {
            if (token.length() >= 2 && !STOP_WORDS.contains(token) && !GENERIC_QUERY_TERMS.contains(token)) {
                addKeywords(keywords, token);
            }
        }

        return new WorkflowIntent(category, beneficiaryType, benefitType, keywords);
    }

    private boolean containsAny(String text, String... values) {
        for (String value : values) {
            if (text.contains(value)) {
                return true;
            }
        }
        return false;
    }

    private void addKeywords(List<String> keywords, String... values) {
        for (String value : values) {
            if (!keywords.contains(value)) {
                keywords.add(value);
            }
        }
    }
}
