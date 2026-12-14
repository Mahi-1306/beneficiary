"""
Phase 1-4 Evaluation Pipeline for Pilot_AI_Annotated.xlsx (Benchmark V2 Pilot).

Safeguards:
  - Strictly marks annotation provenance as AI_GENERATED (never human gold truth).
  - Never computes inter-human annotator agreement metrics.
  - Never calculates NDCG@5 or NDCG@10 (pilot has 2 candidates per scenario; uses NDCG@1, NDCG@2, P@1, MRR).
  - Never retrains models or fabricates missing features/scores.
  - Never modifies V1/V2 original CSVs, MySQL records, or Spring Boot/React code.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Tuple

# Enforce offline SentenceTransformer mode and disable unused TF/Keras import prior to imports
os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
os.environ["USE_TF"] = "0"
os.environ["TRANSFORMERS_NO_TF"] = "1"

import joblib
import numpy as np
import pandas as pd
from sentence_transformers import SentenceTransformer
from sklearn.metrics import confusion_matrix, f1_score

V2_DIR = Path(__file__).resolve().parent
REPO_ROOT = V2_DIR.parents[1]
ML_ENGINE_DIR = REPO_ROOT / "ml-engine"
ML_SRC_DIR = ML_ENGINE_DIR / "src"

for p in (str(V2_DIR), str(ML_ENGINE_DIR), str(ML_SRC_DIR)):
    if p not in sys.path:
        sys.path.insert(0, p)

from validate_pilot_submissions import (  # noqa: E402
    CONTEXT_COLUMNS,
    FULL_SCHEMA_COLUMNS,
    validate_single_submission,
)
from waterfall_labeler import evaluate_category_overlap, evaluate_persona_alignment  # noqa: E402
from feature_builder import build_pair_record  # noqa: E402
from model2_data_prep import MODEL2_FEATURE_NAMES, extract_model2_features  # noqa: E402
from metrics import dcg_at_k  # noqa: E402

AI_XLSX_PATH = V2_DIR / "human_annotation" / "coordinator" / "Pilot_AI_Annotated.xlsx"
COORDINATOR_DIR = V2_DIR / "human_annotation" / "coordinator"
EXPORTED_CSV_PATH = COORDINATOR_DIR / "pilot_ai_annotations.csv"
PROVENANCE_META_PATH = COORDINATOR_DIR / "pilot_ai_annotations_metadata.json"

PILOT_A_SOURCE_CSV = V2_DIR / "pilot_50_A_sheet.csv"
BENCHMARK_SCENARIOS_CSV = REPO_ROOT / "remediation" / "data" / "benchmark_scenarios.csv"
V2_PROVENANCE_CSV = V2_DIR / "benchmark_v2_provenance.csv"
SCHEMES_CACHE_CSV = ML_ENGINE_DIR / "data" / "schemes_cache.csv"
SCHEME_EMBEDDINGS_NPY = ML_ENGINE_DIR / "data" / "scheme_embeddings.npy"
TRAIN_CSV = ML_ENGINE_DIR / "data" / "beneficiary_scheme_training_set.csv"

MODEL_DIR = ML_ENGINE_DIR / "models"
OUTPUT_COMPARISON_CSV = REPO_ROOT / "PILOT_MODEL_COMPARISON.csv"
OUTPUT_PER_SCENARIO_CSV = REPO_ROOT / "PILOT_PER_SCENARIO_RESULTS.csv"
AUDIT_SUMMARY_JSON = COORDINATOR_DIR / "pilot_ai_evaluation_summary.json"

# Mirror of Java SchemeRecommendationService / DeterministicIntentService constants
INDIAN_STATES = [
    "Andaman and Nicobar Islands", "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar",
    "Chandigarh", "Chhattisgarh", "Dadra & Nagar Haveli and Daman & Diu", "Delhi", "Goa",
    "Gujarat", "Haryana", "Himachal Pradesh", "Jammu and Kashmir", "Jharkhand", "Karnataka",
    "Kerala", "Ladakh", "Lakshadweep", "Madhya Pradesh", "Maharashtra", "Manipur",
    "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Puducherry", "Punjab", "Rajasthan",
    "Sikkim", "Tamil Nadu", "Telangana", "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal",
]
GENERIC_TERMS = {
    "support", "benefit", "scheme", "subsidy", "assistance", "aid", "government",
    "financial", "welfare", "service", "help", "program",
}
DOMAIN_TERMS = {
    "STUDENT": ["student", "education", "scholarship", "college", "school", "university"],
    "FARMER": ["farmer", "agriculture", "crop", "cultivation", "soil", "irrigation"],
    "SENIOR_CITIZEN": ["senior citizen", "elderly", "pension", "old age"],
    "WOMAN": ["women", "woman", "female", "widow", "girl child"],
    "GENERAL": [],
}
STOP_WORDS = {
    "for", "in", "the", "a", "an", "and", "or", "to", "of", "my", "i", "am", "looking",
    "need", "want", "help", "with", "please", "me", "is", "are", "by", "at", "on", "from",
}


def sha256_file(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def normalize_lex(value: Any) -> str:
    if value is None or (isinstance(value, float) and pd.isna(value)):
        return ""
    s = str(value).lower()
    for ch in ("&", "/", "-", ",", "_"):
        s = s.replace(ch, " ")
    return re.sub(r"\s+", " ", s).strip()


def java_derive_intent(need: str) -> Dict[str, Any]:
    """Exact Python mirror of Java DeterministicIntentService.deriveIntent(need)."""
    normalized = need.lower()
    keywords: List[str] = []

    def add_kw(*vals: str) -> None:
        for v in vals:
            if v not in keywords:
                keywords.append(v)

    category = "GENERAL"
    beneficiary_type = "GENERAL"
    benefit_type = "GENERAL_SUPPORT"

    if any(w in normalized for w in ("student", "education", "school", "college", "scholarship", "university", "ug", "freeship")):
        category = "Education"
        beneficiary_type = "STUDENT"
        add_kw("student", "education", "scholarship", "college", "higher education", "financial assistance")
    elif any(w in normalized for w in ("farmer", "farm", "crop", "agriculture", "cultivation")):
        category = "Agriculture"
        beneficiary_type = "FARMER"
        benefit_type = "SUBSIDY" if "insurance" in normalized else "GENERAL_SUPPORT"
        add_kw("farmer", "agriculture", "crop", "crop insurance")
    elif any(w in normalized for w in ("senior citizen", "elderly", "old age", "pension")):
        category = "Social Welfare"
        beneficiary_type = "SENIOR_CITIZEN"
        add_kw("senior citizen", "elderly", "pension")
    elif any(w in normalized for w in ("loan", "bank loan", "small business", "business", "entrepreneur")):
        category = "Business & Entrepreneurship"
        benefit_type = "FINANCIAL_ASSISTANCE"
        add_kw("loan", "bank loan", "business", "entrepreneurship")
    elif any(w in normalized for w in ("disability", "disabled", "differently abled")):
        category = "Social Welfare"
        add_kw("disability", "differently abled")
    elif any(w in normalized for w in ("employment", "job", "unemployed", "skill training")):
        category = "Skills & Employment"
        add_kw("employment", "job", "skills", "training")
    elif any(w in normalized for w in ("housing", "house", "home", "shelter")):
        category = "Housing & Shelter"
        add_kw("housing", "house", "shelter")
    elif any(w in normalized for w in ("women", "woman", "female", "widow")):
        category = "Women and Child"
        beneficiary_type = "WOMAN"
        add_kw("women", "woman", "female")
    elif any(w in normalized for w in ("health", "hospital", "medical", "treatment")):
        category = "Healthcare"
        add_kw("healthcare", "hospital", "health")
    elif any(w in normalized for w in ("gas", "lpg", "cylinder", "cooking")):
        category = "Social Welfare"
        add_kw("lpg", "gas", "household")

    if beneficiary_type == "GENERAL" and any(w in normalized for w in ("student", "school", "college", "ug", "freeship")):
        beneficiary_type = "STUDENT"
    if category == "GENERAL" and any(w in normalized for w in ("financial", "assistance", "fund", "money", "scholarship", "freeship")):
        benefit_type = "FINANCIAL_ASSISTANCE"

    cleaned_tokens = re.sub(r"[^a-z0-9\s]", " ", normalized).split()
    for tok in cleaned_tokens:
        if len(tok) >= 2 and tok not in STOP_WORDS and tok not in GENERIC_TERMS:
            add_kw(tok)

    return {
        "category": category,
        "beneficiaryType": beneficiary_type,
        "benefitType": benefit_type,
        "keywords": keywords,
    }


def java_lexical_score(scheme_row: pd.Series, intent: Dict[str, Any], raw_need: str, requested_state: str | None) -> int:
    """Exact Python mirror of Java SchemeRecommendationService.relevanceScore(...)."""
    s_state = normalize_lex(scheme_row["scheme_state"])
    if requested_state is not None:
        r_state = normalize_lex(requested_state)
        if not (s_state == r_state or s_state == "all india"):
            return 0

    detail_parts = [
        scheme_row.get("scheme_name"),
        scheme_row.get("scheme_category"),
        scheme_row.get("keywords"),
        scheme_row.get("scheme_beneficiary_role"),
        scheme_row.get("benefits"),
        scheme_row.get("description"),
        scheme_row.get("eligibility"),
    ]
    detail_text = " ".join(normalize_lex(p) for p in detail_parts if normalize_lex(p))

    def contains_any(txt: str, terms: List[str]) -> bool:
        return any(normalize_lex(t) in txt for t in terms if normalize_lex(t))

    def count_matches(txt: str, terms: List[str]) -> int:
        seen = []
        for t in terms:
            nt = normalize_lex(t)
            if nt and nt not in seen:
                seen.append(nt)
        return sum(1 for t in seen if t in txt)

    # hasIntentDomainMismatch
    b_type = intent["beneficiaryType"]
    if b_type == "STUDENT":
        stu = contains_any(detail_text, DOMAIN_TERMS["STUDENT"] + ["student", "scholarship", "education", "college", "school"])
        non_stu = contains_any(detail_text, DOMAIN_TERMS["FARMER"] + ["farmer", "agriculture", "crop"])
        if non_stu and not stu:
            return 0
    elif b_type == "FARMER":
        frm = contains_any(detail_text, DOMAIN_TERMS["FARMER"])
        non_frm = contains_any(detail_text, DOMAIN_TERMS["STUDENT"] + ["student", "scholarship", "education", "college"])
        if non_frm and not frm:
            return 0
    elif b_type == "SENIOR_CITIZEN":
        sen = contains_any(detail_text, DOMAIN_TERMS["SENIOR_CITIZEN"])
        other = contains_any(detail_text, DOMAIN_TERMS["STUDENT"] + DOMAIN_TERMS["FARMER"] + ["student", "scholarship", "agriculture", "crop"])
        if other and not sen:
            return 0

    category = normalize_lex(scheme_row["scheme_category"])
    intent_cat = normalize_lex(intent["category"])
    scheme_name = normalize_lex(scheme_row["scheme_name"])
    scheme_kw = normalize_lex(scheme_row.get("keywords"))
    meaningful_kw = list(dict.fromkeys(
        nk for nk in (normalize_lex(k) for k in intent["keywords"])
        if nk and nk not in GENERIC_TERMS
    ))
    domain_terms = DOMAIN_TERMS.get(b_type, [])
    cat_match = bool(category) and bool(intent_cat) and (
        intent_cat in category or category in intent_cat
        or contains_any(category, domain_terms)
        or contains_any(intent_cat, domain_terms)
    )
    exact_name = count_matches(scheme_name, meaningful_kw)
    kw_match = count_matches(scheme_kw, meaningful_kw)
    dom_match = count_matches(detail_text, domain_terms)

    bt = normalize_lex(intent["benefitType"])
    b_terms: List[str] = []
    if "scholar" in bt:
        b_terms = ["scholarship", "financial assistance"]
    elif "subsid" in bt:
        b_terms = ["subsidy"]
    elif "loan" in bt or "business" in bt:
        b_terms = ["loan", "business"]
    elif "pension" in bt or "senior" in bt:
        b_terms = ["pension", "senior citizen"]

    bt_match = count_matches(detail_text, b_terms)
    det_match = count_matches(detail_text, meaningful_kw)

    raw_tokens = list(dict.fromkeys(t for t in normalize_lex(raw_need).split() if len(t) >= 2 and t not in GENERIC_TERMS))
    q_tok_name = count_matches(scheme_name, raw_tokens)

    strong = int(cat_match) + int(exact_name > 0) + int(kw_match > 0) + int(dom_match > 0)
    if strong == 0 and det_match == 0 and q_tok_name == 0:
        return 0

    score = 0
    score += 90 if cat_match else 0
    score += exact_name * 75
    score += q_tok_name * 100
    score += kw_match * 45
    score += dom_match * 30
    score += bt_match * 20
    score += det_match * 6

    if scheme_name == "national scholarship scheme" and (b_type.upper() == "STUDENT" or intent_cat == "education"):
        score += 500
    if requested_state is not None:
        if s_state == normalize_lex(requested_state):
            score += 150
        elif s_state == "all india":
            score += 20
    return score


def ndcg_at_k_single(ranked_labels: List[int], k: int) -> float:
    rel_k = ranked_labels[:k]
    ideal_k = sorted(ranked_labels, reverse=True)[:k]
    ideal_dcg = dcg_at_k(ideal_k, k=k)
    if ideal_dcg == 0.0:
        return 0.0
    return dcg_at_k(rel_k, k=k) / ideal_dcg


def evaluate_ranking_approach(
    df_eval: pd.DataFrame,
    score_col: str,
    model_name: str,
    track: str,
    label_col: str,
) -> Tuple[Dict[str, Any], List[Dict[str, Any]]]:
    """Compute NDCG@1, NDCG@2, Precision@1 (ge2 and ge1), MRR (ge2 and ge1), ties, and OOS top-1 rate."""
    ndcg1_all, ndcg2_all = [], []
    ndcg1_nonempty, ndcg2_nonempty = [], []
    p1_ge2, p1_ge1 = [], []
    mrr_ge2_all, mrr_ge1_all = [], []
    mrr_ge2_valid = []
    ties = 0
    oos_top1 = 0
    per_scen_rows: List[Dict[str, Any]] = []

    for scen_id, grp in df_eval.groupby("scenario_id", sort=True):
        # Deterministic tie breaking by pair_id ascending so evaluation is reproducible
        ordered = grp.sort_values(by=[score_col, "pair_id"], ascending=[False, True]).reset_index(drop=True)
        scores = ordered[score_col].tolist()
        if len(scores) == 2 and float(scores[0]) == float(scores[1]):
            ties += 1
        if ordered.loc[0, "jurisdiction_status"] == "OUT_OF_STATE":
            oos_top1 += 1

        labels = ordered[label_col].astype(int).tolist()
        n1 = ndcg_at_k_single(labels, 1)
        n2 = ndcg_at_k_single(labels, 2)
        ndcg1_all.append(n1)
        ndcg2_all.append(n2)
        if max(labels) > 0:
            ndcg1_nonempty.append(n1)
            ndcg2_nonempty.append(n2)

        top1_ge2 = 1.0 if labels[0] >= 2 else 0.0
        top1_ge1 = 1.0 if labels[0] >= 1 else 0.0
        p1_ge2.append(top1_ge2)
        p1_ge1.append(top1_ge1)

        r_ge2 = next((1.0 / (i + 1) for i, y in enumerate(labels) if y >= 2), 0.0)
        r_ge1 = next((1.0 / (i + 1) for i, y in enumerate(labels) if y >= 1), 0.0)
        mrr_ge2_all.append(r_ge2)
        mrr_ge1_all.append(r_ge1)
        if any(y >= 2 for y in labels):
            mrr_ge2_valid.append(r_ge2)

        per_scen_rows.append({
            "model_name": model_name,
            "track": track,
            "scenario_id": scen_id,
            "top1_pair_id": ordered.loc[0, "pair_id"],
            "top1_scheme_name": ordered.loc[0, "scheme_name"],
            "top1_score": round(float(scores[0]), 4),
            "top2_score": round(float(scores[1]), 4),
            "top1_true_grade": int(labels[0]),
            "top2_true_grade": int(labels[1]),
            "top1_jurisdiction": ordered.loc[0, "jurisdiction_status"],
            "tie_occurred": bool(float(scores[0]) == float(scores[1])),
            "ndcg_at_1": round(n1, 4),
            "ndcg_at_2": round(n2, 4),
            "precision_at_1_ge2": round(top1_ge2, 4),
            "mrr_ge2": round(r_ge2, 4),
        })

    summary = {
        "model_name": model_name,
        "track": track,
        "evaluated_scenarios": int(df_eval["scenario_id"].nunique()),
        "nonzero_ideal_scenarios": len(ndcg1_nonempty),
        "ndcg_at_1_all25": round(float(np.mean(ndcg1_all)), 4),
        "ndcg_at_2_all25": round(float(np.mean(ndcg2_all)), 4),
        "ndcg_at_1_nonzero_ideal": round(float(np.mean(ndcg1_nonempty)), 4) if ndcg1_nonempty else 0.0,
        "ndcg_at_2_nonzero_ideal": round(float(np.mean(ndcg2_nonempty)), 4) if ndcg2_nonempty else 0.0,
        "precision_at_1_ge2": round(float(np.mean(p1_ge2)), 4),
        "precision_at_1_ge1": round(float(np.mean(p1_ge1)), 4),
        "mrr_ge2_all25": round(float(np.mean(mrr_ge2_all)), 4),
        "mrr_ge2_valid_queries": round(float(np.mean(mrr_ge2_valid)), 4) if mrr_ge2_valid else 0.0,
        "mrr_ge1_all25": round(float(np.mean(mrr_ge1_all)), 4),
        "tied_scenarios": ties,
        "out_of_state_top1_count": oos_top1,
        "out_of_state_top1_rate": round(oos_top1 / 25.0, 4),
    }
    return summary, per_scen_rows


def main() -> None:
    # =========================================================================
    # PHASE 1: VALIDATE Pilot_AI_Annotated.xlsx & EXPORT CSV + METADATA
    # =========================================================================
    val_report, df_ai = validate_single_submission(
        submission_path=AI_XLSX_PATH,
        reference_csv_path=PILOT_A_SOURCE_CSV,
        reviewer_label="AI_GENERATED_PILOT",
        expect_blank=False,
    )
    if not val_report["passed"]:
        raise RuntimeError(f"Phase 1 validation failed on Pilot_AI_Annotated.xlsx: {val_report['errors']}")

    prov_df = pd.read_csv(V2_PROVENANCE_CSV)
    prov_sub = prov_df[prov_df["pair_id"].isin(df_ai["pair_id"])].copy()
    jur_check = df_ai[["pair_id", "jurisdiction_status"]].merge(
        prov_sub[["pair_id", "expected_jurisdiction_status", "candidate_source"]], on="pair_id"
    )
    jur_mismatches = int((jur_check["jurisdiction_status"] != jur_check["expected_jurisdiction_status"]).sum())

    # Export clean CSV without modifying Benchmark V2 schema
    df_ai[FULL_SCHEMA_COLUMNS].to_csv(EXPORTED_CSV_PATH, index=False, encoding="utf-8")

    # Separate provenance metadata file (never alters V2 schema)
    provenance_meta = {
        "annotation_provenance": "AI_GENERATED",
        "is_independent_human_gold": False,
        "warning": "AI-generated scheme-query judgments ONLY. NOT independent human annotations and NOT gold ground truth.",
        "source_workbook": str(AI_XLSX_PATH),
        "source_workbook_sha256": sha256_file(AI_XLSX_PATH),
        "exported_csv": str(EXPORTED_CSV_PATH),
        "exported_csv_sha256": sha256_file(EXPORTED_CSV_PATH),
        "benchmark_version": "benchmark_v2.0.0",
        "schema_version": "2.0.0",
        "exported_at_utc": datetime.now(timezone.utc).isoformat(),
        "validation": {
            **val_report,
            "jurisdiction_vs_reference_mismatches": jur_mismatches,
        },
        "distributions": {
            "relevance_grade": df_ai["relevance_grade"].value_counts().sort_index().to_dict(),
            "jurisdiction_status": df_ai["jurisdiction_status"].value_counts().to_dict(),
            "insufficient_information_flag": df_ai["insufficient_information_flag"].value_counts().to_dict(),
            "reasoning_note_non_empty": int((df_ai["reasoning_note"].str.strip() != "").sum()),
            "uncertainty_note_non_empty": int((df_ai["uncertainty_note"].str.strip() != "").sum()),
        },
    }
    PROVENANCE_META_PATH.write_text(json.dumps(provenance_meta, indent=2), encoding="utf-8")

    # =========================================================================
    # PHASE 2 & 3: PREPARE REAL FEATURES & EVALUATE ALL 5 APPROACHES
    # =========================================================================
    scenarios_df = pd.read_csv(BENCHMARK_SCENARIOS_CSV)
    cache_df = pd.read_csv(SCHEMES_CACHE_CSV)
    embeddings = np.load(SCHEME_EMBEDDINGS_NPY)
    sid_to_idx = {int(s): i for i, s in enumerate(cache_df["scheme_id"].astype(int).tolist())}

    eval_df = df_ai.copy()
    eval_df["scheme_id_int"] = eval_df["scheme_id"].astype(int)
    eval_df["scheme_id"] = eval_df["scheme_id_int"]
    eval_df["true_grade"] = eval_df["relevance_grade"].astype(int)
    eval_df["accessible_grade"] = np.where(
        eval_df["jurisdiction_status"].isin(["IN_STATE_MATCH", "CENTRAL_ALL_INDIA"]),
        eval_df["true_grade"],
        0,
    )

    # Merge non-sensitive scenario & scheme attributes from read-only sources
    eval_df = eval_df.merge(
        scenarios_df[
            [
                "scenario_id", "scenario_family", "sector", "intent_category",
                "intent_persona", "citizen_income", "citizen_income_missing",
                "citizen_is_student", "citizen_is_farmer",
            ]
        ].rename(columns={"citizen_income": "citizen_income_num"}),
        on="scenario_id",
        how="left",
    )
    eval_df = eval_df.merge(
        cache_df[
            [
                "scheme_id", "scheme_income_cap", "scheme_age_min", "scheme_age_max",
                "income_cap_status", "age_min_status", "age_max_status", "docs_status",
                "description", "benefits", "eligibility", "keywords",
            ]
        ],
        left_on="scheme_id_int",
        right_on="scheme_id",
        how="left",
        suffixes=("", "_cache"),
    )

    # Approach 2: Recompute offline all-MiniLM-L6-v2 cosine similarity
    encoder_model = SentenceTransformer("all-MiniLM-L6-v2", local_files_only=True)
    unique_queries = eval_df["query_text"].drop_duplicates().tolist()
    q_vecs = encoder_model.encode(unique_queries, convert_to_numpy=True)
    q_norms = np.linalg.norm(q_vecs, axis=1, keepdims=True)
    q_norms[q_norms == 0] = 1e-10
    q_vecs = q_vecs / q_norms
    q_vec_map = {q: q_vecs[i] for i, q in enumerate(unique_queries)}

    sim_scores = []
    lex_query_only = []
    lex_state_gated = []
    heuristic_scores = []
    model1_records = []

    for _, r in eval_df.iterrows():
        q_vec = q_vec_map[r["query_text"]]
        s_vec = embeddings[sid_to_idx[int(r["scheme_id_int"])]]
        sim = float(np.dot(q_vec, s_vec))
        sim_scores.append(sim)

        # Approach 1: Keyword-based retrieval baseline (both query-only & state-gated)
        intent = java_derive_intent(r["query_text"])
        lex_query_only.append(float(java_lexical_score(r, intent, r["query_text"], requested_state=None)))
        lex_state_gated.append(float(java_lexical_score(r, intent, r["query_text"], requested_state=r["citizen_state"])))

        # Approach 3: Heuristic baseline (0.6*sim + 0.2*state + 0.2*category)
        cat_ov = evaluate_category_overlap(r["intent_category"], r["scheme_category"])
        per_al = evaluate_persona_alignment(r["intent_persona"], r["scheme_beneficiary_role"])
        st_match = 1 if (
            r["scheme_state"] in (r["citizen_state"], "All India") or str(r["scheme_level"]).strip() == "Central"
        ) else 0
        cat_match = 1 if cat_ov in ("EXACT", "OVERLAP") else 0
        heuristic_scores.append(0.6 * max(0.0, min(1.0, sim)) + 0.2 * st_match + 0.2 * cat_match)

        # Build exact Model 1 pairwise record
        scenario_dict = {
            "workflow_id": int(str(r["scenario_id"]).replace("BENCH_Q", "")),
            "scenario_family_id": r["scenario_family"],
            "query_text": r["query_text"],
            "citizen_state": r["citizen_state"],
            "citizen_age": int(r["citizen_age"]),
            "citizen_income": float(r["citizen_income_num"]),
            "citizen_income_missing": int(r["citizen_income_missing"]),
            "citizen_is_student": int(r["citizen_is_student"]),
            "citizen_is_farmer": int(r["citizen_is_farmer"]),
            "citizen_held_docs": r["citizen_held_docs"],
        }
        rec = build_pair_record(
            scenario_dict=scenario_dict,
            scheme_row=r,
            semantic_sim=max(0.0, min(1.0, sim)),
            category_overlap=cat_ov,
            persona_alignment=per_al,
            relevance_grade=int(r["true_grade"]),
        )
        model1_records.append(rec)

    eval_df["score_semantic"] = sim_scores
    eval_df["score_keyword_query_only"] = lex_query_only
    eval_df["score_keyword_state_gated"] = lex_state_gated
    eval_df["score_heuristic"] = heuristic_scores

    # Approach 4: Model 1 (LightGBM Hybrid + Residual)
    with open(MODEL_DIR / "feature_names.json", "r", encoding="utf-8") as f:
        lgb_feat_names = json.load(f)
    cat_cols = [
        "citizen_state", "scheme_category", "scheme_state", "scheme_level",
        "scheme_beneficiary_role", "income_cap_status", "age_min_status", "age_max_status", "docs_status",
    ]
    encoder = joblib.load(MODEL_DIR / "preprocessing_pipeline.joblib")
    m1_df = pd.DataFrame(model1_records)
    m1_df[cat_cols] = encoder.transform(m1_df[cat_cols].astype(str))
    unseen_cat_cells = int((m1_df[cat_cols].values == -1).sum())

    lgb_hybrid = joblib.load(MODEL_DIR / "lightgbm_ranker_hybrid.joblib")
    lgb_residual = joblib.load(MODEL_DIR / "lightgbm_ranker_residual.joblib")
    eval_df["score_lgbm_hybrid"] = lgb_hybrid.predict(m1_df[lgb_feat_names["variant_a_hybrid"]])
    eval_df["score_lgbm_residual"] = lgb_residual.predict(m1_df[lgb_feat_names["variant_b_residual"]])

    # Approach 5: Model 2 (Random Forest & XGBoost)
    m2_input = eval_df.copy()
    m2_input["semantic_similarity"] = eval_df["score_semantic"].clip(0.0, 1.0)
    m2_input["relevance_grade"] = eval_df["true_grade"]
    X_m2, _, _ = extract_model2_features(m2_input, source_type="pilot_ai_eval")

    rf_model = joblib.load(MODEL_DIR / "random_forest_recommender.joblib")
    xgb_model = joblib.load(MODEL_DIR / "xgboost_recommender.joblib")

    rf_probs = rf_model.predict_proba(X_m2)
    xgb_probs = xgb_model.predict_proba(X_m2)
    grades_3 = np.array([0.0, 1.0, 2.0])
    eval_df["score_rf"] = rf_probs @ grades_3
    eval_df["score_xgb"] = xgb_probs @ grades_3
    eval_df["pred_rf"] = rf_model.predict(X_m2).astype(int)
    eval_df["pred_xgb"] = xgb_model.predict(X_m2).astype(int)

    # Classification metrics for Model 2 (4-class strict [0,1,2,3] + 3-class collapsed diagnostic)
    y_true_4 = eval_df["true_grade"].to_numpy()
    y_true_3 = np.minimum(y_true_4, 2)
    cls_metrics: Dict[str, Any] = {}
    for key, pred_col in [("RandomForest", "pred_rf"), ("XGBoost", "pred_xgb")]:
        y_pred = eval_df[pred_col].to_numpy()
        cls_metrics[key] = {
            "model_classes": [int(c) for c in (rf_model.classes_ if key == "RandomForest" else xgb_model.classes_)],
            "macro_f1_4class_0_to_3": round(float(f1_score(y_true_4, y_pred, labels=[0, 1, 2, 3], average="macro", zero_division=0)), 4),
            "confusion_matrix_4x4": confusion_matrix(y_true_4, y_pred, labels=[0, 1, 2, 3]).tolist(),
            "macro_f1_3class_grade3_collapsed_to_2_diagnostic": round(float(f1_score(y_true_3, y_pred, labels=[0, 1, 2], average="macro", zero_division=0)), 4),
            "confusion_matrix_3x3_collapsed_diagnostic": confusion_matrix(y_true_3, y_pred, labels=[0, 1, 2]).tolist(),
            "exact_accuracy_4class": round(float((y_true_4 == y_pred).mean()), 4),
        }

    # Evaluate all ranking models across Track A (Topical) and Track B (Jurisdiction-Filtered)
    approaches = [
        ("1a_Keyword_Lexical_QueryOnly", "score_keyword_query_only"),
        ("1b_Keyword_Lexical_StateGated", "score_keyword_state_gated"),
        ("2_Semantic_allMiniLM_L6_v2", "score_semantic"),
        ("3_Heuristic_Baseline_0.6Sim_0.2St_0.2Cat", "score_heuristic"),
        ("4a_Model1_LightGBM_Hybrid_20feat", "score_lgbm_hybrid"),
        ("4b_Model1_LightGBM_Residual_19feat", "score_lgbm_residual"),
        ("5a_Model2_RandomForest_8feat", "score_rf"),
        ("5b_Model2_XGBoost_8feat", "score_xgb"),
    ]

    comparison_rows: List[Dict[str, Any]] = []
    per_scenario_rows: List[Dict[str, Any]] = []

    for name, col in approaches:
        s_top, rows_top = evaluate_ranking_approach(eval_df, col, name, "TRACK_A_TOPICAL", "true_grade")
        s_acc, rows_acc = evaluate_ranking_approach(eval_df, col, name, "TRACK_B_JURISDICTION_FILTERED", "accessible_grade")

        # Attach macro F1 info if classifier
        for s in (s_top, s_acc):
            if "RandomForest" in name:
                s["macro_f1_4class"] = cls_metrics["RandomForest"]["macro_f1_4class_0_to_3"]
                s["macro_f1_3class_collapsed_diag"] = cls_metrics["RandomForest"]["macro_f1_3class_grade3_collapsed_to_2_diagnostic"]
            elif "XGBoost" in name:
                s["macro_f1_4class"] = cls_metrics["XGBoost"]["macro_f1_4class_0_to_3"]
                s["macro_f1_3class_collapsed_diag"] = cls_metrics["XGBoost"]["macro_f1_3class_grade3_collapsed_to_2_diagnostic"]
            else:
                s["macro_f1_4class"] = "N/A (Ranker/Score)"
                s["macro_f1_3class_collapsed_diag"] = "N/A"
            comparison_rows.append(s)

        per_scenario_rows.extend(rows_top)
        per_scenario_rows.extend(rows_acc)

    comp_df = pd.DataFrame(comparison_rows)
    scen_df = pd.DataFrame(per_scenario_rows)
    comp_df.to_csv(OUTPUT_COMPARISON_CSV, index=False, encoding="utf-8")
    scen_df.to_csv(OUTPUT_PER_SCENARIO_CSV, index=False, encoding="utf-8")

    # =========================================================================
    # PHASE 4: SCIENTIFIC INTEGRITY & LEAKAGE AUDIT
    # =========================================================================
    train_df = pd.read_csv(TRAIN_CSV)
    train_sids = set(train_df["scheme_id"].astype(int))
    pilot_sids = set(eval_df["scheme_id_int"].astype(int))
    train_queries = set(train_df["query_text"].str.lower().str.strip())
    pilot_queries = set(eval_df["query_text"].str.lower().str.strip())

    # Query semantic cosine overlap between train queries and pilot scenarios
    uniq_train_q = train_df[["scenario_family_id", "query_text"]].drop_duplicates().reset_index(drop=True)
    tq_vecs = encoder_model.encode(uniq_train_q["query_text"].tolist(), convert_to_numpy=True)
    tq_vecs = tq_vecs / np.clip(np.linalg.norm(tq_vecs, axis=1, keepdims=True), 1e-10, None)
    pq_vecs = encoder_model.encode(scenarios_df["query_text"].tolist(), convert_to_numpy=True)
    pq_vecs = pq_vecs / np.clip(np.linalg.norm(pq_vecs, axis=1, keepdims=True), 1e-10, None)
    sim_mat = pq_vecs @ tq_vecs.T
    high_sim_queries = []
    for i, srow in scenarios_df.iterrows():
        j = int(np.argmax(sim_mat[i]))
        max_s = float(sim_mat[i, j])
        if max_s >= 0.70:
            high_sim_queries.append({
                "pilot_scenario_id": srow["scenario_id"],
                "pilot_query": srow["query_text"],
                "closest_train_family": uniq_train_q.loc[j, "scenario_family_id"],
                "closest_train_query": uniq_train_q.loc[j, "query_text"],
                "cosine_sim": round(max_s, 4),
            })

    # Provenance semantic_similarity parity
    prov_sim_merge = eval_df[["pair_id", "score_semantic"]].merge(prov_sub[["pair_id", "semantic_similarity"]], on="pair_id")
    max_sim_diff = float(np.max(np.abs(prov_sim_merge["score_semantic"] - prov_sim_merge["semantic_similarity"])))

    # Correlation between AI grades & heuristic/semantic/waterfall labels
    waterfall_preds = m1_df["relevance_grade"].to_numpy()  # wait: build_pair_record received true_grade above, compute actual waterfall!
    actual_wf = []
    for _, r in eval_df.iterrows():
        from waterfall_labeler import assign_relevance_grade
        c_ov = evaluate_category_overlap(r["intent_category"], r["scheme_category"])
        p_al = evaluate_persona_alignment(r["intent_persona"], r["scheme_beneficiary_role"])
        s_clamped = max(0.0, min(1.0, float(r["score_semantic"])))
        actual_wf.append(assign_relevance_grade(s_clamped, c_ov, p_al))
    eval_df["waterfall_teacher_grade"] = actual_wf

    summary_payload = {
        "provenance_metadata": provenance_meta,
        "provenance_semantic_max_abs_diff": round(max_sim_diff, 6),
        "lgbm_unseen_ordinal_categorical_cells": unseen_cat_cells,
        "model2_constant_features_on_pilot": {
            "adjacent_sector_flag_nonzero": int((X_m2["adjacent_sector_flag"] != 0).sum()),
            "scheme_verified_prior_unique": X_m2["scheme_verified_prior"].unique().tolist(),
            "log_scheme_recommendations_unique": X_m2["log_scheme_recommendations"].unique().tolist(),
        },
        "classification_metrics": cls_metrics,
        "comparison": comparison_rows,
        "integrity_audit": {
            "train_rows": int(len(train_df)),
            "pilot_pairs": int(len(eval_df)),
            "unique_pilot_schemes": len(pilot_sids),
            "overlapping_scheme_ids_count": len(train_sids & pilot_sids),
            "overlapping_scheme_ids": sorted(train_sids & pilot_sids),
            "exact_pair_overlap_count": len(
                set(zip(train_df["query_text"].str.lower(), train_df["scheme_id"].astype(int)))
                & set(zip(eval_df["query_text"].str.lower(), eval_df["scheme_id_int"].astype(int)))
            ),
            "exact_query_text_overlap": sorted(train_queries & pilot_queries),
            "high_semantic_query_overlap_ge_0.70": high_sim_queries,
            "ai_grade_vs_waterfall_grade_crosstab": pd.crosstab(
                pd.Series(eval_df["true_grade"], name="ai_grade"),
                pd.Series(eval_df["waterfall_teacher_grade"], name="waterfall_grade"),
            ).to_dict(),
        },
    }
    AUDIT_SUMMARY_JSON.write_text(json.dumps(summary_payload, indent=2), encoding="utf-8")

    print("Evaluation complete.")
    print("\n=== TRACK A & TRACK B COMPARISON ===")
    print(comp_df[["model_name", "track", "ndcg_at_1_all25", "ndcg_at_2_all25", "precision_at_1_ge2", "mrr_ge2_all25", "tied_scenarios", "out_of_state_top1_count", "macro_f1_4class"]].to_string(index=False))
    print("\n=== MODEL 2 CLASSIFICATION METRICS ===")
    print(json.dumps(cls_metrics, indent=2))
    print("\n=== INTEGRITY AUDIT HIGHLIGHTS ===")
    print("scheme_id overlap:", summary_payload["integrity_audit"]["overlapping_scheme_ids_count"], "of", len(pilot_sids))
    print("exact_query overlap:", summary_payload["integrity_audit"]["exact_query_text_overlap"])
    print("high_sim_query_overlap (>=0.70):", len(high_sim_queries))
    print("lgbm unseen categorical cells:", unseen_cat_cells)
    print("semantic max abs diff vs provenance:", max_sim_diff)


if __name__ == "__main__":
    main()
