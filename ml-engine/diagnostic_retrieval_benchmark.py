"""
Multi-Domain Diagnostic Retrieval Benchmark (Task 6)
Compares 4 retrieval architectures across 10 challenging multi-domain queries
(Education, Agriculture, Healthcare, Employment, Disability, Women Welfare, Pension, Business):
  1. Baseline Lexical (pre-fix SchemeRecommendationService)
  2. Baseline Semantic (all-MiniLM-L6-v2 global accessible Top-100)
  3. Baseline Hybrid (pre-fix buildComparator(true) without sub-intent filtering)
  4. Improved Fine-Grained Intent-Aware Hybrid Retrieval (post-fix architecture)

Label Provenance: DIAGNOSTIC_CURATED_GOLD (verified directly against scheme descriptions in schemes_cache.csv;
NOT represented as an independent full-catalog human benchmark).
"""

import json
import math
from pathlib import Path
import re
import sys
import time
from typing import Any, Dict, List, Optional, Set, Tuple

import numpy as np
import pandas as pd

ML_ENGINE_DIR = Path(__file__).resolve().parent
if str(ML_ENGINE_DIR) not in sys.path:
    sys.path.insert(0, str(ML_ENGINE_DIR))

from service.retriever import SemanticRetriever  # noqa: E402


NORTH_EAST_STATES = {
    "arunachal pradesh", "assam", "manipur", "meghalaya", "mizoram", "nagaland", "sikkim", "tripura"
}

INDIAN_STATES = [
    "andaman and nicobar islands", "andhra pradesh", "arunachal pradesh", "assam", "bihar",
    "chandigarh", "chhattisgarh", "dadra nagar haveli and daman diu", "delhi", "goa",
    "gujarat", "haryana", "himachal pradesh", "jammu and kashmir", "jharkhand", "karnataka",
    "kerala", "ladakh", "lakshadweep", "madhya pradesh", "maharashtra", "manipur",
    "meghalaya", "mizoram", "nagaland", "odisha", "puducherry", "punjab", "rajasthan",
    "sikkim", "tamil nadu", "telangana", "tripura", "uttar pradesh", "uttarakhand", "west bengal"
]

BASE_STOP = {
    "for", "in", "the", "a", "an", "and", "or", "to", "of", "my", "i", "am", "looking",
    "need", "want", "help", "with", "please", "me", "is", "are", "by", "at", "on", "from",
    "seeking", "needing", "into", "under", "about", "only", "less", "than", "above", "below",
    "per", "who", "whose", "their", "show", "given", "give", "pursue", "countries", "country"
}
BASE_GEN = {
    "support", "benefit", "benefits", "scheme", "schemes", "subsidy", "assistance", "aid",
    "government", "financial", "welfare", "service", "services", "program", "programme",
    "yojana", "mission"
}

OVERSEAS_TERMS = [
    "overseas", "study abroad", "abroad", "foreign universities", "foreign university",
    "foreign institute", "foreign institution", "foreign institutions", "foreign countries",
    "foreign country", "foreign study", "foreign studies", "videsh"
]
INBOUND_FOREIGN_PHRASES = [
    "for foreign nationals", "foreign national seeking admission in india",
    "international students to study in india", "study in india programme",
    "foreign nationals for undertaking research"
]
DOMESTIC_INDIA_PHRASES = [
    "for studying in india", "studying in india", "anywhere in india",
    "institutions in india", "universities in india", "recognized institutions in india",
    "central government institution like iit", "central government institutions like iit"
]
SERVING_OFFICER_PHRASES = [
    "domestic funding of foreign training", "in service officers", "serving officers",
    "civil services", "all india services", "faculty members of aicte",
    "regular faculty", "college teachers vice chancellors"
]
SCHOOL_PRE_MATRIC_PHRASES = [
    "pre matric", "pre-matric", "class viii", "class ix", "class x", "class 10",
    "upto 12th", "up to 12th", "classes 6th to 12th", "higher secondary education in the best schools",
    "three year diploma polytechnic", "three-year diploma"
]
OVERSEAS_EXCLUSION_NEGATIONS = [
    "studying abroad are not eligible", "study abroad are not eligible",
    "students studying abroad are not", "abroad are not eligible",
    "not eligible for studying abroad", "not eligible for overseas"
]


def strip_false_overseas_markers(txt: str) -> str:
    return txt.replace("indian overseas bank", "bank_name").replace("overseas bank", "bank_name")


def norm(val: Any) -> str:
    if val is None or (isinstance(val, float) and math.isnan(val)):
        return ""
    return re.sub(r"\s+", " ", re.sub(r"[^a-z0-9\s]", " ", str(val).lower().replace("&", " "))).strip()


def has_word(padded_text: str, term: str) -> bool:
    t = norm(term)
    if not padded_text or not t:
        return False
    if f" {t} " in padded_text:
        return True
    if " " not in t and len(t) >= 4:
        if f" {t}s " in padded_text:
            return True
        if t.endswith("s") and len(t) >= 5 and f" {t[:-1]} " in padded_text:
            return True
    return False


def has_any(padded_text: str, terms: List[str]) -> bool:
    return any(has_word(padded_text, t) for t in terms)


def requested_state(query: str) -> Optional[str]:
    nq = f" {norm(query)} "
    for st in INDIAN_STATES:
        if f" {st} " in nq:
            return st
    return None


def classify_jur(req_state: Optional[str], s_state: str, s_level: str) -> Tuple[str, int, int]:
    ss = norm(s_state)
    sl = norm(s_level)
    if ss in ("all india", "central") or (sl == "central" and ss in ("", "unknown", "none", "null", "na")):
        return ("CENTRAL_ALL_INDIA", 0, 1)
    if ss in ("", "unknown", "none", "null", "na"):
        return ("UNKNOWN", 1, 2)
    if not req_state:
        return ("UNKNOWN", 1, 2)
    if ss == req_state:
        return ("IN_STATE_MATCH", 0, 0)
    return ("OUT_OF_STATE", 2, 3)


def derive_fine_intent(query: str) -> Dict[str, Any]:
    nq = f" {norm(query)} "
    has_edu = has_any(nq, ["student", "education", "school", "college", "scholarship", "university", "higher education"])
    has_overseas = has_any(nq, ["overseas", "abroad", "foreign", "foreign countries", "study abroad"])
    has_loan = has_any(nq, ["loan", "loans", "bank loan", "education loan", "interest subsidy", "mudra"])
    has_schol = has_any(nq, ["scholarship", "scholarships", "fellowship", "freeship"])
    has_farmer = has_any(nq, ["farmer", "farm", "crop", "agriculture", "paddy"])
    has_ins = has_any(nq, ["crop insurance", "pmfby", "fasal bima", "crop loss", "crop damage", "rain"])
    has_equip = has_any(nq, ["tractor", "machinery", "equipment", "implements", "power tiller"])
    has_dis = has_any(nq, ["disability", "disabled", "differently abled"])
    has_pen = has_any(nq, ["pension", "old age pension", "disability pension"])
    has_sen = has_any(nq, ["senior citizen", "elderly", "old age"])
    has_mat = has_any(nq, ["maternity", "pregnant", "pregnancy", "delivery"])
    has_hlth = has_any(nq, ["health", "healthcare", "hospital", "medical", "health insurance"])
    has_biz = has_any(nq, ["business", "entrepreneur", "startup", "msme"])
    has_emp = has_any(nq, ["employment", "job", "skill", "training", "apprenticeship", "unemployed"])
    has_widow = has_any(nq, ["widow", "remarriage", "women", "woman"])

    sub = "GENERAL"
    btype = "GENERAL"
    cat = "GENERAL"
    benefit = "GENERAL_SUPPORT"
    if has_edu and has_overseas:
        cat, sub, btype, benefit = "Education", ("EDUCATION_LOAN" if has_loan and not has_schol else "OVERSEAS_EDUCATION"), "STUDENT", ("EDUCATION_LOAN" if has_loan and not has_schol else "SCHOLARSHIP")
    elif has_edu and has_loan and not has_schol and not has_biz:
        cat, sub, btype, benefit = "Education", "EDUCATION_LOAN", "STUDENT", "EDUCATION_LOAN"
    elif has_edu:
        cat, sub, btype, benefit = "Education", "DOMESTIC_EDUCATION", "STUDENT", ("SCHOLARSHIP" if has_schol else "GENERAL_SUPPORT")
    elif has_farmer and has_equip:
        cat, sub, btype, benefit = "Agriculture", "AGRI_EQUIPMENT_SUBSIDY", "FARMER", "SUBSIDY"
    elif has_farmer:
        cat, sub, btype, benefit = "Agriculture", ("CROP_INSURANCE" if has_ins else "AGRI_SUPPORT"), "FARMER", ("SUBSIDY" if has_ins else "GENERAL_SUPPORT")
    elif has_dis and (has_pen or not has_sen):
        cat, sub, btype, benefit = "Social Welfare", ("DISABILITY_PENSION" if has_pen else "DISABILITY_SUPPORT"), "GENERAL", ("PENSION" if has_pen else "FINANCIAL_ASSISTANCE")
    elif has_sen or has_pen:
        cat, sub, btype, benefit = "Social Welfare", "OLD_AGE_PENSION", "SENIOR_CITIZEN", "PENSION"
    elif has_mat:
        cat, sub, btype, benefit = "Women and Child", "MATERNITY_ASSISTANCE", "WOMAN", "FINANCIAL_ASSISTANCE"
    elif has_biz or (has_loan and not has_emp):
        cat, sub, btype, benefit = "Business & Entrepreneurship", "BUSINESS_LOAN", "GENERAL", "FINANCIAL_ASSISTANCE"
    elif has_emp:
        cat, sub, btype, benefit = "Skills & Employment", "EMPLOYMENT_TRAINING", "GENERAL", "SKILL_TRAINING"
    elif has_widow:
        cat, sub, btype, benefit = "Women and Child", "WOMEN_WELFARE", "WOMAN", "FINANCIAL_ASSISTANCE"
    elif has_hlth:
        cat, sub, btype, benefit = "Healthcare", "HEALTH_INSURANCE", "GENERAL", "HEALTHCARE_SUPPORT"

    return {"category": cat, "subIntent": sub, "beneficiaryType": btype, "benefitType": benefit}


# Diagnostic suite spanning 8 domains with curated relevance sets verified against schemes_cache.csv
# Positive IDs are curated primary accessible gold targets; constraint_bad_fn detects clear constraint violations.
DIAGNOSTIC_QUERIES: List[Dict[str, Any]] = [
    {
        "id": "EDU_OVERSEAS_TN",
        "domain": "Education",
        "query": "I am a student from Tamil Nadu. I want to pursue higher education in foreign countries, show me the schemes or scholarships given by the government.",
        "gold_relevant_ids": {2850, 2851, 2852, 1031, 3959, 3003, 3011},
        "high_grade_ids": {2850, 2851, 2852},
        "constraint_violation": lambda r, txt: (not has_any(strip_false_overseas_markers(txt), OVERSEAS_TERMS)) or has_any(txt, INBOUND_FOREIGN_PHRASES + SERVING_OFFICER_PHRASES + OVERSEAS_EXCLUSION_NEGATIONS),
    },
    {
        "id": "EDU_LOAN_TN",
        "domain": "Education",
        "query": "I am a student in Tamil Nadu looking for an education loan or interest subsidy for higher studies.",
        "gold_relevant_ids": {491, 1031, 1123, 1125, 1127, 3011, 3959},
        "high_grade_ids": {491, 1031, 1123, 1125, 1127},
        "constraint_violation": lambda r, txt: not has_any(txt, ["loan", "interest subsidy", "credit"]),
    },
    {
        "id": "AGRI_CROP_INS_TN",
        "domain": "Agriculture",
        "query": "Heavy rain damaged my paddy crop in Tamil Nadu and I need crop insurance relief.",
        "gold_relevant_ids": {3228, 4699},
        "high_grade_ids": {3228, 4699},
        "constraint_violation": lambda r, txt: has_any(txt, ["tractor", "power tiller"]) and not has_any(txt, ["crop insurance", "pmfby", "fasal bima"]),
    },
    {
        "id": "AGRI_TRACTOR_TN",
        "domain": "Agriculture",
        "query": "I am a farmer in Tamil Nadu looking for tractor and agricultural equipment subsidy.",
        "gold_relevant_ids": {3334, 3336},
        "high_grade_ids": {3334, 3336},
        "constraint_violation": lambda r, txt: not has_any(txt, ["tractor", "machinery", "equipment", "implements", "power tiller"]),
    },
    {
        "id": "HEALTH_MATERNITY_TN",
        "domain": "Healthcare",
        "query": "Pregnant woman in Tamil Nadu seeking maternity financial assistance for delivery care.",
        "gold_relevant_ids": {1008, 2044, 2046, 3246},
        "high_grade_ids": {2044, 2046, 3246},
        "constraint_violation": lambda r, txt: not has_any(txt, ["maternity", "pregnant", "janani", "matru"]),
    },
    {
        "id": "HEALTH_INSURANCE_TN",
        "domain": "Healthcare",
        "query": "Low income family in Tamil Nadu seeking cashless hospital health insurance coverage.",
        "gold_relevant_ids": {490, 716, 717, 2911, 4694},
        "high_grade_ids": {490, 716, 717, 4694},
        "constraint_violation": lambda r, txt: has_any(txt, ["maternity", "pregnant"]) and not has_any(txt, ["health insurance", "hospitalization", "cashless"]),
    },
    {
        "id": "DISABILITY_PENSION_TN",
        "domain": "Disability",
        "query": "I am a differently abled citizen in Tamil Nadu looking for disability pension.",
        "gold_relevant_ids": {912, 943, 1851, 1854, 4701, 4702},
        "high_grade_ids": {912, 943, 1851, 1854, 4701, 4702},
        "constraint_violation": lambda r, txt: not has_any(txt, ["disability", "differently abled", "disabled"]),
    },
    {
        "id": "OLD_AGE_PENSION_TN",
        "domain": "Pension",
        "query": "I am a 65 year old senior citizen in Tamil Nadu looking for old age pension.",
        "gold_relevant_ids": {1862, 2939, 2958, 4700},
        "high_grade_ids": {1862, 2939, 2958, 4700},
        "constraint_violation": lambda r, txt: has_any(txt, ["disability pension", "differently abled pension"]) and not has_any(txt, ["old age", "senior citizen"]),
    },
    {
        "id": "SKILL_TRAINING_TN",
        "domain": "Employment",
        "query": "Unemployed youth in Tamil Nadu looking for skill training and apprenticeship job placement.",
        "gold_relevant_ids": {887, 1022, 2552, 2785, 2861, 3126},
        "high_grade_ids": {887, 2552, 2785, 2861, 3126},
        "constraint_violation": lambda r, txt: not has_any(txt, ["skill", "training", "apprenticeship", "employment"]),
    },
    {
        "id": "BUSINESS_LOAN_TN",
        "domain": "Business",
        "query": "Small entrepreneur in Tamil Nadu needing a business loan to start a micro enterprise.",
        "gold_relevant_ids": {285, 2828, 3271},
        "high_grade_ids": {285, 3271},
        "constraint_violation": lambda r, txt: not has_any(txt, ["loan", "credit", "mudra", "enterprise", "business", "subsidy"]),
    },
    {
        "id": "WOMEN_WIDOW_TN",
        "domain": "Women Welfare",
        "query": "Poor widow in Tamil Nadu seeking widow pension or widow daughter marriage assistance.",
        "gold_relevant_ids": {913, 1054, 1055, 1105},
        "high_grade_ids": {913, 1054, 1055, 1105},
        "constraint_violation": lambda r, txt: not has_any(txt, ["widow", "women"]),
    },
]


def eval_metrics(
    ranked_ids: List[int],
    gold: Set[int],
    high_grade: Set[int],
    req_state: Optional[str],
    row_by_id: Dict[int, Dict[str, Any]],
    txt_by_id: Dict[int, str],
    viol_fn,
) -> Dict[str, float]:
    top5 = ranked_ids[:5]
    denom_p = max(1, len(top5)) if top5 else 1
    p5 = sum(1 for sid in top5 if sid in gold) / float(denom_p) if top5 else 0.0
    r5 = sum(1 for sid in top5 if sid in gold) / float(min(5, len(gold))) if gold else 0.0

    # Graded nDCG@5 (high_grade=2, gold=1, else=0)
    gains = []
    for sid in top5:
        if sid in high_grade:
            gains.append(2.0)
        elif sid in gold:
            gains.append(1.0)
        else:
            gains.append(0.0)
    dcg = sum(((2.0 ** g - 1.0) / math.log2(i + 2)) for i, g in enumerate(gains))
    ideal_gains = sorted(([2.0] * len(high_grade) + [1.0] * max(0, len(gold) - len(high_grade))), reverse=True)[:5]
    idcg = sum(((2.0 ** g - 1.0) / math.log2(i + 2)) for i, g in enumerate(ideal_gains))
    ndcg5 = (dcg / idcg) if idcg > 0 else 0.0

    mrr = 0.0
    for i, sid in enumerate(top5, 1):
        if sid in gold:
            mrr = 1.0 / float(i)
            break

    c_viol = sum(1 for sid in top5 if viol_fn(row_by_id[sid], txt_by_id[sid])) / float(len(top5)) if top5 else 0.0
    j_viol = 0.0
    if top5 and req_state:
        bad_j = 0
        for sid in top5:
            row = row_by_id[sid]
            txt = txt_by_id[sid]
            jur = classify_jur(req_state, row["scheme_state"], row["scheme_level"])[0]
            ner = req_state not in NORTH_EAST_STATES and has_any(txt, ["north eastern region", "students of n e r", "states of north eastern"])
            if jur == "OUT_OF_STATE" or ner:
                bad_j += 1
        j_viol = bad_j / float(len(top5))

    return {
        "precisionAt5": p5,
        "recallAt5": r5,
        "ndcgAt5": ndcg5,
        "mrr": mrr,
        "constraintViolationRate": c_viol,
        "jurisdictionViolationRate": j_viol,
        "returnedCount": float(len(top5)),
    }


def main() -> None:
    df = pd.read_csv(ML_ENGINE_DIR / "data" / "schemes_cache.csv")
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

    ret = SemanticRetriever()

    systems = {
        "1_Baseline_Lexical": [],
        "2_Baseline_Semantic_GlobalAcc": [],
        "3_Baseline_Hybrid_PreFix": [],
        "4_Improved_FineGrained_Hybrid": [],
    }
    per_query_rows: List[Dict[str, Any]] = []

    for case in DIAGNOSTIC_QUERIES:
        q = case["query"]
        req_state = requested_state(q)
        intent = derive_fine_intent(q)
        nq_toks = [t for t in norm(q).split() if len(t) >= 3 and t not in BASE_STOP and t not in BASE_GEN]
        padded_q = f" {norm(q)} "

        # Accessible pool
        acc_ids = [sid for sid, row in row_by_id.items() if classify_jur(req_state, row["scheme_state"], row["scheme_level"])[0] != "OUT_OF_STATE"]
        tier0_ids = [sid for sid in acc_ids if classify_jur(req_state, row_by_id[sid]["scheme_state"], row_by_id[sid]["scheme_level"])[1] == 0]

        # 1 & 3 baseline scoring
        t1 = time.perf_counter()
        lex_scores: Dict[int, int] = {}
        for sid in acc_ids:
            row = row_by_id[sid]
            txt = txt_by_id[sid]
            sname = f" {norm(row['scheme_name'])} "
            if intent["beneficiaryType"] == "STUDENT" and has_any(txt, ["farmer", "agriculture", "crop"]) and not has_any(txt, ["student", "scholarship", "education"]):
                continue
            qname = sum(1 for t in set(nq_toks) if has_word(sname, t))
            cat_m = norm(intent["category"]) in norm(row["scheme_category"])
            det_m = sum(1 for t in set(nq_toks) if has_word(txt, t))
            if not (cat_m or qname > 0 or det_m >= 2):
                continue
            sc = (90 if cat_m else 0) + qname * 100 + det_m * 6
            if norm(row["scheme_name"]) == "national scholarship scheme" and intent["beneficiaryType"] == "STUDENT":
                sc += 500
            if norm(row["scheme_state"]) == req_state:
                sc += 150
            elif norm(row["scheme_state"]) == "all india":
                sc += 20
            lex_scores[sid] = sc
        lex_ranked = sorted(lex_scores.keys(), key=lambda s: (-lex_scores[s], s))[:5]
        lat_lex = (time.perf_counter() - t1) * 1000.0

        # 2. Baseline Semantic (top-100 over tier0)
        t2 = time.perf_counter()
        sem_raw = ret.retrieve(q, top_k=100, allowed_scheme_ids=tier0_ids)
        sem_map = dict(sem_raw)
        sem_ranked = [sid for sid, _ in sem_raw[:5]]
        lat_sem = (time.perf_counter() - t2) * 1000.0

        # 3. Baseline Hybrid (pre-fix buildComparator: semantic first among acc)
        t3 = time.perf_counter()
        hyb_pre = [sid for sid in lex_scores.keys() if sem_map.get(sid, 0.0) >= 0.30]
        hyb_pre_ranked = sorted(hyb_pre, key=lambda s: (-sem_map[s], -lex_scores[s], s))[:5]
        lat_pre = lat_lex + lat_sem + (time.perf_counter() - t3) * 1000.0

        # 4. Improved Fine-Grained Intent-Aware Hybrid
        t4 = time.perf_counter()
        sub = intent["subIntent"]
        filtered_tier0 = []
        for sid in tier0_ids:
            txt = txt_by_id[sid]
            if req_state and req_state not in NORTH_EAST_STATES and has_any(txt, ["north eastern region", "students of n e r", "states of north eastern"]):
                continue
            if sub == "OVERSEAS_EDUCATION":
                clean_ov = strip_false_overseas_markers(txt)
                if has_any(txt, INBOUND_FOREIGN_PHRASES + SERVING_OFFICER_PHRASES + OVERSEAS_EXCLUSION_NEGATIONS):
                    continue
                if not has_any(clean_ov, OVERSEAS_TERMS) and has_any(txt, DOMESTIC_INDIA_PHRASES + SCHOOL_PRE_MATRIC_PHRASES):
                    continue
            elif sub == "AGRI_EQUIPMENT_SUBSIDY":
                if has_any(txt, ["crop insurance", "fasal bima", "pmfby"]) and not has_any(txt, ["tractor", "machinery", "equipment", "implements", "power tiller"]):
                    continue
            elif sub == "CROP_INSURANCE":
                if has_any(txt, ["tractor", "power tiller", "farm machinery"]) and not has_any(txt, ["crop insurance", "pmfby", "fasal bima"]):
                    continue
            elif sub == "DISABILITY_PENSION":
                if has_any(txt, ["old age pension", "60 years and above"]) and not has_any(txt, ["disability", "differently abled"]):
                    continue
            elif sub == "OLD_AGE_PENSION":
                if has_any(txt, ["disability pension", "differently abled"]) and not has_any(txt, ["old age", "senior citizen"]):
                    continue
            elif sub == "HEALTH_INSURANCE":
                if has_any(txt, ["maternity", "pregnant", "lactating"]) and not has_any(txt, ["health insurance", "hospitalization", "cashless"]):
                    continue
            filtered_tier0.append(sid)

        sem_fine = dict(ret.retrieve(q, top_k=100, allowed_scheme_ids=filtered_tier0))
        strict_subs = {"OVERSEAS_EDUCATION", "EDUCATION_LOAN", "AGRI_EQUIPMENT_SUBSIDY", "CROP_INSURANCE", "DISABILITY_PENSION", "MATERNITY_ASSISTANCE"}
        strict = sub in strict_subs
        scored_new = []
        for sid in filtered_tier0:
            sim = sem_fine.get(sid)
            if sim is None or sim < 0.30:
                continue
            txt = txt_by_id[sid]
            sname = f" {norm(row_by_id[sid]['scheme_name'])} "
            align = 0.35
            if sub == "OVERSEAS_EDUCATION":
                clean_ov = strip_false_overseas_markers(txt)
                if not has_any(clean_ov, OVERSEAS_TERMS) or has_any(txt, OVERSEAS_EXCLUSION_NEGATIONS):
                    align = 0.0
                elif has_any(sname, ["interest subsidy", "educational loan", "education loan", "loan based", "loan for foreign"]) or has_any(txt, ["interest subsidy on educational loan", "overseas education loans"]):
                    align = 0.78
                elif has_any(sname, ["visiting doctoral"]) or has_any(txt, ["registered for a full time ph d degree in any of the recognized institutions universities in india"]):
                    align = 0.55
                else:
                    align = 1.0
            elif sub == "EDUCATION_LOAN":
                align = 1.0 if has_any(txt, ["education loan", "educational loan", "interest subsidy"]) else 0.0
            elif sub == "AGRI_EQUIPMENT_SUBSIDY":
                align = 1.0 if has_any(txt, ["tractor", "machinery", "equipment", "implements", "power tiller"]) else 0.0
            elif sub == "CROP_INSURANCE":
                align = 1.0 if has_any(txt, ["crop insurance", "pmfby", "fasal bima", "crop loss"]) else 0.0
            elif sub == "DISABILITY_PENSION":
                align = 1.0 if (has_any(txt, ["disability", "differently abled"]) and has_any(txt, ["pension", "maintenance allowance"])) else (0.65 if has_any(txt, ["disability", "differently abled"]) else 0.0)
            elif sub == "OLD_AGE_PENSION":
                align = 1.0 if has_any(txt, ["old age", "senior citizen", "elderly"]) else 0.25
            elif sub == "MATERNITY_ASSISTANCE":
                align = 1.0 if has_any(txt, ["maternity", "pregnant", "janani", "matru"]) else 0.0
            elif sub == "EMPLOYMENT_TRAINING":
                align = 0.95 if has_any(txt, ["skill", "training", "apprenticeship", "employment"]) else 0.25
            elif sub == "BUSINESS_LOAN":
                align = 0.95 if has_any(txt, ["loan", "credit", "mudra", "enterprise", "business"]) else 0.25
            elif sub == "WOMEN_WELFARE":
                align = 0.95 if has_any(txt, ["widow", "women"]) else 0.25

            if strict and align < 0.45:
                continue
            qname = sum(1 for t in set(nq_toks) if has_word(sname, t))
            lex_new = (80 if norm(intent["category"]) in norm(row_by_id[sid]["scheme_category"]) else 0) + qname * 90
            norm_lex = min(1.0, lex_new / 450.0)
            comp = (0.45 * sim + 0.40 * align + 0.15 * norm_lex) if strict else (0.75 * sim + 0.25 * norm_lex)
            scored_new.append((comp, align, sim, sid))
        scored_new.sort(key=lambda x: (-x[0], -x[1], -x[2], x[3]))
        new_ranked = [x[3] for x in scored_new[:5]]
        lat_new = (time.perf_counter() - t4) * 1000.0

        for sys_name, ranked_ids, lat_ms in [
            ("1_Baseline_Lexical", lex_ranked, lat_lex),
            ("2_Baseline_Semantic_GlobalAcc", sem_ranked, lat_sem),
            ("3_Baseline_Hybrid_PreFix", hyb_pre_ranked, lat_pre),
            ("4_Improved_FineGrained_Hybrid", new_ranked, lat_new),
        ]:
            m = eval_metrics(ranked_ids, case["gold_relevant_ids"], case["high_grade_ids"], req_state, row_by_id, txt_by_id, case["constraint_violation"])
            m["latencyMs"] = lat_ms
            systems[sys_name].append(m)
            per_query_rows.append({
                "queryId": case["id"],
                "domain": case["domain"],
                "system": sys_name,
                **m,
                "top5Ids": ranked_ids,
                "top5Names": [row_by_id[s]["scheme_name"] for s in ranked_ids],
            })

    summary = {}
    for sys_name, rows in systems.items():
        summary[sys_name] = {
            "queries": len(rows),
            "meanPrecisionAt5": round(float(np.mean([r["precisionAt5"] for r in rows])), 4),
            "meanRecallAt5": round(float(np.mean([r["recallAt5"] for r in rows])), 4),
            "meanNdcgAt5": round(float(np.mean([r["ndcgAt5"] for r in rows])), 4),
            "meanMrr": round(float(np.mean([r["mrr"] for r in rows])), 4),
            "meanConstraintViolationRate": round(float(np.mean([r["constraintViolationRate"] for r in rows])), 4),
            "meanJurisdictionViolationRate": round(float(np.mean([r["jurisdictionViolationRate"] for r in rows])), 4),
            "meanLatencyMs": round(float(np.mean([r["latencyMs"] for r in rows])), 2),
        }

    out = {
        "labelProvenance": "DIAGNOSTIC_CURATED_GOLD (audited against schemes_cache.csv; separate from human 500-pair ground truth)",
        "catalogCount": len(row_by_id),
        "summary": summary,
        "perQuery": per_query_rows,
    }
    report_path = ML_ENGINE_DIR / "reports" / "diagnostic_retrieval_benchmark.json"
    report_path.write_text(json.dumps(out, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
