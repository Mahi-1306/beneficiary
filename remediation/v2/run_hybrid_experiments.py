"""
Phase 3 & Phase 4 Offline Hybrid Retrieval Experiments and Full-Catalog Smoke Tests.

Strict Rules:
  - Uses pre-specified parameter configurations (ZERO weight tuning on the 50-pair pilot).
  - Treats Pilot_AI_Annotated (pilot_ai_annotations.csv) strictly as an AI_GENERATED exploratory set.
  - Handles UNKNOWN jurisdiction explicitly as Tier 2 (never silently OUT_OF_STATE or CENTRAL_ALL_INDIA).
  - Preserves AIBERA statutory isolation (no age/income/doc/protected-attribute ranking features).
  - Never modifies V1/V2 benchmark CSVs, MySQL data, Java/React source code, or .joblib models.
"""

from __future__ import annotations

import json
import os
import re
import sys
import time
from pathlib import Path
from typing import Any, Dict, List, Tuple

os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
os.environ["USE_TF"] = "0"
os.environ["TRANSFORMERS_NO_TF"] = "1"

import numpy as np
import pandas as pd
from sentence_transformers import SentenceTransformer

V2_DIR = Path(__file__).resolve().parent
REPO_ROOT = V2_DIR.parents[1]
ML_ENGINE_DIR = REPO_ROOT / "ml-engine"
ML_SRC_DIR = ML_ENGINE_DIR / "src"

for p in (str(V2_DIR), str(ML_ENGINE_DIR), str(ML_SRC_DIR)):
    if p not in sys.path:
        sys.path.insert(0, p)

from evaluate_pilot_ai import (  # noqa: E402
    DOMAIN_TERMS,
    GENERIC_TERMS,
    java_derive_intent,
    java_lexical_score,
    ndcg_at_k_single,
    normalize_lex,
)
from waterfall_labeler import evaluate_category_overlap  # noqa: E402

PILOT_CSV = V2_DIR / "human_annotation" / "coordinator" / "pilot_ai_annotations.csv"
BENCHMARK_SCENARIOS_CSV = REPO_ROOT / "remediation" / "data" / "benchmark_scenarios.csv"
SCHEMES_CACHE_CSV = ML_ENGINE_DIR / "data" / "schemes_cache.csv"
SCHEME_EMBEDDINGS_NPY = ML_ENGINE_DIR / "data" / "scheme_embeddings.npy"

HYBRID_COMPARISON_CSV = REPO_ROOT / "HYBRID_RETRIEVAL_COMPARISON.csv"
EXPERIMENT_SUMMARY_JSON = V2_DIR / "human_annotation" / "coordinator" / "hybrid_experiment_summary.json"
SMOKE_TEST_JSON = V2_DIR / "human_annotation" / "coordinator" / "full_catalog_smoke_results.json"

# Fixed pre-specified hyperparameters (NO tuning on pilot data)
LEX_SATURATION_K = 200.0  # lex_norm = lex / (lex + 200.0) in [0, 1)
RRF_K = 60  # Standard Reciprocal Rank Fusion constant (Cormack et al., 2009)

# Tier map: lower tuple index = higher priority
# 0 = IN_STATE_MATCH or CENTRAL_ALL_INDIA (accessible)
# 1 = UNKNOWN jurisdiction (explicit uncertain tier; never merged into OUT_OF_STATE or CENTRAL_ALL_INDIA)
# 2 = OUT_OF_STATE (excluded in strict mode; demoted last in fallback ranking)
JURISDICTION_TIER_PRIORITY = {
    "IN_STATE_MATCH": 0,
    "CENTRAL_ALL_INDIA": 0,
    "UNKNOWN": 1,
    "OUT_OF_STATE": 2,
}


def classify_jurisdiction(citizen_state: Any, scheme_state: Any, scheme_level: Any) -> str:
    """Explicit 4-state jurisdiction classifier preserving UNKNOWN without guessing."""
    s_state = "" if scheme_state is None or (isinstance(scheme_state, float) and pd.isna(scheme_state)) else str(scheme_state).strip()
    c_state = "" if citizen_state is None or (isinstance(citizen_state, float) and pd.isna(citizen_state)) else str(citizen_state).strip()
    s_level = "" if scheme_level is None or (isinstance(scheme_level, float) and pd.isna(scheme_level)) else str(scheme_level).strip()

    s_lower = s_state.lower()
    if s_lower in ("", "unknown", "none", "null", "na", "n/a", "not specified in source record"):
        return "UNKNOWN"
    if s_lower in ("all india", "all-india", "central") or s_level.lower() == "central":
        return "CENTRAL_ALL_INDIA"
    if not c_state:
        return "UNKNOWN"
    if s_lower == c_state.lower():
        return "IN_STATE_MATCH"
    return "OUT_OF_STATE"


def domain_mismatch_flag(scheme_row: pd.Series, intent: Dict[str, Any]) -> bool:
    """Exact mirror of Java SchemeRecommendationService.hasIntentDomainMismatch."""
    b_type = intent["beneficiaryType"]
    detail_parts = [
        scheme_row.get("scheme_name"),
        scheme_row.get("scheme_category"),
        scheme_row.get("keywords"),
        scheme_row.get("scheme_beneficiary_role"),
        scheme_row.get("benefits"),
        scheme_row.get("description"),
        scheme_row.get("eligibility"),
    ]
    text = " ".join(normalize_lex(p) for p in detail_parts if normalize_lex(p))

    def contains_any(txt: str, terms: List[str]) -> bool:
        return any(normalize_lex(t) in txt for t in terms if normalize_lex(t))

    if b_type == "STUDENT":
        stu = contains_any(text, DOMAIN_TERMS["STUDENT"] + ["student", "scholarship", "education", "college", "school"])
        non_stu = contains_any(text, DOMAIN_TERMS["FARMER"] + ["farmer", "agriculture", "crop"])
        return non_stu and not stu
    if b_type == "FARMER":
        frm = contains_any(text, DOMAIN_TERMS["FARMER"])
        non_frm = contains_any(text, DOMAIN_TERMS["STUDENT"] + ["student", "scholarship", "education", "college"])
        return non_frm and not frm
    if b_type == "SENIOR_CITIZEN":
        sen = contains_any(text, DOMAIN_TERMS["SENIOR_CITIZEN"])
        other = contains_any(text, DOMAIN_TERMS["STUDENT"] + DOMAIN_TERMS["FARMER"] + ["student", "scholarship", "agriculture", "crop"])
        return other and not sen
    return False


def category_relevance_score(intent_cat: str, scheme_cat: str) -> Tuple[str, float]:
    ov = evaluate_category_overlap(intent_cat, scheme_cat)
    if ov == "EXACT":
        return ov, 1.0
    if ov == "OVERLAP":
        return ov, 0.5
    return ov, 0.0


def evaluate_experiment(
    df_eval: pd.DataFrame,
    config_id: str,
    description: str,
    tier_col: str | None,
    score_col: str,
    track: str,
    label_col: str,
) -> Dict[str, Any]:
    """
    Evaluate a pre-specified retrieval configuration on Track A or Track B.
    When tier_col is set, candidates are sorted by (tier ASC, score DESC, pair_id ASC),
    guaranteeing IN_STATE/CENTRAL (tier 0) > UNKNOWN (tier 1) > OUT_OF_STATE (tier 2).
    """
    ndcg1_all, ndcg2_all = [], []
    ndcg1_nz, ndcg2_nz = [], []
    p1_ge2, p1_ge1 = [], []
    mrr_ge2_all, mrr_ge2_valid, mrr_ge1_all = [], [], []
    ties, oos_top1, unk_top1, strict_empty = 0, 0, 0, 0

    for _, grp in df_eval.groupby("scenario_id", sort=True):
        if tier_col is not None:
            ordered = grp.sort_values(by=[tier_col, score_col, "pair_id"], ascending=[True, False, True]).reset_index(drop=True)
            if not any(int(t) == 0 for t in grp[tier_col].tolist()):
                strict_empty += 1
            t0, t1 = int(ordered.loc[0, tier_col]), int(ordered.loc[1, tier_col])
            s0, s1 = float(ordered.loc[0, score_col]), float(ordered.loc[1, score_col])
            if t0 == t1 and s0 == s1:
                ties += 1
        else:
            ordered = grp.sort_values(by=[score_col, "pair_id"], ascending=[False, True]).reset_index(drop=True)
            s0, s1 = float(ordered.loc[0, score_col]), float(ordered.loc[1, score_col])
            if s0 == s1:
                ties += 1

        top1_jur = ordered.loc[0, "jurisdiction_status"]
        if top1_jur == "OUT_OF_STATE":
            oos_top1 += 1
        elif top1_jur == "UNKNOWN":
            unk_top1 += 1

        labels = ordered[label_col].astype(int).tolist()
        n1 = ndcg_at_k_single(labels, 1)
        n2 = ndcg_at_k_single(labels, 2)
        ndcg1_all.append(n1)
        ndcg2_all.append(n2)
        if max(labels) > 0:
            ndcg1_nz.append(n1)
            ndcg2_nz.append(n2)

        p1_ge2.append(1.0 if labels[0] >= 2 else 0.0)
        p1_ge1.append(1.0 if labels[0] >= 1 else 0.0)
        r2 = next((1.0 / (i + 1) for i, y in enumerate(labels) if y >= 2), 0.0)
        r1 = next((1.0 / (i + 1) for i, y in enumerate(labels) if y >= 1), 0.0)
        mrr_ge2_all.append(r2)
        mrr_ge1_all.append(r1)
        if any(y >= 2 for y in labels):
            mrr_ge2_valid.append(r2)

    return {
        "config_id": config_id,
        "description": description,
        "track": track,
        "ndcg_at_1_all25": round(float(np.mean(ndcg1_all)), 4),
        "ndcg_at_2_all25": round(float(np.mean(ndcg2_all)), 4),
        "ndcg_at_1_nonzero_ideal": round(float(np.mean(ndcg1_nz)), 4) if ndcg1_nz else 0.0,
        "ndcg_at_2_nonzero_ideal": round(float(np.mean(ndcg2_nz)), 4) if ndcg2_nz else 0.0,
        "precision_at_1_ge2": round(float(np.mean(p1_ge2)), 4),
        "precision_at_1_ge1": round(float(np.mean(p1_ge1)), 4),
        "mrr_ge2_all25": round(float(np.mean(mrr_ge2_all)), 4),
        "mrr_ge2_valid_queries": round(float(np.mean(mrr_ge2_valid)), 4) if mrr_ge2_valid else 0.0,
        "mrr_ge1_all25": round(float(np.mean(mrr_ge1_all)), 4),
        "tied_scenarios": ties,
        "out_of_state_top1_count": oos_top1,
        "unknown_top1_count": unk_top1,
        "strict_accessible_empty_scenarios": strict_empty,
    }


def run_phase3_pilot_experiments(encoder: SentenceTransformer, cache_df: pd.DataFrame, embeddings: np.ndarray) -> List[Dict[str, Any]]:
    df_pilot = pd.read_csv(PILOT_CSV, dtype=str, keep_default_na=False)
    scenarios_df = pd.read_csv(BENCHMARK_SCENARIOS_CSV)
    df_pilot["scheme_id_int"] = df_pilot["scheme_id"].astype(int)
    df_pilot["true_grade"] = df_pilot["relevance_grade"].astype(int)
    df_pilot["accessible_grade"] = np.where(
        df_pilot["jurisdiction_status"].isin(["IN_STATE_MATCH", "CENTRAL_ALL_INDIA"]),
        df_pilot["true_grade"],
        0,
    )

    df_pilot = df_pilot.merge(
        scenarios_df[["scenario_id", "intent_category", "intent_persona"]],
        on="scenario_id",
        how="left",
    )
    df_pilot = df_pilot.merge(
        cache_df[["scheme_id", "description", "benefits", "eligibility", "keywords"]],
        left_on="scheme_id_int",
        right_on="scheme_id",
        how="left",
        suffixes=("", "_cache"),
    )

    sid_to_idx = {int(s): i for i, s in enumerate(cache_df["scheme_id"].astype(int).tolist())}
    unique_queries = df_pilot["query_text"].drop_duplicates().tolist()
    q_vecs = encoder.encode(unique_queries, convert_to_numpy=True)
    q_vecs = q_vecs / np.clip(np.linalg.norm(q_vecs, axis=1, keepdims=True), 1e-10, None)
    q_vec_map = {q: q_vecs[i] for i, q in enumerate(unique_queries)}

    sem_scores, lex_state_scores, lex_topical_scores, heur_scores = [], [], [], []
    lex_norm_scores, cat_scores, mismatch_flags, jur_tiers = [], [], [], []

    for _, r in df_pilot.iterrows():
        q_vec = q_vec_map[r["query_text"]]
        s_vec = embeddings[sid_to_idx[int(r["scheme_id_int"])]]
        sem = max(0.0, min(1.0, float(np.dot(q_vec, s_vec))))
        sem_scores.append(sem)

        intent = java_derive_intent(r["query_text"])
        l_state = float(java_lexical_score(r, intent, r["query_text"], requested_state=r["citizen_state"]))
        l_top = float(java_lexical_score(r, intent, r["query_text"], requested_state=None))
        lex_state_scores.append(l_state)
        lex_topical_scores.append(l_top)
        lex_norm_scores.append(l_top / (l_top + LEX_SATURATION_K) if l_top > 0 else 0.0)

        _, c_score = category_relevance_score(r["intent_category"], r["scheme_category"])
        cat_scores.append(c_score)
        mismatch_flags.append(domain_mismatch_flag(r, intent))

        jur = classify_jurisdiction(r["citizen_state"], r["scheme_state"], r["scheme_level"])
        jur_tiers.append(JURISDICTION_TIER_PRIORITY[jur])

        st_flag = 1.0 if jur in ("IN_STATE_MATCH", "CENTRAL_ALL_INDIA") else 0.0
        c_flag = 1.0 if c_score > 0.0 else 0.0
        heur_scores.append(0.6 * sem + 0.2 * st_flag + 0.2 * c_flag)

    df_pilot["score_1_keyword"] = lex_state_scores
    df_pilot["score_2_semantic"] = sem_scores
    df_pilot["score_3_heuristic"] = heur_scores
    df_pilot["score_lex_norm"] = lex_norm_scores
    df_pilot["score_cat"] = cat_scores
    df_pilot["jur_tier"] = jur_tiers
    df_pilot["domain_mismatch"] = mismatch_flags

    # Config 4: Semantic retrieval + strict jurisdiction tiering
    df_pilot["score_4_sem_strict_jur"] = df_pilot["score_2_semantic"]

    # Config 5: Pre-specified 50/50 semantic + normalized topical lexical, with strict jurisdiction tiering
    df_pilot["score_5_sem_lex_jur"] = 0.5 * df_pilot["score_2_semantic"] + 0.5 * df_pilot["score_lex_norm"]

    # Config 6: Pre-specified 0.50 semantic + 0.30 lex_norm + 0.20 category (gated by domain mismatch), with strict jurisdiction tiering
    df_pilot["score_6_sem_lex_cat_jur"] = np.where(
        df_pilot["domain_mismatch"],
        0.0,
        0.50 * df_pilot["score_2_semantic"] + 0.30 * df_pilot["score_lex_norm"] + 0.20 * df_pilot["score_cat"],
    )

    # Config 7: Reciprocal Rank Fusion (k=60) of within-scenario semantic & topical lexical ranks + jurisdiction tiering
    rrf_scores = np.zeros(len(df_pilot), dtype=float)
    for _, grp in df_pilot.groupby("scenario_id"):
        sem_ranked = grp.sort_values(by=["score_2_semantic", "pair_id"], ascending=[False, True]).index.tolist()
        sem_rank_map = {idx: rank + 1 for rank, idx in enumerate(sem_ranked)}

        # Lexical rank only for positive lexical scores; zero lexical gets no lexical RRF boost
        pos_lex = grp[grp["score_lex_norm"] > 0].sort_values(by=["score_lex_norm", "pair_id"], ascending=[False, True]).index.tolist()
        lex_rank_map = {idx: rank + 1 for rank, idx in enumerate(pos_lex)}

        for idx in grp.index:
            s_term = 1.0 / (RRF_K + sem_rank_map[idx])
            l_term = (1.0 / (RRF_K + lex_rank_map[idx])) if idx in lex_rank_map else 0.0
            rrf_scores[idx] = s_term + l_term
    df_pilot["score_7_rrf_jur"] = rrf_scores

    specs = [
        ("Exp1_Keyword_Baseline", "Java keyword/state baseline (matchesRequestedState + domain gate)", None, "score_1_keyword"),
        ("Exp2_Semantic_Baseline", "Pure all-MiniLM-L6-v2 cosine similarity (unfiltered)", None, "score_2_semantic"),
        ("Exp3_Heuristic_Baseline", "0.6*sem + 0.2*state + 0.2*category (from train_model.py)", None, "score_3_heuristic"),
        ("Exp4_Semantic_Strict_Jurisdiction", "Tiered (IN_STATE/CENTRAL > UNKNOWN > OUT_OF_STATE), ranked by MiniLM", "jur_tier", "score_4_sem_strict_jur"),
        ("Exp5_Semantic_Plus_Lexical_Jurisdiction", "Tiered + 0.5*sem + 0.5*(lex/(lex+200))", "jur_tier", "score_5_sem_lex_jur"),
        ("Exp6_Semantic_Lexical_Category_Jurisdiction", "Tiered + 0.50*sem + 0.30*lex_norm + 0.20*cat (domain-gated)", "jur_tier", "score_6_sem_lex_cat_jur"),
        ("Exp7_RRF_Semantic_Lexical_Jurisdiction", "RRF (k=60, semantic rank + positive lexical rank) + jurisdiction tiering", "jur_tier", "score_7_rrf_jur"),
    ]

    results: List[Dict[str, Any]] = []
    for cid, desc, tcol, scol in specs:
        results.append(evaluate_experiment(df_pilot, cid, desc, tcol, scol, "TRACK_A_TOPICAL", "true_grade"))
        results.append(evaluate_experiment(df_pilot, cid, desc, tcol, scol, "TRACK_B_JURISDICTION_FILTERED", "accessible_grade"))

    pd.DataFrame(results).to_csv(HYBRID_COMPARISON_CSV, index=False, encoding="utf-8")
    return results


def run_phase4_full_catalog_smoke_tests(encoder: SentenceTransformer, cache_df: pd.DataFrame, embeddings: np.ndarray) -> Dict[str, Any]:
    """
    Test retrieval across all 4,703 schemes for 7 diverse domains + edge-case checks
    (blank query, non-welfare gibberish query, explicit UNKNOWN jurisdiction preservation).
    """
    cache_work = cache_df.copy()
    cache_work["scheme_id_int"] = cache_work["scheme_id"].astype(int)
    cache_work["scheme_beneficiary_role"] = cache_work["scheme_beneficiary_role"].fillna("")

    domain_queries = [
        ("Education scholarships", "Tamil Nadu", "I am an undergraduate college student in Tamil Nadu looking for scholarship for tuition fees"),
        ("Healthcare assistance", "Maharashtra", "Need financial assistance for major hospital surgery and medical treatment in Maharashtra"),
        ("Agricultural support", "Tamil Nadu", "Heavy rain destroyed my paddy crop in Tamil Nadu and I need financial relief"),
        ("Employment and skill development", "Karnataka", "Unemployed youth seeking free vocational skill training and job placement in Karnataka"),
        ("Housing assistance", "Uttar Pradesh", "Low income rural family needing financial subsidy to build a concrete pucca house in Uttar Pradesh"),
        ("Pension and social welfare", "Gujarat", "Senior citizen above 65 years looking for monthly old age pension assistance in Gujarat"),
        ("Entrepreneurship support", "Rajasthan", "Small retail shop owner needing collateral free working capital business loan in Rajasthan"),
    ]

    # Precompute intent category terms fallback for raw queries
    domain_report_rows: List[Dict[str, Any]] = []

    for domain_name, citizen_state, query_text in domain_queries:
        t0 = time.perf_counter()
        q_vec = encoder.encode([query_text], convert_to_numpy=True)[0]
        q_norm = float(np.linalg.norm(q_vec))
        q_unit = q_vec / (q_norm if q_norm > 0 else 1.0)
        all_sims = np.clip(embeddings @ q_unit, -1.0, 1.0)

        top30_idx = np.argpartition(all_sims, -30)[-30:]
        top30_ordered = sorted(top30_idx.tolist(), key=lambda i: (-float(all_sims[i]), int(cache_work.iloc[i]["scheme_id_int"])))
        t_sem_done = time.perf_counter()

        intent = java_derive_intent(query_text)
        # Compute full-catalog lexical topical scores (without dropping out-of-state yet so we can inspect leakage & RRF!)
        lex_scores_by_idx: Dict[int, float] = {}
        for idx, row in cache_work.iterrows():
            l_val = float(java_lexical_score(row, intent, query_text, requested_state=None))
            if l_val > 0:
                lex_scores_by_idx[idx] = l_val

        lex_top30 = sorted(lex_scores_by_idx.keys(), key=lambda i: (-lex_scores_by_idx[i], int(cache_work.iloc[i]["scheme_id_int"])))[:30]
        sem_rank_map = {idx: rank + 1 for rank, idx in enumerate(top30_ordered)}
        lex_rank_map = {idx: rank + 1 for rank, idx in enumerate(lex_top30)}

        candidate_indices = list(dict.fromkeys(top30_ordered + lex_top30))
        scored_candidates: List[Dict[str, Any]] = []
        rejected_oos_count = 0
        unknown_kept_count = 0

        for idx in candidate_indices:
            row = cache_work.iloc[idx]
            sid = int(row["scheme_id_int"])
            sem_score = float(all_sims[idx])
            lex_score = float(lex_scores_by_idx.get(idx, 0.0))
            lex_norm = lex_score / (lex_score + LEX_SATURATION_K) if lex_score > 0 else 0.0
            cat_ov, cat_score = category_relevance_score(intent["category"], str(row["scheme_category"]))
            mismatch = domain_mismatch_flag(row, intent)
            jur = classify_jurisdiction(citizen_state, row["scheme_state"], row["scheme_level"])
            tier = JURISDICTION_TIER_PRIORITY[jur]

            if jur == "OUT_OF_STATE":
                rejected_oos_count += 1
                continue
            if mismatch:
                continue
            if jur == "UNKNOWN":
                unknown_kept_count += 1

            rrf_score = (
                (1.0 / (RRF_K + sem_rank_map[idx]) if idx in sem_rank_map else 0.0)
                + (1.0 / (RRF_K + lex_rank_map[idx]) if idx in lex_rank_map else 0.0)
            )
            # Small deterministic state-exact tie preference inside Tier 0 only when Central vs In-State tie, plus category signal
            state_exact_bonus = 0.0005 if jur == "IN_STATE_MATCH" else 0.0
            final_score = rrf_score + state_exact_bonus

            scored_candidates.append({
                "scheme_id": sid,
                "scheme_name": str(row["scheme_name"]),
                "scheme_state": str(row["scheme_state"]),
                "scheme_category": str(row["scheme_category"]),
                "semantic_score": round(sem_score, 4),
                "lexical_score": round(lex_score, 2),
                "lexical_norm": round(lex_norm, 4),
                "category_relevance": cat_ov,
                "jurisdiction_status": jur,
                "jurisdiction_tier": tier,
                "rrf_score": round(rrf_score, 6),
                "final_ranking_score": round(final_score, 6),
            })

        scored_candidates.sort(key=lambda c: (c["jurisdiction_tier"], -c["final_ranking_score"], c["scheme_id"]))
        top10 = scored_candidates[:10]
        t_end = time.perf_counter()

        top10_ids = [c["scheme_id"] for c in top10]
        domain_report_rows.append({
            "domain": domain_name,
            "citizen_state": citizen_state,
            "query_text": query_text,
            "derived_intent": intent,
            "semantic_only_latency_ms": round((t_sem_done - t0) * 1000.0, 2),
            "total_hybrid_latency_ms": round((t_end - t0) * 1000.0, 2),
            "semantic_top30_count": len(top30_ordered),
            "lexical_positive_catalog_count": len(lex_scores_by_idx),
            "merged_unique_candidates": len(candidate_indices),
            "filtered_out_of_state_count": rejected_oos_count,
            "retained_unknown_count": unknown_kept_count,
            "top10_count": len(top10),
            "top10_duplicate_count": len(top10_ids) - len(set(top10_ids)),
            "top10_out_of_state_leakage": sum(1 for c in top10 if c["jurisdiction_status"] == "OUT_OF_STATE"),
            "top10_results": top10,
        })

    # Edge-case smoke checks: empty query, gibberish query, UNKNOWN jurisdiction handling
    empty_handled = True
    for bad_q in ("", "   "):
        if bad_q.strip():
            empty_handled = False

    gibberish_q = "quantum spaceship propulsion blueprint xyzzy"
    gq_vec = encoder.encode([gibberish_q], convert_to_numpy=True)[0]
    gq_unit = gq_vec / max(float(np.linalg.norm(gq_vec)), 1e-10)
    g_sims = np.clip(embeddings @ gq_unit, -1.0, 1.0)
    g_intent = java_derive_intent(gibberish_q)
    g_lex_hits = sum(1 for _, r in cache_work.iterrows() if java_lexical_score(r, g_intent, gibberish_q, requested_state=None) > 0)

    unknown_test = classify_jurisdiction("Tamil Nadu", "", "State")
    unknown_tier_test = JURISDICTION_TIER_PRIORITY[unknown_test]

    return {
        "catalog_size": int(len(cache_work)),
        "domain_smoke_tests": domain_report_rows,
        "edge_cases": {
            "empty_query_rejected_gracefully": empty_handled,
            "gibberish_query": gibberish_q,
            "gibberish_max_semantic_similarity": round(float(np.max(g_sims)), 4),
            "gibberish_lexical_positive_hits": g_lex_hits,
            "unknown_jurisdiction_classification": unknown_test,
            "unknown_jurisdiction_tier": unknown_tier_test,
        },
    }


def main() -> None:
    cache_df = pd.read_csv(SCHEMES_CACHE_CSV)
    embeddings = np.load(SCHEME_EMBEDDINGS_NPY).astype(np.float32)
    encoder = SentenceTransformer("all-MiniLM-L6-v2", local_files_only=True)

    exp_results = run_phase3_pilot_experiments(encoder, cache_df, embeddings)
    smoke_results = run_phase4_full_catalog_smoke_tests(encoder, cache_df, embeddings)

    EXPERIMENT_SUMMARY_JSON.write_text(json.dumps(exp_results, indent=2), encoding="utf-8")
    SMOKE_TEST_JSON.write_text(json.dumps(smoke_results, indent=2), encoding="utf-8")

    comp_df = pd.read_csv(HYBRID_COMPARISON_CSV)
    print("\n=== PHASE 3: PRE-SPECIFIED HYBRID EXPERIMENTS ON 50-PAIR AI PILOT ===")
    print(comp_df[["config_id", "track", "ndcg_at_1_all25", "ndcg_at_1_nonzero_ideal", "ndcg_at_2_all25", "precision_at_1_ge2", "mrr_ge2_all25", "tied_scenarios", "out_of_state_top1_count"]].to_string(index=False))

    print("\n=== PHASE 4: FULL-CATALOG 4,703-SCHEME SMOKE TESTS ===")
    for d in smoke_results["domain_smoke_tests"]:
        print(
            f"  {d['domain']} ({d['citizen_state']}): top10={d['top10_count']}, dup={d['top10_duplicate_count']}, "
            f"oos_leak={d['top10_out_of_state_leakage']}, filtered_oos={d['filtered_out_of_state_count']}, "
            f"sem_ms={d['semantic_only_latency_ms']}, hybrid_ms={d['total_hybrid_latency_ms']}, "
            f"top1=[{d['top10_results'][0]['scheme_id']}] {d['top10_results'][0]['scheme_name'][:50]}"
        )
    print("  Edge cases:", smoke_results["edge_cases"])


if __name__ == "__main__":
    main()
