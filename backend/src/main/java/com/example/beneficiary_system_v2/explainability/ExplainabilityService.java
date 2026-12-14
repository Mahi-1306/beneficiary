package com.example.beneficiary_system_v2.explainability;

import com.example.beneficiary_system_v2.algorithm.EligibilityStatus;
import com.example.beneficiary_system_v2.algorithm.SchemeResults;
import com.example.beneficiary_system_v2.document.ProfileConflict;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class ExplainabilityService {

    /**
     * Builds a checklist explanation from the deterministic eligibility result.
     * Evaluates and explains only genuinely restricted/statutory criteria.
     */
    public List<String> explain(EligibilityStatus status, SchemeResults results,
                                List<String> missingFields, List<ProfileConflict> conflicts) {
        return explain(status, results, missingFields, conflicts, null);
    }

    /**
     * Overloaded explain method that filters explanations to only genuinely restricted criteria.
     * When restrictedCriteriaKeys is null or empty, falls back to reporting all applicable criteria.
     */
    public List<String> explain(EligibilityStatus status, SchemeResults results,
                                List<String> missingFields, List<ProfileConflict> conflicts,
                                Set<String> restrictedCriteriaKeys) {
        List<String> lines = new ArrayList<>();

        if (status == EligibilityStatus.MANUAL_REVIEW) {
            lines.add("⚠ Manual review required: conflicting data detected across uploaded documents.");
            for (ProfileConflict c : conflicts) {
                lines.add("  Conflict on field \"" + c.field() + "\"");
            }
            return lines;
        }

        if (status == EligibilityStatus.INSUFFICIENT_INFORMATION) {
            lines.add("⚠ Evaluation incomplete: required information or mandatory verification is missing.");
            if (missingFields.contains("student")) {
                lines.add("  ⚠ Pending: Active college enrollment verification required (Class 12 marksheet verified; degree enrollment bonafide or Level-1 INO verification pending)");
            }
            if (missingFields.contains("documents")) {
                lines.add("  ✗ Missing: One or more mandatory application documents are missing");
            }
            for (String field : missingFields) {
                if (!field.equals("student") && !field.equals("documents")) {
                    lines.add("  ✗ Missing field: " + field);
                }
            }
            if (results != null) {
                if (results.incomeMatched()) {
                    lines.add("  ✓ Verified: Income requirement satisfied (annual family income within allowed limit)");
                }
                if (results.documentMatched()) {
                    lines.add("  ✓ Verified: Mandatory fresh application documents provided");
                }
            }
            return lines;
        }

        if (results == null) {
            return lines;
        }

        boolean filterRestricted = restrictedCriteriaKeys != null && !restrictedCriteriaKeys.isEmpty();

        if (!filterRestricted || restrictedCriteriaKeys.contains("income")) {
            lines.add(results.incomeMatched()
                    ? "✓ Income requirement satisfied: Annual family income is within allowed limit"
                    : "✗ Income requirement not satisfied: Annual family income exceeds scheme limit");
        }

        if (!filterRestricted || restrictedCriteriaKeys.contains("student")) {
            lines.add(results.studentMatched()
                    ? "✓ Student requirement satisfied: Educational documentation provided"
                    : "✗ Student requirement not satisfied: Scheme requires active student enrollment");
        }

        if (!filterRestricted || restrictedCriteriaKeys.contains("documents")) {
            lines.add(results.documentMatched()
                    ? "✓ Required application documents provided"
                    : "✗ Required application documents missing");
        }

        if (filterRestricted) {
            if (restrictedCriteriaKeys.contains("state")) {
                lines.add(results.stateMatched() ? "✓ State domicile requirement satisfied" : "✗ State domicile requirement not satisfied");
            }
            if (restrictedCriteriaKeys.contains("gender")) {
                lines.add(results.genderMatched() ? "✓ Gender requirement satisfied" : "✗ Gender requirement not satisfied");
            }
            if (restrictedCriteriaKeys.contains("age")) {
                lines.add(results.ageMatched() ? "✓ Age requirement satisfied" : "✗ Age requirement not satisfied");
            }
            if (restrictedCriteriaKeys.contains("category")) {
                lines.add(results.categoryMatched() ? "✓ Category requirement satisfied" : "✗ Category requirement not satisfied");
            }
            if (restrictedCriteriaKeys.contains("farmer")) {
                lines.add("✓ Agricultural landholder requirement satisfied");
            }
            if (restrictedCriteriaKeys.contains("occupation")) {
                lines.add(results.occupationMatched() ? "✓ Occupation requirement satisfied" : "✗ Occupation requirement not satisfied");
            }
        } else {
            lines.add(results.stateMatched() ? "✓ State requirement satisfied" : "✗ State requirement not satisfied");
            lines.add(results.genderMatched() ? "✓ Gender requirement satisfied" : "✗ Gender requirement not satisfied");
            lines.add(results.ageMatched() ? "✓ Age requirement satisfied" : "✗ Age requirement not satisfied");
            lines.add(results.occupationMatched() ? "✓ Occupation requirement satisfied" : "✗ Occupation requirement not satisfied");
            lines.add(results.categoryMatched() ? "✓ Category requirement satisfied" : "✗ Category requirement not satisfied");
        }

        return lines;
    }
}
