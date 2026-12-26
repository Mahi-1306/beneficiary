"""
Final Retrieval-Hardening Diagnostic Benchmark (V4 Pre-Freeze Evaluation on Catalog V3).
Evaluates:
  1. Individual vs institutional grants (verifying exclusion of ID=3537, 3341, 4538 for individual students)
  2. Unsupported / impossible requests (verifying NO_RELEVANT_MATCH with 0 false positives)
  3. Ambiguous / underspecified requests (verifying INSUFFICIENT_QUERY_INFO + clarification questions)
  4. Scholarships vs education loans (primary direct scholarships prioritized ahead of loan/interest-subsidy alternatives)
  5. Negated requirements ("not a loan", "without disability")
  6. Multiple simultaneous requirements
  7. Cross-domain queries
  8. Tamil and Hindi voice-normalized queries

Preserves V1, V2 500-pair benchmark, diagnostic_retrieval_benchmark.json, and diagnostic_v3_unseen_benchmark.json untouched.
Label Provenance: DIAGNOSTIC_HARDENING_AUDIT (pre-human-evaluation verification suite).
"""

import json
from pathlib import Path
import time
from typing import Any, Dict, List, Set

import numpy as np
import pandas as pd

ML_ENGINE_DIR = Path(__file__).resolve().parent
import sys
if str(ML_ENGINE_DIR) not in sys.path:
    sys.path.insert(0, str(ML_ENGINE_DIR))

from diagnostic_retrieval_benchmark import (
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
    has_any,
    has_word,
    norm,
    requested_state,
    strip_false_overseas_markers,
)
from diagnostic_v3_unseen_benchmark import (
    CONF_TRAVEL_PHRASES,
    PROF_RESEARCH_PHRASES,
    RETURN_TO_INDIA_PHRASES,
)
from service.config import V3_SCHEME_EMBEDDINGS_PATH, V3_SCHEMES_CACHE_PATH
from service.retriever import SemanticRetriever

GENERIC_BENEFIT_WORDS = {
    "scholarship", "scholarships", "fellowship", "fellowships", "grant", "grants",
    "loan", "loans", "subsidy", "subsidies", "pension", "pensions", "insurance",
    "training", "stipend", "freeship", "compensation", "reimbursement", "waiver",
    "allowance", "credit", "coaching", "money", "fund", "funding", "help",
    "yojana", "available", "eligible", "eligibility", "apply", "online", "details", "information"
}

CONVERSATIONAL_MODIFIERS = {
    "heavy", "severe", "damaged", "destroyed", "lost", "failed", "poor", "unable",
    "trying", "started", "starting", "continue", "continuing", "completing", "completed",
    "studied", "studying", "living", "residing", "belonging", "facing", "suffering",
    "having", "due", "since", "during", "because", "recently", "currently", "previously",
    "also", "very", "much", "more", "many", "free", "full", "half", "monthly",
    "annual", "yearly", "household", "family", "year", "years", "age", "old",
    "rupees", "lakh", "lakhs", "inr", "income", "low", "open", "available", "indian",
    "india", "state", "citizen", "person", "people", "resident", "residents",
    "apply", "online", "eligible", "eligibility", "details", "information", "please", "tell",
    "under", "get", "some", "any", "do", "does"
}

INSTITUTION_TITLE_MARKERS = [
    "for host institutions", "to voluntary organisations", "to voluntary organizations",
    "grant in aid to organisations", "grant in aid to organizations",
    "grants to cultural organizations", "grants to cultural organisations",
    "assistance to ngo", "assistance to voluntary organisations",
    "for universities colleges", "for educational institutions",
    "for colleges and universities", "institutional grant",
    "seminar grant in aid", "research study seminar", "for autonomous bodies"
]

INSTITUTION_APPLICANT_PHRASES = [
    "applicant must be a professional research", "applicant must be a professional",
    "applicant must be an institution", "applicant must be a research",
    "applicant must be a university", "applicant must be an organization",
    "applicant must be an organisation", "applicant must be a voluntary",
    "applicant must be a registered society", "applicant must be a registered ngo",
    "applicant should be a registered", "applicant organization", "applicant organisation",
    "applicant institution", "eligible institutions", "eligible organizations",
    "eligible organisations", "grants are provided to institutions",
    "grant in aid to institutions", "financial assistance to voluntary",
    "financial assistance to ngo", "registered under the societies registration act",
    "should be an official of the central government", "host institution must",
    "host institutions", "host indian institution", "indian host institution",
    "proposal should be submitted by the institution", "proposals invited from institutions"
]

OFFICIAL_APPLICANT_PHRASES = [
    "should be an official of the central government", "in service officers",
    "serving officers", "civil services", "all india services",
    "central government employee", "state government employee",
    "insured person under esic", "epf subscriber"
]

WELFARE_DOMAIN_ANCHOR_WORDS = {
    "student", "students", "education", "educational", "school", "college", "university", "universities",
    "ug", "pg", "phd", "doctoral", "masters", "bachelor", "diploma", "polytechnic", "higher", "study",
    "studies", "studying", "overseas", "abroad", "foreign", "international", "bank", "interest", "subvention",
    "farmer", "farmers", "farm", "farming", "crop", "crops", "agriculture", "agricultural", "cultivation",
    "paddy", "rain", "flood", "drought", "cyclone", "calamity", "weather", "soil", "seed", "seeds",
    "tractor", "machinery", "equipment", "implements", "harvester", "irrigation", "sprinkler",
    "health", "healthcare", "hospital", "hospitalization", "medical", "treatment", "surgery", "medicine",
    "disability", "disabled", "differently", "abled", "handicapped", "divyang",
    "senior", "elderly", "aged", "widow", "maternity", "pregnant", "pregnancy", "delivery", "lactating",
    "woman", "women", "female", "girl", "child",
    "business", "entrepreneur", "entrepreneurship", "startup", "enterprise", "msme", "employment",
    "job", "jobs", "unemployed", "skill", "apprenticeship", "vocational", "placement",
    "housing", "house", "home", "shelter", "lpg", "gas", "cylinder", "cooking"
}

V4_RETURN_OR_DIASPORA_PHRASES = RETURN_TO_INDIA_PHRASES + [
    "host indian institution", "host indian institutions", "indian host institution",
    "indian host institutions", "scientists of indian diaspora", "persons of indian origin",
    "overseas citizen of india", "non resident indian nri", "should not be a phd or post doctoral fellow"
]

V4_SERVING_OFFICER_PHRASES = SERVING_OFFICER_PHRASES + [
    "domestic funding of foreign training", "indian administrative service",
    "state civil service", "group a officers", "knowledge skills of government officers"
]


def infer_applicant_type(query: str, intent: Dict[str, Any]) -> str:
    nq = norm(query)
    if has_any(nq, [
        "we are a university", "we are an institution", "we are a college", "we are a school",
        "our university", "our college", "our school", "educational institution", "host institution",
        "college seeking", "university department", "institute seeking", "school seeking"
    ]):
        return "EDUCATIONAL_INSTITUTION"
    if has_any(nq, [
        "we are an ngo", "our ngo", "non governmental organization", "non profit organization",
        "voluntary organization", "voluntary organisation", "charitable trust", "registered society", "ngo seeking"
    ]):
        return "NGO_ORGANIZATION"
    if has_any(nq, ["our company", "msme unit", "business enterprise", "manufacturing unit", "company seeking"]):
        return "BUSINESS_ENTERPRISE"
    if has_any(nq, ["postdoc", "post doctoral", "postdoctoral", "principal investigator", "research scientist", "faculty member", "researcher"]):
        return "RESEARCHER"
    if has_any(nq, ["farmer", "farming", "agriculture", "crop", "paddy"]) or intent.get("beneficiaryType") == "FARMER":
        return "FARMER"
    if has_any(nq, ["student", "scholarship", "college", "university", "education", "study", "school"]) or intent.get("beneficiaryType") == "STUDENT":
        return "STUDENT"
    if has_any(nq, ["citizen", "senior", "woman", "widow", "pregnant", "disabled", "disability", "elderly"]):
        return "INDIVIDUAL_CITIZEN"
    return "GENERAL"


def is_applicant_incompatible(row: Dict[str, Any], txt: str, applicant_type: str) -> bool:
    if applicant_type == "GENERAL":
        return False
    sname = norm(row.get("scheme_name", ""))
    btype = norm(row.get("scheme_beneficiary_role", row.get("beneficiary_type", "")))
    elig_desc = norm(row.get("description", row.get("scheme_description", ""))) + " " + norm(row.get("eligibility", ""))

    explicit_inst = has_any(sname, INSTITUTION_TITLE_MARKERS) or has_any(elig_desc, INSTITUTION_APPLICANT_PHRASES)
    btype_inst_only = (
        bool(btype)
        and has_any(btype, ["institution", "organization", "organisation", "ngo", "society", "trust", "university", "company", "enterprise"])
        and not has_any(btype, ["individual", "student", "farmer", "citizen", "woman", "senior"])
    )
    scheme_inst = explicit_inst or btype_inst_only
    official_only = has_any(elig_desc, OFFICIAL_APPLICANT_PHRASES)
    allows_ind = has_any(elig_desc, [
        "individual student", "students are eligible to apply", "applicant must be an individual",
        "any indian citizen", "individual applicant", "citizen applying individually",
        "bonafide student", "candidate must belong to"
    ])
    if applicant_type in {"STUDENT", "FARMER", "INDIVIDUAL_CITIZEN"}:
        return (scheme_inst and not allows_ind) or official_only
    if applicant_type in {"EDUCATIONAL_INSTITUTION", "NGO_ORGANIZATION"}:
        has_inst_support = scheme_inst or has_any(
            sname + " " + elig_desc,
            ["institution", "institutions", "college", "colleges", "university", "universities", "ngo", "organisation", "organization", "voluntary", "society", "trust", "infrastructure", "hostel construction"]
        )
        return not has_inst_support
    return False


def extract_distinctive_tokens(query: str, req_state: str | None) -> List[str]:
    nq = norm(query)
    st_toks = set(norm(req_state).split()) if req_state else set()
    out: List[str] = []
    for tok in nq.split():
        if len(tok) < 3 and tok not in {"ug", "pg", "sc", "st"}:
            continue
        if tok in BASE_STOP or tok in BASE_GEN or tok in GENERIC_BENEFIT_WORDS or tok in CONVERSATIONAL_MODIFIERS or tok in st_toks:
            continue
        if tok not in out:
            out.append(tok)
    return out


def classify_tier(row: Dict[str, Any], intent: Dict[str, Any]) -> str:
    sname = f" {norm(row.get('scheme_name', ''))} "
    sdesc = f" {norm(row.get('description', row.get('scheme_description', '')))} "
    selig = f" {norm(row.get('eligibility', ''))} "
    sub = intent.get("subIntent", "GENERAL")
    btype = intent.get("benefitType", "GENERAL_SUPPORT")
    if btype == "SCHOLARSHIP" or sub in {"OVERSEAS_EDUCATION", "DOMESTIC_EDUCATION"}:
        is_int_sub = has_any(sname, ["interest subsidy"]) or has_any(sdesc, ["interest subsidy on educational loan", "interest subsidy on education loan", "overseas education loans"])
        is_loan = not is_int_sub and not has_any(sname, ["scholarship", "fellowship", "freeship"]) and has_any(sname, ["education loan", "educational loan", "loan based", "study loan", "loan for foreign", "loans to"])
        if is_int_sub or is_loan:
            return "ALTERNATIVE"
        if has_any(sname, ["visiting doctoral"]) or has_any(selig, ["registered for a full time ph d degree in any of the recognized institutions universities in india"]):
            return "ALTERNATIVE"
        if has_any(sname, ["coaching assistance", "ielts", "toefl"]):
            return "ALTERNATIVE"
    elif sub == "EDUCATION_LOAN":
        if not has_any(sname + sdesc, ["education loan", "educational loan", "study loan", "interest subsidy"]):
            return "ALTERNATIVE"
    elif sub == "CROP_INSURANCE":
        if not has_any(sname + sdesc, ["crop insurance", "fasal bima", "pmfby", "calamity", "crop loss"]):
            return "ALTERNATIVE"
    return "PRIMARY"


def run_v4_pipeline(query: str, ret: SemanticRetriever, row_by_id: Dict[int, Dict[str, Any]], txt_by_id: Dict[int, str], explicit_cat: str | None = None) -> Dict[str, Any]:
    t0 = time.perf_counter()
    req_state = requested_state(query)
    intent = derive_fine_intent(query)
    applicant_type = infer_applicant_type(query, intent)
    distinctive = extract_distinctive_tokens(query, req_state)

    if intent["category"] == "GENERAL" and intent["subIntent"] == "GENERAL" and not distinctive:
        return {
            "retrievalStatus": "INSUFFICIENT_QUERY_INFO",
            "applicantType": applicant_type,
            "requestedState": req_state,
            "primaryIds": [],
            "alternativeIds": [],
            "allIds": [],
            "latencyMs": round((time.perf_counter() - t0) * 1000.0, 2),
        }

    nq = norm(query)
    exclude_loan_only = has_any(nq, ["not a loan", "no loan", "without loan", "not loan", "no credit"])
    sub = intent["subIntent"]

    tier0_filtered: List[int] = []
    tier1_filtered: List[int] = []
    for sid, row in row_by_id.items():
        if not bool(row.get("active", True)) or str(row.get("status", "")).upper() == "DISCONTINUED":
            continue
        jur = classify_jur(req_state, row["scheme_state"], row["scheme_level"])
        if jur[1] == 2:  # OUT_OF_STATE
            continue
        txt = txt_by_id[sid]
        if req_state and req_state not in NORTH_EAST_STATES and has_any(txt, ["north eastern region", "students of n e r", "states of north eastern"]):
            continue
        if is_applicant_incompatible(row, txt, applicant_type):
            continue
        if exclude_loan_only and has_any(txt, ["education loan", "educational loan", "study loan", "interest subsidy"]) and not has_any(norm(row["scheme_name"]), ["scholarship", "fellowship", "freeship"]):
            continue
        if explicit_cat:
            caste_str = norm(row.get("caste_criteria", ""))
            if caste_str and not has_word(f" {caste_str} ", explicit_cat) and not has_word(f" {caste_str} ", "all"):
                continue
        if sub == "OVERSEAS_EDUCATION":
            clean_ov = strip_false_overseas_markers(txt)
            if has_any(txt, INBOUND_FOREIGN_PHRASES + V4_RETURN_OR_DIASPORA_PHRASES + PROF_RESEARCH_PHRASES + CONF_TRAVEL_PHRASES + V4_SERVING_OFFICER_PHRASES + OVERSEAS_EXCLUSION_NEGATIONS):
                continue
            if not has_any(clean_ov, OVERSEAS_TERMS) and has_any(txt, DOMESTIC_INDIA_PHRASES + SCHOOL_PRE_MATRIC_PHRASES):
                continue
        elif sub == "EDUCATION_LOAN":
            if has_any(txt, INBOUND_FOREIGN_PHRASES):
                continue
            if not has_any(txt, ["loan", "loans", "credit", "interest subsidy"]) and has_any(txt, ["scholarship", "fellowship", "stipend"]):
                continue
        elif sub == "CROP_INSURANCE":
            if has_any(txt, ["tractor", "power tiller", "farm machinery", "agricultural machinery", "implements"]) and not has_any(txt, ["crop insurance", "insurance", "pmfby", "fasal bima", "calamity", "crop loss"]):
                continue
        elif sub == "DISABILITY_PENSION":
            if has_any(txt, ["old age pension", "60 years and above"]) and not has_any(txt, ["disability", "differently abled"]):
                continue
        elif sub == "OLD_AGE_PENSION":
            if has_any(txt, ["disability pension", "differently abled"]) and not has_any(txt, ["old age", "senior citizen"]):
                continue
        if jur[1] == 0:
            tier0_filtered.append(sid)
        else:
            tier1_filtered.append(sid)

    sem_scores = dict(ret.retrieve(query, top_k=100, allowed_scheme_ids=tier0_filtered)) if tier0_filtered else {}
    strict = sub in {"OVERSEAS_EDUCATION", "EDUCATION_LOAN", "AGRI_EQUIPMENT_SUBSIDY", "CROP_INSURANCE", "DISABILITY_PENSION", "MATERNITY_ASSISTANCE"}

    def score_pool(pool_ids: List[int], jur_tier: int, sim_map: Dict[int, float]):
        items = []
        for sid in pool_ids:
            sim = sim_map.get(sid)
            if sim is None or sim < 0.30:
                continue
            row = row_by_id[sid]
            txt = txt_by_id[sid]
            sname = f" {norm(row['scheme_name'])} "
            align = 0.35
            if sub == "OVERSEAS_EDUCATION":
                clean_ov = strip_false_overseas_markers(txt)
                if not has_any(clean_ov, OVERSEAS_TERMS) or has_any(txt, OVERSEAS_EXCLUSION_NEGATIONS + V4_RETURN_OR_DIASPORA_PHRASES):
                    align = 0.0
                elif has_any(sname, ["interest subsidy"]) or has_any(txt, ["interest subsidy on educational loan", "overseas education loans"]):
                    align = 0.78
                elif not has_any(sname, ["scholarship", "fellowship"]) and has_any(sname, ["education loan", "educational loan", "loan based", "study loan", "loan for foreign", "loans to"]):
                    align = 0.35
                elif has_any(sname, ["visiting doctoral"]) or has_any(txt, ["registered for a full time ph d degree in any of the recognized institutions universities in india"]):
                    align = 0.55
                else:
                    align = 1.0
            elif sub == "EDUCATION_LOAN":
                align = 1.0 if has_any(txt, ["education loan", "educational loan", "study loan", "interest subsidy"]) else 0.0
            elif sub == "CROP_INSURANCE":
                align = 1.0 if has_any(txt, ["crop insurance", "fasal bima", "pmfby", "crop loss", "natural calamity"]) else 0.0
            elif sub == "AGRI_EQUIPMENT_SUBSIDY":
                align = 1.0 if has_any(txt, ["tractor", "machinery", "equipment", "implements", "harvester", "pump", "drip irrigation", "sprinkler"]) else 0.0
            elif sub == "DISABILITY_PENSION":
                align = 1.0 if has_any(txt, ["disability", "differently abled", "intellectually disabled"]) else 0.0
            elif sub == "OLD_AGE_PENSION":
                align = 1.0 if has_any(txt, ["old age", "senior citizen", "elderly"]) else 0.25
            if strict and align < 0.45:
                continue

            # Multi-signal subject coverage gate
            if len(distinctive) >= 2:
                matched_dist = sum(1 for tok in distinctive if has_word(txt, tok))
                residual_unmatched = sum(
                    1 for tok in distinctive
                    if tok not in WELFARE_DOMAIN_ANCHOR_WORDS and not has_word(txt, tok)
                )
                if residual_unmatched >= 2 and matched_dist * 2 < len(distinctive) and sim < 0.62:
                    continue
                if matched_dist == 0 and align < 0.70 and sim < 0.65 and residual_unmatched >= 1:
                    continue

            tier = classify_tier(row, intent)
            tier_rank = 1 if tier == "ALTERNATIVE" else 0
            qname = sum(1 for t in set(distinctive) if has_word(sname, t))
            lex_sc = (80 if norm(intent["category"]) in norm(row["scheme_category"]) else 0) + qname * 90
            comp = (0.45 * sim + 0.40 * align + 0.15 * min(1.0, lex_sc / 450.0)) if strict else (0.75 * sim + 0.25 * min(1.0, lex_sc / 450.0))
            items.append((jur_tier, tier_rank, -comp, -align, -sim, sid, tier))
        return items

    scored = score_pool(tier0_filtered, 0, sem_scores)
    if len(scored) < 5 and tier1_filtered:
        t1_sem = dict(ret.retrieve(query, top_k=100, allowed_scheme_ids=tier1_filtered))
        scored.extend(score_pool(tier1_filtered, 1, t1_sem))

    scored.sort()
    seen_titles: Set[str] = set()
    primary_ids: List[int] = []
    alternative_ids: List[int] = []
    all_ids: List[int] = []
    for _, _, _, _, _, sid, tier in scored:
        cname = norm(row_by_id[sid]["scheme_name"])
        if cname in seen_titles:
            continue
        seen_titles.add(cname)
        all_ids.append(sid)
        if tier == "ALTERNATIVE":
            alternative_ids.append(sid)
        else:
            primary_ids.append(sid)
        if len(all_ids) == 5:
            break

    status = "NO_RELEVANT_MATCH" if not all_ids else ("STRONG_RELEVANT" if primary_ids else "ALTERNATIVE_ONLY")
    return {
        "retrievalStatus": status,
        "applicantType": applicant_type,
        "requestedState": req_state,
        "primaryIds": primary_ids,
        "alternativeIds": alternative_ids,
        "allIds": all_ids,
        "latencyMs": round((time.perf_counter() - t0) * 1000.0, 2),
    }


DIAGNOSTIC_CASES: List[Dict[str, Any]] = [
    {
        "id": "HARDEN_INDIVIDUAL_OVERSEAS_TN",
        "category": "Individual vs Institutional",
        "query": "I am a student from Tamil Nadu. I want to pursue higher education in foreign countries, show me the schemes or scholarships given by the government.",
        "expectedStatus": "STRONG_RELEVANT",
        "forbiddenIds": {3537, 3341, 4538, 3011, 3478, 1798, 2254},
        "mustIncludeAny": {4704, 2850, 2851, 2852},
    },
    {
        "id": "HARDEN_INSTITUTION_GRANT_COLLEGE",
        "category": "Individual vs Institutional",
        "query": "We are a college seeking central financial assistance for setting up campus science laboratories and research seminars.",
        "expectedStatus": "STRONG_RELEVANT",
        "forbiddenIds": set(),
    },
    {
        "id": "HARDEN_UNSUPPORTED_SUBMARINE_ANTARCTICA",
        "category": "Unsupported / Impossible Request",
        "query": "Seeking nuclear submarine engineering fellowship grant in Antarctica",
        "expectedStatus": "NO_RELEVANT_MATCH",
        "expectedEmpty": True,
    },
    {
        "id": "HARDEN_UNSUPPORTED_MARS_SPACECRAFT",
        "category": "Unsupported / Impossible Request",
        "query": "I want free Mars colony spacecraft pilot license in Jupiter",
        "expectedStatus": "NO_RELEVANT_MATCH",
        "expectedEmpty": True,
    },
    {
        "id": "HARDEN_AMBIGUOUS_NEED_HELP",
        "category": "Ambiguous Underspecified",
        "query": "I need help with schemes",
        "expectedStatus": "INSUFFICIENT_QUERY_INFO",
        "expectedEmpty": True,
    },
    {
        "id": "HARDEN_AMBIGUOUS_STATE_ONLY",
        "category": "Ambiguous Underspecified",
        "query": "Benefits in Tamil Nadu",
        "expectedStatus": "INSUFFICIENT_QUERY_INFO",
        "expectedEmpty": True,
    },
    {
        "id": "HARDEN_SCHOLARSHIP_NEGATED_NO_LOAN",
        "category": "Negated Requirements",
        "query": "I am a student from Tamil Nadu seeking a scholarship for higher education abroad, not a loan.",
        "expectedStatus": "STRONG_RELEVANT",
        "forbiddenSubstringsInName": ["loan", "interest subsidy"],
        "mustIncludeAny": {4704, 2850, 2851, 2852},
    },
    {
        "id": "HARDEN_EDUCATION_LOAN_PRIMARY",
        "category": "Scholarships vs Loans",
        "query": "Student in Tamil Nadu needing an educational bank loan or interest subsidy for college studies.",
        "expectedStatus": "STRONG_RELEVANT",
    },
    {
        "id": "HARDEN_MULTI_CONSTRAINT_SC_OVERSEAS",
        "category": "Multi-Constraint",
        "query": "I am a scheduled caste student from Tamil Nadu with admission in a foreign university needing direct overseas scholarship.",
        "explicitCat": "sc",
        "expectedStatus": "STRONG_RELEVANT",
        "mustIncludeAny": {4704, 2850},
        "forbiddenIds": {3537, 3341, 3011},
    },
    {
        "id": "HARDEN_CROSS_DOMAIN_DISABILITY_PENSION_TN",
        "category": "Cross-Domain",
        "query": "Disabled elderly citizen from Tamil Nadu seeking monthly disability pension support.",
        "expectedStatus": "STRONG_RELEVANT",
    },
    {
        "id": "HARDEN_TAMIL_VOICE_NORMALIZED_FARMER",
        "category": "Tamil Voice-Normalized",
        "query": "I am a farmer in Tamil Nadu heavy rain damaged my paddy crop please tell crop insurance scheme",
        "expectedStatus": "STRONG_RELEVANT",
    },
    {
        "id": "HARDEN_HINDI_VOICE_NORMALIZED_WIDOW_PENSION",
        "category": "Hindi Voice-Normalized",
        "query": "I am an elderly widow woman in Uttar Pradesh seeking monthly pension assistance",
        "expectedStatus": "STRONG_RELEVANT",
    },
]


def main():
    df = pd.read_csv(V3_SCHEMES_CACHE_PATH, dtype=str, keep_default_na=False)
    row_by_id: Dict[int, Dict[str, Any]] = {}
    txt_by_id: Dict[int, str] = {}
    for _, r in df.iterrows():
        sid = int(r["scheme_id"])
        row_d = dict(r)
        row_d["active"] = str(r.get("active", "1")).strip().lower() in {"1", "true", "yes"}
        row_by_id[sid] = row_d
        txt_by_id[sid] = " ".join([
            norm(row_d.get("scheme_name", "")),
            norm(row_d.get("scheme_category", "")),
            norm(row_d.get("keywords", "")),
            norm(row_d.get("scheme_beneficiary_role", "")),
            norm(row_d.get("benefits", "")),
            norm(row_d.get("description", "")),
            norm(row_d.get("eligibility", "")),
        ])

    ret = SemanticRetriever(V3_SCHEMES_CACHE_PATH, V3_SCHEME_EMBEDDINGS_PATH)
    results = []
    passed = 0
    applicant_violations = 0
    jurisdiction_violations = 0
    false_positives = 0
    false_no_match = 0

    for case in DIAGNOSTIC_CASES:
        res = run_v4_pipeline(case["query"], ret, row_by_id, txt_by_id, case.get("explicitCat"))
        all_ids = res["allIds"]
        req_state = res["requestedState"]

        case_ok = (res["retrievalStatus"] == case["expectedStatus"])
        if case.get("expectedEmpty"):
            if all_ids:
                case_ok = False
                false_positives += 1
        elif not all_ids:
            case_ok = False
            false_no_match += 1

        for sid in all_ids:
            if sid in case.get("forbiddenIds", set()):
                case_ok = False
                applicant_violations += 1
            jur = classify_jur(req_state, row_by_id[sid]["scheme_state"], row_by_id[sid]["scheme_level"])
            if jur[1] == 2:
                case_ok = False
                jurisdiction_violations += 1
            for bad_sub in case.get("forbiddenSubstringsInName", []):
                if has_any(norm(row_by_id[sid]["scheme_name"]), [bad_sub]):
                    case_ok = False

        if "mustIncludeAny" in case and not (set(all_ids) & case["mustIncludeAny"]):
            case_ok = False

        if case_ok:
            passed += 1

        results.append({
            "id": case["id"],
            "category": case["category"],
            "passed": case_ok,
            "retrievalStatus": res["retrievalStatus"],
            "expectedStatus": case["expectedStatus"],
            "applicantType": res["applicantType"],
            "primaryNames": [row_by_id[s]["scheme_name"] for s in res["primaryIds"]],
            "alternativeNames": [row_by_id[s]["scheme_name"] for s in res["alternativeIds"]],
            "allIds": all_ids,
            "latencyMs": res["latencyMs"],
        })

    summary = {
        "catalogVersion": "catalog_v3.0.0",
        "labelProvenance": "DIAGNOSTIC_HARDENING_AUDIT (pre-human-evaluation verification suite)",
        "totalQueries": len(DIAGNOSTIC_CASES),
        "passedQueries": passed,
        "passRate": round(passed / len(DIAGNOSTIC_CASES), 4),
        "applicantTypeViolations": applicant_violations,
        "jurisdictionViolations": jurisdiction_violations,
        "unsupportedFalsePositives": false_positives,
        "validQueryFalseNoMatch": false_no_match,
        "meanLatencyMs": round(float(np.mean([r["latencyMs"] for r in results])), 2),
    }

    report = {"summary": summary, "results": results}
    out_path = ML_ENGINE_DIR / "reports" / "diagnostic_v4_hardening_benchmark.json"
    out_path.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2))
    print("\nPer-query results:")
    for r in results:
        print(f"  [{ 'PASS' if r['passed'] else 'FAIL' }] {r['id']} -> status={r['retrievalStatus']} app={r['applicantType']} primary={len(r['primaryNames'])} alt={len(r['alternativeNames'])} ({r['latencyMs']} ms)")
        for nm in r["primaryNames"][:3]:
            print(f"      P: {nm}")
        for nm in r["alternativeNames"][:2]:
            print(f"      A: {nm}")


if __name__ == "__main__":
    main()
