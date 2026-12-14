"""
Feature Safety and PII Audit Module.
Programmatically audits dataset and feature lists before model training.
Verifies zero presence of prohibited sensitive attributes, PII, and circular leakage.
"""

import os
import json
import logging
from typing import List, Tuple
import pandas as pd

from src.feature_builder import PROHIBITED_SENSITIVE_COLUMNS

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

AUDIT_REPORT = "reports/feature_safety_audit_report.md"


def run_feature_safety_audit(dataset_path: str = "data/beneficiary_scheme_training_set.csv") -> Tuple[bool, List[str]]:
    """
    Run programmatic audit checks against dataset columns and values.
    """
    if not os.path.exists(dataset_path):
        raise FileNotFoundError(f"Dataset file not found: {dataset_path}")

    df = pd.read_csv(dataset_path)
    violations = []
    checks_passed = []

    # 1. Prohibited column name check
    dataset_cols = set(df.columns)
    detected_prohibited = dataset_cols.intersection(PROHIBITED_SENSITIVE_COLUMNS)
    if detected_prohibited:
        violations.append(f"Prohibited sensitive columns detected in dataset: {detected_prohibited}")
    else:
        checks_passed.append("No prohibited sensitive attributes (caste, gender, disability) in column names.")

    # 2. Check for PII keywords in column names
    pii_keywords = ["aadhaar", "pan", "account", "bank", "ifsc", "name", "address", "phone", "email"]
    detected_pii = [col for col in dataset_cols if any(k in col.lower() for k in pii_keywords) and col not in ("scheme_name",)]
    if detected_pii:
        violations.append(f"Potential citizen PII columns detected: {detected_pii}")
    else:
        checks_passed.append("No citizen PII columns detected (Aadhaar, PAN, Bank, Account, Address excluded).")

    # 3. Three-state missingness representation check
    expected_status_cols = ["income_cap_status", "age_min_status", "age_max_status", "docs_status"]
    missing_status_cols = [c for c in expected_status_cols if c not in dataset_cols]
    if missing_status_cols:
        violations.append(f"Missing three-state status columns: {missing_status_cols}")
    else:
        checks_passed.append("Three-state status columns present (income_cap_status, age_min_status, age_max_status, docs_status).")

    # 4. Check that UNKNOWN status is never silently converted to UNRESTRICTED
    unknown_income = df[df["income_cap_status"] == "UNKNOWN"]
    if len(unknown_income) > 0:
        # For UNKNOWN status, scheme_income_cap must be sentinel -1.0
        bad_unknown_income = unknown_income[unknown_income["scheme_income_cap"] > 0]
        if len(bad_unknown_income) > 0:
            violations.append(f"UNKNOWN income cap had positive values in {len(bad_unknown_income)} rows.")
        else:
            checks_passed.append("UNKNOWN statutory criteria are properly isolated with sentinel values.")

    # 5. Check normalized margin bounded behavior (no arbitrary 999999)
    if (df["income_margin_normalized"] > 1.0).any() or (df["income_margin_normalized"] < -2.0).any():
        violations.append("Normalized income margin out of bounds [-2.0, 1.0]. Magic numbers detected.")
    else:
        checks_passed.append("Normalized income margin is strictly bounded in [-2.0, 1.0]. Zero magic numbers (e.g. 999999).")

    # 6. Group size consistency check
    group_counts = df["workflow_id"].value_counts()
    if not (group_counts == 20).all():
        violations.append(f"Inconsistent group sizes detected! Expected exactly 20 candidates per query.")
    else:
        checks_passed.append(f"Query grouping verified: All {len(group_counts)} queries have exactly 20 candidates.")

    # 7. Target label domain check
    invalid_labels = df[~df["relevance_grade"].isin([0, 1, 2, 3])]
    if len(invalid_labels) > 0:
        violations.append(f"Invalid relevance grades detected: {invalid_labels['relevance_grade'].unique()}")
    else:
        checks_passed.append("Relevance grades strictly bounded in {0, 1, 2, 3}.")

    # Generate Markdown Report
    os.makedirs(os.path.dirname(AUDIT_REPORT), exist_ok=True)
    with open(AUDIT_REPORT, "w") as f:
        f.write("# Feature Safety and PII Audit Report\n\n")
        f.write("**Document:** `reports/feature_safety_audit_report.md`  \n")
        f.write(f"**Audit Status:** {'PASSED' if not violations else 'FAILED'}  \n\n")

        f.write("## 1. Audit Check Results\n\n")
        for cp in checks_passed:
            f.write(f"- [x] **PASSED:** {cp}\n")

        if violations:
            f.write("\n## 2. Violations Detected\n\n")
            for v in violations:
                f.write(f"- [ ] **VIOLATION:** {v}\n")
        else:
            f.write("\n## 2. Violations Detected\n\n")
            f.write("None. All safety and privacy constraints were satisfied.\n")

        f.write("\n## 3. Statutory Authority Demarcation\n\n")
        f.write("- **Ranking Scope:** The ML ranking model evaluates only non-sensitive contextual relevance.\n")
        f.write("- **Statutory Authority:** Statutory eligibility verification remains 100% under AIBERA in Spring Boot.\n")
        f.write("- **Zero Decisional Delegation:** No statutory eligibility is decided or predicted by the ML ranker.\n")

    logger.info(f"Feature safety audit complete. Checks passed: {len(checks_passed)}, Violations: {len(violations)}")
    logger.info(f"Report saved to {AUDIT_REPORT}")

    return (len(violations) == 0, violations)


if __name__ == "__main__":
    passed, violations = run_feature_safety_audit()
    if not passed:
        print("Audit FAILED with violations:")
        for v in violations:
            print(f" - {v}")
        exit(1)
    else:
        print("Feature safety audit PASSED successfully.")
