"""
Unseen Multi-Domain Diagnostic Evaluation for Catalog V3 + Direction-Aware Hybrid Retrieval (Tasks 5 & 6).
Preserves ml-engine/reports/diagnostic_retrieval_benchmark.json untouched and evaluates separately
against ml-engine/data/v3/schemes_cache_v3.csv on unseen queries plus the original Tamil Nadu overseas prompt.

Label Provenance: DIAGNOSTIC_CURATED_GOLD (audited against V3 scheme descriptions; NOT human 500-pair ground truth).
"""

import json
import math
from pathlib import Path
import re
import sys
import time
from typing import Any, Dict, List, Optional, Set

import numpy as np
import pandas as pd

ML_ENGINE_DIR = Path(__file__).resolve().parent
if str(ML_ENGINE_DIR) not in sys.path:
    sys.path.insert(0, str(ML_ENGINE_DIR))

from diagnostic_retrieval_benchmark import (  # noqa: E402
    BASE_GEN,
    BASE_STOP,
    DOMESTIC_INDIA_PHRASES,
    INBOUND_FOREIGN_PHRASES,
    NORTH_EAST_STATES,
    OVERSEAS_EXCLUSION_NEGATIONS,
    OVERSEAS_TERMS,
    SCHOOL_PRE_MATRIC_PHRASES,
    SERVING_OFFICER_PHRASES,
    classify_jur,
    derive_fine_intent,
    eval_metrics,
    has_any,
    has_word,
    norm,
    requested_state,
    strip_false_overseas_markers,
)
from service.config import V3_SCHEME_EMBEDDINGS_PATH, V3_SCHEMES_CACHE_PATH  # noqa: E402
from service.retriever import SemanticRetriever  # noqa: E402

RETURN_TO_INDIA_PHRASES = [
    "return to india from abroad", "want to return to india", "return to india",
    "re entry fellowship", "re-entry fellowship", "indian nationals who are working overseas",
    "scientific research positions in india", "research positions in india",
    "from outside india to take up"
]
PROF_RESEARCH_PHRASES = [
    "hold a permanent position", "permanent position in any indian research",
    "permanent academic and research", "permanent scientific position",
    "postdoctoral researchers fresh phds", "brilliant indian scientists and engineers"
]
CONF_TRAVEL_PHRASES = [
    "reimbursement of 100 of the registration fee", "travel grant scheme for",
    "presenting research paper"
]

UNSEEN_AND_ORIGINAL_QUERIES: List[Dict[str, Any]] = [
    {
        "id": "ORIG_EDU_OVERSEAS_TN",
        "domain": "Education (Original)",
        "query": "I am a student from Tamil Nadu. I want to pursue higher education in foreign countries, show me the schemes or scholarships given by the government.",
        "gold_relevant_ids": {4704, 2850, 2851, 2852, 1031, 3959},
        "high_grade_ids": {4704, 2850, 2851, 2852},
        "constraint_violation": lambda r, txt: (
            not has_any(strip_false_overseas_markers(txt), OVERSEAS_TERMS)
            or has_any(txt, INBOUND_FOREIGN_PHRASES + SERVING_OFFICER_PHRASES + OVERSEAS_EXCLUSION_NEGATIONS + RETURN_TO_INDIA_PHRASES + PROF_RESEARCH_PHRASES + CONF_TRAVEL_PHRASES)
            or not bool(r.get("active", True))
        ),
    },
    {
        "id": "UNSEEN_EDU_OVERSEAS_SC_TN",
        "domain": "Education",
        "query": "I am a scheduled caste student from Tamil Nadu admitted abroad for a Masters degree and need an overseas scholarship.",
        "explicit_cat": "sc",
        "gold_relevant_ids": {4704, 2850},
        "high_grade_ids": {4704, 2850},
        "constraint_violation": lambda r, txt: (
            not has_any(strip_false_overseas_markers(txt), OVERSEAS_TERMS)
            or has_any(txt, RETURN_TO_INDIA_PHRASES + INBOUND_FOREIGN_PHRASES + PROF_RESEARCH_PHRASES)
            or ("st" in norm(r.get("caste_criteria", "")) and "sc" not in norm(r.get("caste_criteria", "")))
        ),
    },
    {
        "id": "UNSEEN_EDU_DOMESTIC_UG_TN",
        "domain": "Education",
        "query": "Girl student in Tamil Nadu who studied in government school seeking monthly undergraduate college scholarship in Tamil Nadu.",
        "gold_relevant_ids": {2531, 1472, 1473},
        "high_grade_ids": {2531},
        "constraint_violation": lambda r, txt: has_any(strip_false_overseas_markers(txt), ["overseas", "study abroad"]) or not has_any(txt, ["student", "scholarship", "education", "girl"]),
    },
    {
        "id": "UNSEEN_AGRI_DRYLAND_TN",
        "domain": "Agriculture",
        "query": "Dry land farmer in Tamil Nadu looking for sustainable dry land farming and cultivation development support.",
        "gold_relevant_ids": {4697, 4695, 4698},
        "high_grade_ids": {4697},
        "constraint_violation": lambda r, txt: not has_any(txt, ["farmer", "agriculture", "dry land", "dryland", "cultivation"]),
    },
    {
        "id": "UNSEEN_AGRI_WORKER_TN",
        "domain": "Agriculture",
        "query": "Agricultural labourer and marginal farmer in Tamil Nadu needing social security and farmer welfare protection.",
        "gold_relevant_ids": {4696, 4695, 4698},
        "high_grade_ids": {4696},
        "constraint_violation": lambda r, txt: not has_any(txt, ["farmer", "agricultural", "agriculture"]),
    },
    {
        "id": "UNSEEN_HEALTH_AUTISM_AI",
        "domain": "Healthcare",
        "query": "Parents looking for health insurance scheme specifically covering autism and cerebral palsy disabilities in India.",
        "gold_relevant_ids": {2911},
        "high_grade_ids": {2911},
        "constraint_violation": lambda r, txt: not has_any(txt, ["health", "insurance", "disability", "autism", "cerebral"]),
    },
    {
        "id": "UNSEEN_DISABILITY_MAINT_TN",
        "domain": "Disability",
        "query": "Parent of an intellectually disabled person in Tamil Nadu seeking monthly maintenance allowance.",
        "gold_relevant_ids": {4703, 2327, 4701},
        "high_grade_ids": {4703, 2327},
        "constraint_violation": lambda r, txt: not has_any(txt, ["disability", "differently abled", "intellectual", "intellectually disabled"]),
    },
    {
        "id": "UNSEEN_WOMEN_COIR_AI",
        "domain": "Women Welfare",
        "query": "Rural woman artisan seeking Mahila Coir skill upgradation and women self employment support.",
        "gold_relevant_ids": {792},
        "high_grade_ids": {792},
        "constraint_violation": lambda r, txt: not has_any(txt, ["women", "woman", "mahila", "coir", "skill"]),
    },
    {
        "id": "UNSEEN_PENSION_FARMER_TN",
        "domain": "Pension",
        "query": "Elderly farmer in Tamil Nadu seeking Uzhavar Padhukappu old age pension scheme.",
        "gold_relevant_ids": {2958, 4700, 1862},
        "high_grade_ids": {2958},
        "constraint_violation": lambda r, txt: has_any(txt, ["disability pension"]) and not has_any(txt, ["old age", "senior citizen"]),
    },
    {
        "id": "UNSEEN_IMPOSSIBLE_NO_MATCH",
        "domain": "Negative Control",
        "query": "I am a Tamil Nadu student looking for astronaut space flight pilot scholarship abroad.",
        "gold_relevant_ids": set(),
        "high_grade_ids": set(),
        "constraint_violation": lambda r, txt: not has_any(strip_false_overseas_markers(txt), OVERSEAS_TERMS),
    },
]


def canon_title(name: str, state: str) -> str:
    n = norm(name)
    st = norm(state)
    if st and n.endswith(" " + st):
        n = n[: -len(st)].strip()
    return n


def main() -> None:
    df = pd.read_csv(V3_SCHEMES_CACHE_PATH)
    row_by_id: Dict[int, Dict[str, Any]] = {}
    txt_by_id: Dict[int, str] = {}
    for _, r in df.iterrows():
        sid = int(r["scheme_id"])
        row_by_id[sid] = r.to_dict()
        merged = " ".join(
            str(r[c]) for c in ["scheme_name", "scheme_category", "keywords", "scheme_beneficiary_role", "benefits", "description", "eligibility"]
            if pd.notna(r[c])
        )
        txt_by_id[sid] = f" {norm(merged)} "

    ret = SemanticRetriever(schemes_cache_path=V3_SCHEMES_CACHE_PATH, embeddings_path=V3_SCHEME_EMBEDDINGS_PATH)

    systems = {"Baseline_PreFix_V3Pool": [], "Improved_V3_DirectionAware": []}
    per_query: List[Dict[str, Any]] = []

    for case in UNSEEN_AND_ORIGINAL_QUERIES:
        q = case["query"]
        req_state = requested_state(q)
        intent = derive_fine_intent(q)
        nq_toks = [t for t in norm(q).split() if len(t) >= 3 and t not in BASE_STOP and t not in BASE_GEN]

        # Active tier-0 only (excluding discontinued!)
        active_tier0 = []
        for sid, row in row_by_id.items():
            if not bool(row.get("active", True)) or str(row.get("status", "")).upper() == "DISCONTINUED":
                continue
            jur = classify_jur(req_state, row["scheme_state"], row["scheme_level"])
            if jur[1] == 0:
                active_tier0.append(sid)

        # Baseline Hybrid PreFix
        t_b = time.perf_counter()
        sem_b = dict(ret.retrieve(q, top_k=100, allowed_scheme_ids=active_tier0))
        base_ranked = [sid for sid, _ in sorted(sem_b.items(), key=lambda kv: (-kv[1], kv[0]))[:5]]
        lat_b = (time.perf_counter() - t_b) * 1000.0

        # Improved V3 Direction-Aware Hybrid
        t_v = time.perf_counter()
        sub = intent["subIntent"]
        explicit_cat = case.get("explicit_cat")
        filtered = []
        for sid in active_tier0:
            row = row_by_id[sid]
            txt = txt_by_id[sid]
            if req_state and req_state not in NORTH_EAST_STATES and has_any(txt, ["north eastern region", "students of n e r", "states of north eastern"]):
                continue
            if explicit_cat:
                caste_str = norm(row.get("caste_criteria", ""))
                if caste_str and not has_word(f" {caste_str} ", explicit_cat) and not has_word(f" {caste_str} ", "all"):
                    continue
            if sub == "OVERSEAS_EDUCATION":
                clean_ov = strip_false_overseas_markers(txt)
                if has_any(txt, INBOUND_FOREIGN_PHRASES + RETURN_TO_INDIA_PHRASES + PROF_RESEARCH_PHRASES + CONF_TRAVEL_PHRASES + SERVING_OFFICER_PHRASES + OVERSEAS_EXCLUSION_NEGATIONS):
                    continue
                if not has_any(clean_ov, OVERSEAS_TERMS) and has_any(txt, DOMESTIC_INDIA_PHRASES + SCHOOL_PRE_MATRIC_PHRASES):
                    continue
            elif sub == "DISABILITY_PENSION":
                if has_any(txt, ["old age pension", "60 years and above"]) and not has_any(txt, ["disability", "differently abled"]):
                    continue
            elif sub == "OLD_AGE_PENSION":
                if has_any(txt, ["disability pension", "differently abled"]) and not has_any(txt, ["old age", "senior citizen"]):
                    continue
            filtered.append(sid)

        sem_v = dict(ret.retrieve(q, top_k=100, allowed_scheme_ids=filtered))
        strict = sub in {"OVERSEAS_EDUCATION", "EDUCATION_LOAN", "AGRI_EQUIPMENT_SUBSIDY", "CROP_INSURANCE", "DISABILITY_PENSION", "MATERNITY_ASSISTANCE"}
        scored = []
        for sid in filtered:
            sim = sem_v.get(sid)
            if sim is None or sim < 0.30:
                continue
            row = row_by_id[sid]
            txt = txt_by_id[sid]
            sname = f" {norm(row['scheme_name'])} "
            align = 0.35
            if sub == "OVERSEAS_EDUCATION":
                clean_ov = strip_false_overseas_markers(txt)
                if not has_any(clean_ov, OVERSEAS_TERMS) or has_any(txt, OVERSEAS_EXCLUSION_NEGATIONS + RETURN_TO_INDIA_PHRASES):
                    align = 0.0
                elif has_any(sname, ["interest subsidy"]) or has_any(txt, ["interest subsidy on educational loan", "overseas education loans"]):
                    align = 0.78
                elif not has_any(sname, ["scholarship", "fellowship"]) and has_any(sname, ["education loan", "educational loan", "loan based", "study loan", "loan for foreign", "loans to"]):
                    align = 0.35
                elif has_any(sname, ["visiting doctoral"]) or has_any(txt, ["registered for a full time ph d degree in any of the recognized institutions universities in india"]):
                    align = 0.55
                else:
                    align = 1.0
            elif sub == "DISABILITY_PENSION":
                align = 1.0 if has_any(txt, ["disability", "differently abled", "intellectually disabled"]) else 0.0
            elif sub == "OLD_AGE_PENSION":
                align = 1.0 if has_any(txt, ["old age", "senior citizen", "elderly"]) else 0.25

            if strict and align < 0.45:
                continue
            qname = sum(1 for t in set(nq_toks) if has_word(sname, t))
            lex_sc = (80 if norm(intent["category"]) in norm(row["scheme_category"]) else 0) + qname * 90
            comp = (0.45 * sim + 0.40 * align + 0.15 * min(1.0, lex_sc / 450.0)) if strict else (0.75 * sim + 0.25 * min(1.0, lex_sc / 450.0))
            scored.append((comp, align, sim, sid))
        scored.sort(key=lambda x: (-x[0], -x[1], -x[2], x[3]))
        seen_titles = set()
        v3_ranked = []
        for _, _, _, sid in scored:
            ct = canon_title(row_by_id[sid]["scheme_name"], row_by_id[sid]["scheme_state"])
            if ct not in seen_titles:
                seen_titles.add(ct)
                v3_ranked.append(sid)
            if len(v3_ranked) == 5:
                break
        lat_v = (time.perf_counter() - t_v) * 1000.0

        for sname, ranked_ids, lat_ms in [("Baseline_PreFix_V3Pool", base_ranked, lat_b), ("Improved_V3_DirectionAware", v3_ranked, lat_v)]:
            m = eval_metrics(ranked_ids, case["gold_relevant_ids"], case["high_grade_ids"], req_state, row_by_id, txt_by_id, case["constraint_violation"])
            m["latencyMs"] = lat_ms
            if case["gold_relevant_ids"]:
                systems[sname].append(m)
            per_query.append({
                "queryId": case["id"],
                "domain": case["domain"],
                "system": sname,
                **m,
                "top5Ids": ranked_ids,
                "top5Names": [row_by_id[s]["scheme_name"] for s in ranked_ids],
            })

    summary = {}
    for sname, rows in systems.items():
        summary[sname] = {
            "queriesWithGold": len(rows),
            "meanPrecisionAt5": round(float(np.mean([r["precisionAt5"] for r in rows])), 4),
            "meanRecallAt5": round(float(np.mean([r["recallAt5"] for r in rows])), 4),
            "meanNdcgAt5": round(float(np.mean([r["ndcgAt5"] for r in rows])), 4),
            "meanMrr": round(float(np.mean([r["mrr"] for r in rows])), 4),
            "meanConstraintViolationRate": round(float(np.mean([r["constraintViolationRate"] for r in rows])), 4),
            "meanJurisdictionViolationRate": round(float(np.mean([r["jurisdictionViolationRate"] for r in rows])), 4),
            "meanLatencyMs": round(float(np.mean([r["latencyMs"] for r in rows])), 2),
        }

    out = {
        "catalogVersion": "catalog_v3.0.0",
        "labelProvenance": "DIAGNOSTIC_CURATED_GOLD (V3 unseen queries; separate from V2 500-pair human benchmark)",
        "summary": summary,
        "perQuery": per_query,
    }
    out_path = ML_ENGINE_DIR / "reports" / "diagnostic_v3_unseen_benchmark.json"
    out_path.write_text(json.dumps(out, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
