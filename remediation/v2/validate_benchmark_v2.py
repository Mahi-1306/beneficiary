"""
Comprehensive Validation Suite for Smart Benefit AI Benchmark V2.
Validates schema v2.0.0 integrity, MySQL parity, text completeness, HTML cleaning,
grouped blind ordering, pilot stratified quotas, zero prefilled labels, and checksums.
"""

from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path
from typing import Any, Dict, List

import mysql.connector
import pandas as pd

V2_DIR = Path(__file__).resolve().parent
REPO_ROOT = V2_DIR.parents[1]
if str(V2_DIR) not in sys.path:
    sys.path.insert(0, str(V2_DIR))

from build_benchmark_v2 import (  # noqa: E402
    ANNOTATION_ENTRY_COLUMNS,
    BENCHMARK_VERSION,
    CONTEXT_COLUMNS,
    DB_CONFIG,
    PILOT_PROVENANCE_QUOTAS,
    SCHEMA_VERSION,
    SCHEMES_CACHE_PATH,
    V1_PROVENANCE_PATH,
    V1_UNLABELED_PATH,
    V2_MANIFEST_PATH,
    V2_PILOT_A_PATH,
    V2_PILOT_B_PATH,
    V2_PROVENANCE_PATH,
    V2_SHEET_A_PATH,
    V2_SHEET_B_PATH,
    V2_UNLABELED_PATH,
    clean_html_preserving_content,
    sha256_file,
)

EXPECTED_FULL_COLUMNS = CONTEXT_COLUMNS + ANNOTATION_ENTRY_COLUMNS
EXPECTED_GLOBAL_QUOTAS = {
    "IN_STATE_OR_CENTRAL_SEMANTIC": 150,
    "SAME_STATE_CATEGORY_CORE": 100,
    "ADJACENT_DOMAIN": 100,
    "HARD_DISJOINT_NEGATIVE": 75,
    "CONTROLLED_OUT_OF_STATE": 75,
}
PROHIBITED_SHEET_COLUMNS = {
    "semantic_similarity",
    "candidate_source",
    "retrieval_rank_in_pool",
    "caste_criteria",
    "gender_criteria",
    "disability_required",
    "bpl_required",
    "aibera_eligible",
    "predicted_grade",
}
RESIDUAL_HTML_TAG_RE = re.compile(
    r"</?(?:br|p|div|li|ul|ol|span|strong|b|em|i|u|a|small|sup|sub|font|label|table|tbody|thead|tr|td|th|h[1-6])\b[^>]*>",
    re.IGNORECASE,
)
RESIDUAL_HTML_ENTITY_RE = re.compile(r"&(?:amp|lt|gt|quot|nbsp|#39|#8377|#x[0-9a-f]+|#[0-9]+);", re.IGNORECASE)


def _scenario_blocks(df: pd.DataFrame) -> List[str]:
    """Return ordered list of unique scenario blocks verifying contiguity."""
    blocks: List[str] = []
    seen = set()
    prev = None
    for sid in df["scenario_id"].astype(str).tolist():
        if sid != prev:
            if sid in seen:
                raise AssertionError(f"Non-contiguous scenario block detected for {sid}")
            seen.add(sid)
            blocks.append(sid)
            prev = sid
    return blocks


def _assert_all_entry_columns_blank(df: pd.DataFrame, label: str) -> None:
    for col in ANNOTATION_ENTRY_COLUMNS:
        if col not in df.columns:
            raise AssertionError(f"{label}: Missing annotation column {col}")
        non_empty = df[col].fillna("").astype(str).str.strip() != ""
        count = int(non_empty.sum())
        if count > 0:
            raise AssertionError(f"{label}: Found {count} prefilled entries in '{col}'")


def run_all_validations(check_manifest: bool = True) -> Dict[str, Any]:
    checks: List[Dict[str, Any]] = []

    v1_pairs = pd.read_csv(V1_UNLABELED_PATH)
    v1_prov = pd.read_csv(V1_PROVENANCE_PATH)
    cache_df = pd.read_csv(SCHEMES_CACHE_PATH)

    v2_unlabeled = pd.read_csv(V2_UNLABELED_PATH, dtype=str, keep_default_na=False)
    v2_prov = pd.read_csv(V2_PROVENANCE_PATH)
    sheet_a = pd.read_csv(V2_SHEET_A_PATH, dtype=str, keep_default_na=False)
    sheet_b = pd.read_csv(V2_SHEET_B_PATH, dtype=str, keep_default_na=False)
    pilot_a = pd.read_csv(V2_PILOT_A_PATH, dtype=str, keep_default_na=False)
    pilot_b = pd.read_csv(V2_PILOT_B_PATH, dtype=str, keep_default_na=False)

    # 1. Exactly 500 unique pairs matching V1
    v1_key_pairs = set(zip(v1_pairs["scenario_id"].astype(str), v1_pairs["scheme_id"].astype(int)))
    v2_key_pairs = set(zip(v2_unlabeled["scenario_id"].astype(str), v2_unlabeled["scheme_id"].astype(int)))
    c1_passed = (
        len(v2_unlabeled) == 500
        and v2_unlabeled["pair_id"].nunique() == 500
        and set(v2_unlabeled["pair_id"]) == set(v1_pairs["pair_id"].astype(str))
        and v1_key_pairs == v2_key_pairs
    )
    checks.append({
        "id": 1,
        "name": "exact_500_unique_v1_pairs",
        "passed": c1_passed,
        "details": {"row_count": len(v2_unlabeled), "unique_pair_ids": int(v2_unlabeled["pair_id"].nunique())},
    })

    # 2. All 409 schemes complete & verified against MySQL + cache
    unique_sids = sorted(v2_unlabeled["scheme_id"].astype(int).unique().tolist())
    cache_sub = cache_df[cache_df["scheme_id"].isin(unique_sids)]
    conn = mysql.connector.connect(**DB_CONFIG)
    try:
        cur = conn.cursor(dictionary=True)
        fmt = ",".join(["%s"] * len(unique_sids))
        cur.execute(f"SELECT id, scheme_name, state, level, beneficiary_type, description, benefits, eligibility, documents_required FROM government_schemes WHERE id IN ({fmt})", unique_sids)
        mysql_rows = {int(r["id"]): r for r in cur.fetchall()}
    finally:
        conn.close()

    cache_by_id = {int(r["scheme_id"]): r for _, r in cache_sub.iterrows()}
    missing_sources = [sid for sid in unique_sids if sid not in cache_by_id or sid not in mysql_rows]
    incomplete_core = []
    for sid in unique_sids:
        db_r = mysql_rows.get(sid, {})
        for f in ("scheme_name", "state", "description", "benefits", "eligibility"):
            val = db_r.get(f)
            if val is None or str(val).strip() == "":
                incomplete_core.append((sid, f))
    c2_passed = (len(unique_sids) == 409 and not missing_sources and not incomplete_core)
    checks.append({
        "id": 2,
        "name": "all_409_schemes_complete_and_verified",
        "passed": c2_passed,
        "details": {"unique_schemes": len(unique_sids), "missing_sources": len(missing_sources), "incomplete_core_fields": len(incomplete_core)},
    })

    # 3. Identical benchmark coverage & schema between Annotator A and Annotator B
    a_sorted = sheet_a.sort_values("pair_id").reset_index(drop=True)
    b_sorted = sheet_b.sort_values("pair_id").reset_index(drop=True)
    u_sorted = v2_unlabeled.sort_values("pair_id").reset_index(drop=True)
    leaked_cols = (set(sheet_a.columns) | set(sheet_b.columns)).intersection(PROHIBITED_SHEET_COLUMNS)
    c3_passed = (
        list(sheet_a.columns) == EXPECTED_FULL_COLUMNS
        and list(sheet_b.columns) == EXPECTED_FULL_COLUMNS
        and a_sorted.equals(b_sorted)
        and a_sorted[CONTEXT_COLUMNS].equals(u_sorted[CONTEXT_COLUMNS])
        and len(leaked_cols) == 0
    )
    checks.append({
        "id": 3,
        "name": "identical_coverage_and_schema_v2",
        "passed": c3_passed,
        "details": {"columns": len(EXPECTED_FULL_COLUMNS), "leaked_columns": sorted(leaked_cols)},
    })

    # 4. Independent ordering and contiguous scenario grouping
    blocks_a = _scenario_blocks(sheet_a)
    blocks_b = _scenario_blocks(sheet_b)
    within_diff_count = 0
    for sid in blocks_a:
        seq_a = sheet_a[sheet_a["scenario_id"] == sid]["pair_id"].tolist()
        seq_b = sheet_b[sheet_b["scenario_id"] == sid]["pair_id"].tolist()
        if seq_a != seq_b:
            within_diff_count += 1
    c4_passed = (
        len(blocks_a) == 25
        and len(blocks_b) == 25
        and blocks_a != blocks_b
        and not sheet_a["pair_id"].equals(sheet_b["pair_id"])
        and within_diff_count == 25
    )
    checks.append({
        "id": 4,
        "name": "independent_ordering_and_scenario_grouping",
        "passed": c4_passed,
        "details": {"blocks_a": len(blocks_a), "blocks_b": len(blocks_b), "scenarios_with_distinct_candidate_order": within_diff_count},
    })

    # 5. No prefilled human labels
    prefill_errors = []
    for name, df in [("annotator_A", sheet_a), ("annotator_B", sheet_b), ("pilot_A", pilot_a), ("pilot_B", pilot_b)]:
        try:
            _assert_all_entry_columns_blank(df, name)
        except AssertionError as exc:
            prefill_errors.append(str(exc))
    checks.append({
        "id": 5,
        "name": "no_prefilled_human_labels",
        "passed": len(prefill_errors) == 0,
        "details": {"errors": prefill_errors},
    })

    # 6. No missing required context fields
    missing_context = {}
    for col in CONTEXT_COLUMNS:
        empties = int((v2_unlabeled[col].astype(str).str.strip() == "").sum())
        if empties > 0:
            missing_context[col] = empties
    checks.append({
        "id": 6,
        "name": "no_missing_required_fields",
        "passed": len(missing_context) == 0,
        "details": {"missing_context_counts": missing_context},
    })

    # 7. No silent text truncation (exact match to cleaned complete cache records)
    truncation_mismatches = 0
    for _, row in v2_unlabeled.iterrows():
        sid = int(row["scheme_id"])
        c_row = cache_by_id[sid]
        if row["scheme_description"] != clean_html_preserving_content(c_row["description"]):
            truncation_mismatches += 1
        elif row["scheme_benefits"] != clean_html_preserving_content(c_row["benefits"]):
            truncation_mismatches += 1
        elif row["scheme_eligibility"] != clean_html_preserving_content(c_row["eligibility"]):
            truncation_mismatches += 1
    checks.append({
        "id": 7,
        "name": "zero_silent_text_truncation",
        "passed": truncation_mismatches == 0,
        "details": {"text_parity_mismatches": truncation_mismatches},
    })

    # 8. HTML normalization (no residual HTML tags or named HTML entities)
    html_tag_hits = 0
    html_entity_hits = 0
    for col in ("scheme_description", "scheme_benefits", "scheme_eligibility", "documents_required"):
        vals = v2_unlabeled[col].astype(str)
        html_tag_hits += int(vals.str.contains(RESIDUAL_HTML_TAG_RE, regex=True).sum())
        html_entity_hits += int(vals.str.contains(RESIDUAL_HTML_ENTITY_RE, regex=True).sum())
    checks.append({
        "id": 8,
        "name": "html_normalization_clean",
        "passed": html_tag_hits == 0 and html_entity_hits == 0,
        "details": {"residual_html_tag_cells": html_tag_hits, "residual_html_entity_cells": html_entity_hits},
    })

    # 9. Correct provenance quotas (global 500 + pilot 50) & UNKNOWN jurisdiction rule
    global_counts = v2_prov["candidate_source"].value_counts().to_dict()
    pilot_prov = v2_prov[v2_prov["in_pilot_50"] == True]  # noqa: E712
    pilot_counts = pilot_prov["candidate_source"].value_counts().to_dict()
    unknown_misclassified = int(
        ((v2_prov["scheme_state"].isna() | v2_prov["scheme_state"].astype(str).str.strip().str.lower().isin(["", "unknown", "none"]))
         & (v2_prov["expected_jurisdiction_status"] == "OUT_OF_STATE")).sum()
    )
    c9_passed = (
        global_counts == EXPECTED_GLOBAL_QUOTAS
        and pilot_counts == PILOT_PROVENANCE_QUOTAS
        and unknown_misclassified == 0
    )
    checks.append({
        "id": 9,
        "name": "correct_provenance_quotas",
        "passed": c9_passed,
        "details": {"global_quotas": global_counts, "pilot_quotas": pilot_counts, "unknown_misclassified": unknown_misclassified},
    })

    # 10. Correct pilot coverage (50 pairs, 2 per scenario, grouped, independent ordering)
    p_a_sorted = pilot_a.sort_values("pair_id").reset_index(drop=True)
    p_b_sorted = pilot_b.sort_values("pair_id").reset_index(drop=True)
    p_blocks_a = _scenario_blocks(pilot_a)
    p_blocks_b = _scenario_blocks(pilot_b)
    per_scenario_a = pilot_a.groupby("scenario_id").size().to_dict()
    c10_passed = (
        len(pilot_a) == 50
        and len(pilot_b) == 50
        and p_a_sorted.equals(p_b_sorted)
        and len(p_blocks_a) == 25
        and len(p_blocks_b) == 25
        and p_blocks_a != p_blocks_b
        and all(cnt == 2 for cnt in per_scenario_a.values())
        and len(per_scenario_a) == 25
        and set(pilot_a["pair_id"]).issubset(set(sheet_a["pair_id"]))
    )
    checks.append({
        "id": 10,
        "name": "correct_pilot_50_coverage",
        "passed": c10_passed,
        "details": {"pilot_rows_a": len(pilot_a), "pilot_rows_b": len(pilot_b), "scenarios_covered": len(per_scenario_a)},
    })

    if check_manifest:
        with open(V2_MANIFEST_PATH, "r", encoding="utf-8") as f:
            manifest = json.load(f)
        checksum_mismatches = []
        for group_key in ("source_file_checksums_sha256", "v1_baseline_checksums_sha256", "generated_artifact_checksums_sha256"):
            for rel_path, expected_hash in manifest.get(group_key, {}).items():
                actual_hash = sha256_file(REPO_ROOT / rel_path)
                if actual_hash != expected_hash:
                    checksum_mismatches.append(rel_path)
        c11_passed = (
            manifest.get("benchmark_version") == BENCHMARK_VERSION
            and manifest.get("schema_version") == SCHEMA_VERSION
            and len(checksum_mismatches) == 0
        )
        checks.append({
            "id": 11,
            "name": "manifest_integrity_and_checksums",
            "passed": c11_passed,
            "details": {"checksum_mismatches": checksum_mismatches},
        })

    overall = all(c["passed"] for c in checks)
    return {
        "overall_status": "PASS" if overall else "FAIL",
        "total_checks": len(checks),
        "passed_checks": sum(1 for c in checks if c["passed"]),
        "checks": checks,
    }


if __name__ == "__main__":
    summary = run_all_validations(check_manifest=True)
    print(f"Benchmark V2 Validation: {summary['overall_status']} ({summary['passed_checks']}/{summary['total_checks']} passed)")
    for chk in summary["checks"]:
        mark = "PASS" if chk["passed"] else "FAIL"
        print(f"  [{mark}] #{chk['id']:02d} {chk['name']} -> {chk['details']}")
    if summary["overall_status"] != "PASS":
        sys.exit(1)
