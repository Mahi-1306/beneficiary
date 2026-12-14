"""
Build Smart Benefit AI Benchmark V2 (Non-Destructive, Reproducible Pipeline).
Version: benchmark_v2.0.0 | Schema: 2.0.0

Reads V1 pair definitions (500 pairs across 25 scenarios), retrieves complete untruncated
scheme records from ml-engine/data/schemes_cache.csv, cross-checks all 409 unique schemes
against MySQL beneficiary_system_v2.government_schemes (read-only), removes HTML formatting
safely without losing thresholds/exclusions/monetary values, and exports:
  - remediation/v2/benchmark_v2_pairs_unlabeled.csv
  - remediation/v2/benchmark_v2_provenance.csv
  - remediation/v2/annotator_A_sheet.csv
  - remediation/v2/annotator_B_sheet.csv
  - remediation/v2/pilot_50_A_sheet.csv
  - remediation/v2/pilot_50_B_sheet.csv
  - remediation/v2/benchmark_v2_manifest.json
"""

from __future__ import annotations

import hashlib
import html
import json
import os
import random
import re
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Tuple

import mysql.connector
import pandas as pd

REPO_ROOT = Path(__file__).resolve().parents[2]
V1_SCENARIOS_PATH = REPO_ROOT / "remediation" / "data" / "benchmark_scenarios.csv"
V1_UNLABELED_PATH = REPO_ROOT / "remediation" / "data" / "benchmark_candidate_pairs_unlabeled.csv"
V1_PROVENANCE_PATH = REPO_ROOT / "remediation" / "data" / "benchmark_candidate_pairs_provenance.csv"
V1_SHEET_A_PATH = REPO_ROOT / "remediation" / "annotation" / "annotator_A_sheet.csv"
V1_SHEET_B_PATH = REPO_ROOT / "remediation" / "annotation" / "annotator_B_sheet.csv"
SCHEMES_CACHE_PATH = REPO_ROOT / "ml-engine" / "data" / "schemes_cache.csv"
SCHEME_EMBEDDINGS_PATH = REPO_ROOT / "ml-engine" / "data" / "scheme_embeddings.npy"
ROOT_SCHEMES_CSV_PATH = REPO_ROOT / "Schemes.csv"

V2_DIR = REPO_ROOT / "remediation" / "v2"
V2_UNLABELED_PATH = V2_DIR / "benchmark_v2_pairs_unlabeled.csv"
V2_PROVENANCE_PATH = V2_DIR / "benchmark_v2_provenance.csv"
V2_SHEET_A_PATH = V2_DIR / "annotator_A_sheet.csv"
V2_SHEET_B_PATH = V2_DIR / "annotator_B_sheet.csv"
V2_PILOT_A_PATH = V2_DIR / "pilot_50_A_sheet.csv"
V2_PILOT_B_PATH = V2_DIR / "pilot_50_B_sheet.csv"
V2_MANIFEST_PATH = V2_DIR / "benchmark_v2_manifest.json"

BENCHMARK_VERSION = "benchmark_v2.0.0"
SCHEMA_VERSION = "2.0.0"
PILOT_SEED = 303
SHUFFLE_SEED_A = 1101
SHUFFLE_SEED_B = 2202

PILOT_PROVENANCE_QUOTAS = {
    "IN_STATE_OR_CENTRAL_SEMANTIC": 15,
    "SAME_STATE_CATEGORY_CORE": 10,
    "ADJACENT_DOMAIN": 10,
    "HARD_DISJOINT_NEGATIVE": 8,
    "CONTROLLED_OUT_OF_STATE": 7,
}

DB_CONFIG = {
    "host": "localhost",
    "user": "root",
    "password": "root",
    "database": "beneficiary_system_v2",
    "port": 3306,
}

CONTEXT_COLUMNS = [
    "pair_id",
    "scenario_id",
    "query_text",
    "citizen_state",
    "citizen_age",
    "citizen_income",
    "citizen_persona",
    "citizen_held_docs",
    "scheme_id",
    "scheme_name",
    "scheme_category",
    "scheme_state",
    "scheme_level",
    "scheme_beneficiary_role",
    "scheme_description",
    "scheme_benefits",
    "scheme_eligibility",
    "documents_required",
]

ANNOTATION_ENTRY_COLUMNS = [
    "relevance_grade",
    "jurisdiction_status",
    "insufficient_information_flag",
    "reasoning_note",
    "uncertainty_note",
]

# Match only explicit named HTML tags so numeric inequalities like "<18" or ">50000" are never altered.
_BLOCK_BREAK_TAG_RE = re.compile(r"</?(?:br|p|div|tr|h[1-6])\b[^>]*>", re.IGNORECASE)
_LIST_ITEM_OPEN_RE = re.compile(r"<li\b[^>]*>", re.IGNORECASE)
_LIST_ITEM_CLOSE_RE = re.compile(r"</(?:li|ul|ol|table|tbody|thead|td|th)\b[^>]*>", re.IGNORECASE)
_INLINE_HTML_TAG_RE = re.compile(
    r"</?(?:span|strong|b|em|i|u|a|small|sup|sub|font|label|td|th|ul|ol)\b[^>]*>",
    re.IGNORECASE,
)


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def clean_html_preserving_content(raw_text: Any) -> str:
    """
    Remove HTML markup and decode HTML entities cleanly while preserving every
    numeric comparison, threshold, exclusion clause, rupee value, and condition.
    """
    if raw_text is None or (isinstance(raw_text, float) and pd.isna(raw_text)):
        return ""
    text = str(raw_text)
    if not text.strip():
        return ""

    for _ in range(5):
        unescaped = html.unescape(text)
        if unescaped == text:
            break
        text = unescaped

    text = _BLOCK_BREAK_TAG_RE.sub("\n", text)
    text = _LIST_ITEM_OPEN_RE.sub("\n- ", text)
    text = _LIST_ITEM_CLOSE_RE.sub("\n", text)
    text = _INLINE_HTML_TAG_RE.sub("", text)

    # Normalize horizontal whitespace per line while retaining clean paragraph/list newlines
    text = text.replace("\r\n", "\n").replace("\r", "\n")
    cleaned_lines = [re.sub(r"[ \t]+", " ", line).strip() for line in text.split("\n")]
    joined = "\n".join(line for line in cleaned_lines if line != "" or False)
    joined = re.sub(r"\n{3,}", "\n\n", joined)
    return joined.strip()


def expected_jurisdiction(citizen_state: Any, scheme_state: Any, scheme_level: Any) -> str:
    """
    Compute reference jurisdiction applicability without ever treating UNKNOWN as OUT_OF_STATE.
    """
    s_state = "" if pd.isna(scheme_state) else str(scheme_state).strip()
    c_state = "" if pd.isna(citizen_state) else str(citizen_state).strip()
    s_level = "" if pd.isna(scheme_level) else str(scheme_level).strip()

    s_lower = s_state.lower()
    if s_lower in ("", "unknown", "none", "null", "na", "n/a"):
        return "UNKNOWN"
    if s_lower in ("all india", "all-india", "central") or s_level.lower() == "central":
        return "CENTRAL_ALL_INDIA"
    if not c_state:
        return "UNKNOWN"
    if s_lower == c_state.lower():
        return "IN_STATE_MATCH"
    return "OUT_OF_STATE"


def _norm_compare(val: Any) -> str:
    if val is None or (isinstance(val, float) and pd.isna(val)):
        return ""
    return str(val).strip()


def fetch_mysql_schemes(scheme_ids: List[int]) -> Dict[int, Dict[str, Any]]:
    """Read-only verification query against MySQL beneficiary_system_v2.government_schemes."""
    conn = mysql.connector.connect(**DB_CONFIG)
    try:
        cursor = conn.cursor(dictionary=True)
        placeholders = ",".join(["%s"] * len(scheme_ids))
        query = f"""
            SELECT id, scheme_name, category, state, level, beneficiary_type,
                   description, benefits, eligibility, documents_required,
                   source, verified, active
            FROM government_schemes
            WHERE id IN ({placeholders})
        """
        cursor.execute(query, scheme_ids)
        rows = cursor.fetchall()
        return {int(row["id"]): row for row in rows}
    finally:
        conn.close()


def validate_source_parity(cache_sub: pd.DataFrame, mysql_map: Dict[int, Dict[str, Any]], required_ids: List[int]) -> List[str]:
    """Fail loudly if any of the 409 unique schemes is missing or mismatched between cache and MySQL."""
    warnings: List[str] = []
    cache_ids = set(cache_sub["scheme_id"].astype(int).tolist())
    missing_in_cache = sorted(set(required_ids) - cache_ids)
    if missing_in_cache:
        raise ValueError(f"Missing scheme_ids in schemes_cache.csv: {missing_in_cache}")

    missing_in_mysql = sorted(set(required_ids) - set(mysql_map.keys()))
    if missing_in_mysql:
        raise ValueError(f"Missing scheme_ids in MySQL government_schemes: {missing_in_mysql}")

    required_strict = [
        ("scheme_name", "scheme_name"),
        ("scheme_category", "category"),
        ("scheme_state", "state"),
        ("description", "description"),
        ("benefits", "benefits"),
        ("eligibility", "eligibility"),
    ]
    # Note: ml-engine/src/db.py filled NULL MySQL `level` with "State" and NULL `beneficiary_type` with "Individual"
    optional_with_db_py_defaults = [
        ("scheme_level", "level", "State"),
        ("scheme_beneficiary_role", "beneficiary_type", "Individual"),
    ]

    for _, row in cache_sub.iterrows():
        sid = int(row["scheme_id"])
        db_row = mysql_map[sid]
        for cache_col, db_col in required_strict:
            c_val = _norm_compare(row[cache_col])
            d_val = _norm_compare(db_row[db_col])
            if not c_val or not d_val:
                raise ValueError(
                    f"Incomplete required field '{cache_col}'/'{db_col}' for scheme_id={sid}: "
                    f"cache_len={len(c_val)}, db_len={len(d_val)}"
                )
            if c_val != d_val:
                raise ValueError(
                    f"Cache vs MySQL mismatch for scheme_id={sid} field '{cache_col}'/'{db_col}': "
                    f"cache_len={len(c_val)} vs db_len={len(d_val)}"
                )

        for cache_col, db_col, db_py_default in optional_with_db_py_defaults:
            c_val = _norm_compare(row[cache_col])
            d_val = _norm_compare(db_row[db_col])
            if not d_val and c_val == db_py_default:
                warnings.append(
                    f"scheme_id={sid} ({_norm_compare(row['scheme_name'])}) has NULL/empty MySQL '{db_col}'; "
                    f"schemes_cache.csv applied db.py default '{db_py_default}' -> V2 records 'Not specified in source record'."
                )
            elif c_val != d_val:
                raise ValueError(
                    f"Cache vs MySQL mismatch for scheme_id={sid} field '{cache_col}'/'{db_col}': "
                    f"cache='{c_val}' vs db='{d_val}'"
                )

        c_docs = _norm_compare(row["documents_required"])
        d_docs = _norm_compare(db_row["documents_required"])
        if c_docs != d_docs:
            raise ValueError(f"Cache vs MySQL mismatch for scheme_id={sid} field 'documents_required'")
        if not c_docs:
            warnings.append(
                f"scheme_id={sid} ({_norm_compare(row['scheme_name'])}) has NULL/empty documents_required in source database."
            )

    return warnings


def select_pilot_50_pair_ids(prov_df: pd.DataFrame) -> set[str]:
    """
    Deterministically select exactly 2 pairs from each of the 25 scenarios (50 total)
    while matching the exact provenance quotas: 15, 10, 10, 8, 7.
    """
    rng = random.Random(PILOT_SEED)
    scenarios = sorted(prov_df["scenario_id"].unique().tolist())
    assert len(scenarios) == 25, f"Expected 25 scenarios, found {len(scenarios)}"

    # Build 50 slots partitioned into 25 pairs of 2 distinct strata per scenario
    slots: List[str] = []
    for stratum, count in PILOT_PROVENANCE_QUOTAS.items():
        slots.extend([stratum] * count)
    assert len(slots) == 50

    # Because max single stratum count is 15 (<= 25), splitting into halves & rotating guarantees distinct pairs
    half = 25
    # Deterministic ordered pool ordered by frequency descending ensures zero collisions across pairs
    ordered_slots: List[str] = []
    for stratum, _ in sorted(PILOT_PROVENANCE_QUOTAS.items(), key=lambda x: -x[1]):
        ordered_slots.extend([stratum] * PILOT_PROVENANCE_QUOTAS[stratum])

    stratum_pairs = [(ordered_slots[i], ordered_slots[i + half]) for i in range(half)]
    for a, b in stratum_pairs:
        assert a != b, f"Collision in pilot stratum pair assignment: {(a, b)}"

    shuffled_scenarios = list(scenarios)
    rng.shuffle(shuffled_scenarios)
    rng.shuffle(stratum_pairs)

    selected_pair_ids: set[str] = set()
    for scenario_id, (s1, s2) in zip(shuffled_scenarios, stratum_pairs):
        sub = prov_df[prov_df["scenario_id"] == scenario_id]
        pool1 = sorted(sub[sub["candidate_source"] == s1]["pair_id"].tolist())
        pool2 = sorted(sub[sub["candidate_source"] == s2]["pair_id"].tolist())
        if not pool1 or not pool2:
            raise ValueError(f"Scenario {scenario_id} missing stratum {s1} or {s2}")
        selected_pair_ids.add(rng.choice(pool1))
        selected_pair_ids.add(rng.choice(pool2))

    assert len(selected_pair_ids) == 50
    return selected_pair_ids


def grouped_blind_shuffle(df: pd.DataFrame, seed: int) -> pd.DataFrame:
    """
    Group rows into contiguous scenario_id blocks and independently shuffle:
      1) the order of scenario blocks, and
      2) the candidate order inside each scenario block.
    """
    rng = random.Random(seed)
    scenarios = sorted(df["scenario_id"].unique().tolist())
    rng.shuffle(scenarios)

    ordered_chunks: List[pd.DataFrame] = []
    for idx, scenario_id in enumerate(scenarios):
        block = df[df["scenario_id"] == scenario_id].sort_values("pair_id").copy()
        block_indices = list(block.index)
        block_rng = random.Random(seed + idx + 1)
        block_rng.shuffle(block_indices)
        ordered_chunks.append(block.loc[block_indices])

    return pd.concat(ordered_chunks, ignore_index=True)


def build_benchmark_v2() -> Dict[str, Any]:
    for required_input in (
        V1_SCENARIOS_PATH,
        V1_UNLABELED_PATH,
        V1_PROVENANCE_PATH,
        V1_SHEET_A_PATH,
        V1_SHEET_B_PATH,
        SCHEMES_CACHE_PATH,
    ):
        if not required_input.exists():
            raise FileNotFoundError(f"Required input file missing: {required_input}")

    v1_pairs = pd.read_csv(V1_UNLABELED_PATH)
    v1_prov = pd.read_csv(V1_PROVENANCE_PATH)
    cache_df = pd.read_csv(SCHEMES_CACHE_PATH)

    if len(v1_pairs) != 500 or len(v1_prov) != 500:
        raise ValueError(f"Expected 500 V1 pairs/provenance rows, got {len(v1_pairs)} / {len(v1_prov)}")
    if set(v1_pairs["pair_id"]) != set(v1_prov["pair_id"]):
        raise ValueError("V1 unlabeled pairs and provenance pair_id sets do not match.")

    unique_sids = sorted(v1_pairs["scheme_id"].astype(int).unique().tolist())
    if len(unique_sids) != 409:
        raise ValueError(f"Expected 409 unique scheme_ids in V1 pairs, got {len(unique_sids)}")

    cache_sub = cache_df[cache_df["scheme_id"].isin(unique_sids)].copy()
    mysql_map = fetch_mysql_schemes(unique_sids)
    source_warnings = validate_source_parity(cache_sub, mysql_map, unique_sids)

    cache_by_id = {int(row["scheme_id"]): row for _, row in cache_sub.iterrows()}
    prov_by_pair = {str(row["pair_id"]): row for _, row in v1_prov.iterrows()}

    pilot_pair_ids = select_pilot_50_pair_ids(v1_prov)

    v2_rows: List[Dict[str, Any]] = []
    v2_prov_rows: List[Dict[str, Any]] = []

    for _, pair in v1_pairs.iterrows():
        pair_id = str(pair["pair_id"])
        scenario_id = str(pair["scenario_id"])
        scheme_id = int(pair["scheme_id"])
        c_row = cache_by_id[scheme_id]
        db_row = mysql_map[scheme_id]
        p_row = prov_by_pair[pair_id]

        if str(p_row["scenario_id"]) != scenario_id or int(p_row["scheme_id"]) != scheme_id:
            raise ValueError(f"Inconsistent IDs across V1 pairs and provenance for {pair_id}")

        desc_clean = clean_html_preserving_content(c_row["description"])
        ben_clean = clean_html_preserving_content(c_row["benefits"])
        elig_clean = clean_html_preserving_content(c_row["eligibility"])
        docs_raw = _norm_compare(c_row["documents_required"])
        docs_clean = clean_html_preserving_content(docs_raw) if docs_raw else "Not specified in source record"

        if not desc_clean or not ben_clean or not elig_clean:
            raise ValueError(f"Cleaned core text unexpectedly empty for scheme_id={scheme_id}")

        level_raw = _norm_compare(db_row["level"])
        role_raw = _norm_compare(db_row["beneficiary_type"])
        level_display = level_raw if level_raw else "Not specified in source record"
        role_display = role_raw if role_raw else "Not specified in source record"

        v2_rows.append(
            {
                "pair_id": pair_id,
                "scenario_id": scenario_id,
                "query_text": str(pair["query_text"]),
                "citizen_state": str(pair["citizen_state"]),
                "citizen_age": int(pair["citizen_age"]),
                "citizen_income": str(pair["citizen_income"]),
                "citizen_persona": str(pair["citizen_persona"]),
                "citizen_held_docs": str(pair["citizen_held_docs"]),
                "scheme_id": scheme_id,
                "scheme_name": _norm_compare(c_row["scheme_name"]),
                "scheme_category": _norm_compare(c_row["scheme_category"]),
                "scheme_state": _norm_compare(c_row["scheme_state"]),
                "scheme_level": level_display,
                "scheme_beneficiary_role": role_display,
                "scheme_description": desc_clean,
                "scheme_benefits": ben_clean,
                "scheme_eligibility": elig_clean,
                "documents_required": docs_clean,
            }
        )

        v1_ben = "" if pd.isna(pair["scheme_benefits"]) else str(pair["scheme_benefits"])
        v1_elig = "" if pd.isna(pair["scheme_eligibility"]) else str(pair["scheme_eligibility"])
        exp_jur = expected_jurisdiction(pair["citizen_state"], c_row["scheme_state"], level_raw)
        src_prov = (
            f"schemes_cache.csv + mysql:beneficiary_system_v2.government_schemes"
            f" (source={db_row['source']}, verified={bool(db_row['verified'])}, active={bool(db_row['active'])})"
        )

        v2_prov_rows.append(
            {
                "pair_id": pair_id,
                "scenario_id": scenario_id,
                "scheme_id": scheme_id,
                "candidate_source": str(p_row["candidate_source"]),
                "retrieval_rank_in_pool": int(p_row["retrieval_rank_in_pool"]),
                "semantic_similarity": float(p_row["semantic_similarity"]),
                "scheme_name": _norm_compare(c_row["scheme_name"]),
                "scheme_category": _norm_compare(c_row["scheme_category"]),
                "scheme_state": _norm_compare(c_row["scheme_state"]),
                "scheme_level": level_display,
                "expected_jurisdiction_status": exp_jur,
                "is_central_scheme": int(p_row["is_central_scheme"]),
                "is_exact_category_match": int(p_row["is_exact_category_match"]),
                "scheme_source_provenance": src_prov,
                "mysql_source": str(db_row["source"]),
                "mysql_verified": bool(db_row["verified"]),
                "mysql_active": bool(db_row["active"]),
                "documents_required_present": bool(docs_raw),
                "in_pilot_50": pair_id in pilot_pair_ids,
                "v1_benefits_was_truncated": v1_ben.endswith("..."),
                "v1_eligibility_was_truncated": v1_elig.endswith("..."),
                "v2_description_len": len(desc_clean),
                "v2_benefits_len": len(ben_clean),
                "v2_eligibility_len": len(elig_clean),
            }
        )

    V2_DIR.mkdir(parents=True, exist_ok=True)

    v2_unlabeled_df = pd.DataFrame(v2_rows, columns=CONTEXT_COLUMNS)
    v2_prov_df = pd.DataFrame(v2_prov_rows)

    v2_unlabeled_df.to_csv(V2_UNLABELED_PATH, index=False, encoding="utf-8")
    v2_prov_df.to_csv(V2_PROVENANCE_PATH, index=False, encoding="utf-8")

    # Add blank schema v2.0.0 annotator target columns
    annotator_base_df = v2_unlabeled_df.copy()
    for col in ANNOTATION_ENTRY_COLUMNS:
        annotator_base_df[col] = ""

    sheet_a = grouped_blind_shuffle(annotator_base_df, SHUFFLE_SEED_A)
    sheet_b = grouped_blind_shuffle(annotator_base_df, SHUFFLE_SEED_B)
    sheet_a.to_csv(V2_SHEET_A_PATH, index=False, encoding="utf-8")
    sheet_b.to_csv(V2_SHEET_B_PATH, index=False, encoding="utf-8")

    # Pilot 50 sheets (grouped by scenario: 2 rows per scenario block, independently ordered)
    pilot_base_df = annotator_base_df[annotator_base_df["pair_id"].isin(pilot_pair_ids)].copy()
    pilot_a = grouped_blind_shuffle(pilot_base_df, SHUFFLE_SEED_A)
    pilot_b = grouped_blind_shuffle(pilot_base_df, SHUFFLE_SEED_B)
    pilot_a.to_csv(V2_PILOT_A_PATH, index=False, encoding="utf-8")
    pilot_b.to_csv(V2_PILOT_B_PATH, index=False, encoding="utf-8")

    # Run automated validation suite and embed validation results into manifest
    sys.path.insert(0, str(V2_DIR))
    from validate_benchmark_v2 import run_all_validations  # noqa: E402

    validation_results = run_all_validations(check_manifest=False)

    manifest = {
        "benchmark_version": BENCHMARK_VERSION,
        "schema_version": SCHEMA_VERSION,
        "generated_at_utc": datetime.now(timezone.utc).isoformat(),
        "seeds": {
            "candidate_pool_seed": 42,
            "pilot_sampling_seed": PILOT_SEED,
            "annotator_a_shuffle_seed": SHUFFLE_SEED_A,
            "annotator_b_shuffle_seed": SHUFFLE_SEED_B,
        },
        "counts": {
            "total_pairs": int(len(v2_unlabeled_df)),
            "total_scenarios": int(v2_unlabeled_df["scenario_id"].nunique()),
            "candidates_per_scenario": 20,
            "unique_schemes": int(v2_unlabeled_df["scheme_id"].nunique()),
            "pilot_pairs": int(len(pilot_base_df)),
            "pilot_scenarios": int(pilot_base_df["scenario_id"].nunique()),
        },
        "source_file_checksums_sha256": {
            "ml-engine/data/schemes_cache.csv": sha256_file(SCHEMES_CACHE_PATH),
            "ml-engine/data/scheme_embeddings.npy": sha256_file(SCHEME_EMBEDDINGS_PATH),
            "Schemes.csv": sha256_file(ROOT_SCHEMES_CSV_PATH),
        },
        "v1_baseline_checksums_sha256": {
            "remediation/data/benchmark_scenarios.csv": sha256_file(V1_SCENARIOS_PATH),
            "remediation/data/benchmark_candidate_pairs_unlabeled.csv": sha256_file(V1_UNLABELED_PATH),
            "remediation/data/benchmark_candidate_pairs_provenance.csv": sha256_file(V1_PROVENANCE_PATH),
            "remediation/annotation/annotator_A_sheet.csv": sha256_file(V1_SHEET_A_PATH),
            "remediation/annotation/annotator_B_sheet.csv": sha256_file(V1_SHEET_B_PATH),
        },
        "generated_artifact_checksums_sha256": {
            "remediation/v2/benchmark_v2_pairs_unlabeled.csv": sha256_file(V2_UNLABELED_PATH),
            "remediation/v2/benchmark_v2_provenance.csv": sha256_file(V2_PROVENANCE_PATH),
            "remediation/v2/annotator_A_sheet.csv": sha256_file(V2_SHEET_A_PATH),
            "remediation/v2/annotator_B_sheet.csv": sha256_file(V2_SHEET_B_PATH),
            "remediation/v2/pilot_50_A_sheet.csv": sha256_file(V2_PILOT_A_PATH),
            "remediation/v2/pilot_50_B_sheet.csv": sha256_file(V2_PILOT_B_PATH),
        },
        "warnings": source_warnings,
        "validation_results": validation_results,
    }

    with open(V2_MANIFEST_PATH, "w", encoding="utf-8") as f:
        json.dump(manifest, f, indent=2)

    if validation_results["overall_status"] != "PASS":
        raise RuntimeError(f"Benchmark V2 validation failed: {validation_results}")

    return manifest


if __name__ == "__main__":
    result = build_benchmark_v2()
    print(f"Benchmark V2 build complete: {result['benchmark_version']} (schema {result['schema_version']})")
    print(f"Validation status: {result['validation_results']['overall_status']}")
    if result["warnings"]:
        print(f"Warnings ({len(result['warnings'])}):")
        for w in result["warnings"]:
            print(f"  - {w}")
