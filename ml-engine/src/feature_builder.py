"""
Feature Engineering and Preprocessing Builder Module.
Constructs the ranking feature matrix with strict exclusion of sensitive attributes,
robust zero-cap margin handling, and decoupled missingness representation.
"""

from typing import List, Dict, Any, Set
import numpy as np
import pandas as pd


# Explicit list of sensitive attributes that MUST NEVER be fed to the LightGBM ranker
PROHIBITED_SENSITIVE_COLUMNS: Set[str] = {
    "citizen_category",
    "citizen_gender",
    "citizen_disability",
    "caste_criteria",
    "gender_criteria",
    "disability_required",
    "caste_match_flag",
    "gender_match_flag",
    "disability_match_flag",
    "parsed_caste_list",
    "bpl_required",
    # PII
    "fullName", "name",
    "aadhaarNumber", "aadhaar",
    "panNumber", "pan",
    "accountHolderName", "accountNumber", "ifscCode", "bankName", "branch",
    "address",
}


def calculate_normalized_income_margin(
    citizen_income: float,
    citizen_income_missing: int,
    scheme_income_cap: float,
    income_cap_status: str,
) -> float:
    """
    Calculate normalized income margin without division-by-zero on zero-cap schemes.
    Formula from DATASET_DESIGN.md Section 7.2:
    - 0.0 if UNRESTRICTED, UNKNOWN, or citizen_income_missing == 1
    - 0.0 if cap == 0 and citizen_income == 0
    - -1.0 if cap == 0 and citizen_income > 0 (strict violation of zero-income condition)
    - (cap - income) / cap if cap > 0 and status is RESTRICTED
    """
    if citizen_income_missing == 1 or income_cap_status in ("UNRESTRICTED", "UNKNOWN"):
        return 0.0

    if scheme_income_cap == 0.0:
        return 0.0 if citizen_income <= 0.0 else -1.0

    if scheme_income_cap > 0.0 and income_cap_status == "RESTRICTED":
        margin = (scheme_income_cap - citizen_income) / scheme_income_cap
        # Clip to [-2.0, 1.0] for stable gradient splits
        return round(float(np.clip(margin, -2.0, 1.0)), 4)

    return 0.0


def calculate_age_in_bounds(
    citizen_age: int,
    scheme_age_min: int,
    scheme_age_max: int,
    age_min_status: str,
    age_max_status: str,
) -> int:
    """
    Determine if citizen age is inside verified scheme bounds.
    If bounds are UNKNOWN, returns 0 (do not assume compliance).
    If bounds are UNRESTRICTED, constraint is satisfied.
    """
    min_ok = True
    if age_min_status == "RESTRICTED":
        min_ok = (citizen_age >= scheme_age_min)
    elif age_min_status == "UNKNOWN":
        min_ok = False

    max_ok = True
    if age_max_status == "RESTRICTED":
        max_ok = (citizen_age <= scheme_age_max)
    elif age_max_status == "UNKNOWN":
        max_ok = False

    return 1 if (min_ok and max_ok) else 0


def calculate_doc_readiness(
    citizen_held_docs: str,
    scheme_required_docs: str,
    docs_status: str,
) -> float:
    """
    Calculate document overlap ratio without division-by-zero.
    """
    if docs_status == "NO_DOCS_REQUIRED":
        return 1.0
    if docs_status == "UNKNOWN":
        return 0.0

    held_set = set(d.strip().upper() for d in (citizen_held_docs or "").split(",") if d.strip())
    req_text = (scheme_required_docs or "").upper()

    # Common document tags
    common_tags = ["AADHAAR", "INCOME_CERTIFICATE", "STUDENT_CERTIFICATE", "FARMER_LAND_RECORD", "BANK_PASSBOOK"]
    matched = 0
    total_req = 0

    for tag in common_tags:
        if tag in req_text:
            total_req += 1
            if tag in held_set:
                matched += 1

    if total_req == 0:
        return 0.5  # Neutral readiness for unparsed textual requirements

    return round(float(matched / total_req), 4)


def build_pair_record(
    scenario_dict: Dict[str, Any],
    scheme_row: pd.Series,
    semantic_sim: float,
    category_overlap: str,
    persona_alignment: str,
    relevance_grade: int,
) -> Dict[str, Any]:
    """
    Assemble a single candidate pair record with clean features and target label.
    """
    st_match = 1 if (
        scheme_row["scheme_state"] in (scenario_dict["citizen_state"], "All India") or
        scheme_row["scheme_level"] == "Central"
    ) else 0

    cat_match = 1 if category_overlap in ("EXACT", "OVERLAP") else 0
    per_match = 1 if persona_alignment in ("EXACT", "BROAD") else 0

    inc_margin = calculate_normalized_income_margin(
        citizen_income=scenario_dict["citizen_income"],
        citizen_income_missing=scenario_dict["citizen_income_missing"],
        scheme_income_cap=scheme_row["scheme_income_cap"],
        income_cap_status=scheme_row["income_cap_status"],
    )

    age_bounds = calculate_age_in_bounds(
        citizen_age=scenario_dict["citizen_age"],
        scheme_age_min=scheme_row["scheme_age_min"],
        scheme_age_max=scheme_row["scheme_age_max"],
        age_min_status=scheme_row["age_min_status"],
        age_max_status=scheme_row["age_max_status"],
    )

    doc_ratio = calculate_doc_readiness(
        citizen_held_docs=scenario_dict["citizen_held_docs"],
        scheme_required_docs=scheme_row["documents_required"],
        docs_status=scheme_row["docs_status"],
    )

    record = {
        # Identifiers
        "sample_id": f"SMP_{scenario_dict['workflow_id']:04d}_{scheme_row['scheme_id']:05d}",
        "workflow_id": scenario_dict["workflow_id"],
        "scenario_family_id": scenario_dict["scenario_family_id"],
        "scheme_id": scheme_row["scheme_id"],
        "scheme_name": scheme_row["scheme_name"],
        "query_text": scenario_dict["query_text"],

        # Citizen Context (Non-Sensitive)
        "citizen_state": scenario_dict["citizen_state"],
        "citizen_age": scenario_dict["citizen_age"],
        "citizen_income": scenario_dict["citizen_income"],
        "citizen_income_missing": scenario_dict["citizen_income_missing"],
        "citizen_is_student": scenario_dict["citizen_is_student"],
        "citizen_is_farmer": scenario_dict["citizen_is_farmer"],

        # Scheme Attributes
        "scheme_category": scheme_row["scheme_category"],
        "scheme_state": scheme_row["scheme_state"],
        "scheme_level": scheme_row["scheme_level"],
        "scheme_beneficiary_role": scheme_row["scheme_beneficiary_role"],
        "scheme_income_cap": scheme_row["scheme_income_cap"],
        "income_cap_status": scheme_row["income_cap_status"],
        "age_min_status": scheme_row["age_min_status"],
        "age_max_status": scheme_row["age_max_status"],
        "docs_status": scheme_row["docs_status"],

        # Derived Cross Features
        "semantic_similarity": round(float(semantic_sim), 4),
        "state_match_flag": st_match,
        "category_match_flag": cat_match,
        "persona_match_flag": per_match,
        "income_margin_normalized": inc_margin,
        "age_in_bounds_flag": age_bounds,
        "doc_readiness_ratio": doc_ratio,

        # Target Label (Weakly Supervised Pseudo-Label)
        "relevance_grade": relevance_grade,
    }

    return record
