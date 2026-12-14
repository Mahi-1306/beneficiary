"""
Benchmark Scenario Generation & Candidate Pool Sampling Script.
Smart Benefit AI - Recommendation Engine Remediation (Phase 1)
Generates:
1. remediation/data/benchmark_scenarios.csv (25 Diverse Benchmark Scenarios)
2. remediation/data/benchmark_candidate_pairs_unlabeled.csv (Blind Annotation Export)
3. remediation/data/benchmark_candidate_pairs_provenance.csv (Internal Audit Provenance)
"""

import os
import sys
import logging
import pandas as pd
import numpy as np

# Ensure local imports work
sys.path.append(os.path.abspath(os.path.dirname(__file__)))
sys.path.append(os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from hybrid_retriever import HybridRetriever, BenchmarkScenario, CandidateProvenance

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

SCENARIOS_CSV_PATH = "remediation/data/benchmark_scenarios.csv"
UNLABELED_PAIRS_CSV_PATH = "remediation/data/benchmark_candidate_pairs_unlabeled.csv"
PROVENANCE_CSV_PATH = "remediation/data/benchmark_candidate_pairs_provenance.csv"

# 25 Diverse Scenarios across 5 Sectors and 10 Indian States
BENCHMARK_SCENARIOS_DATA = [
    # =========================================================================
    # SECTOR 1: Education & Learning (5 Scenarios)
    # =========================================================================
    BenchmarkScenario(
        scenario_id="BENCH_Q01",
        scenario_family="BENCH_FAM_EDU_UG_TUITION",
        sector="Education & Learning",
        query_text="Need freeship and financial scholarship for undergraduate degree college tuition fees",
        intent_category="Education & Learning",
        intent_persona="STUDENT",
        citizen_state="Tamil Nadu",
        citizen_age=19,
        citizen_income=85000.0,
        citizen_income_missing=0,
        citizen_is_student=1,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,STUDENT_CERTIFICATE,INCOME_CERTIFICATE",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q02",
        scenario_family="BENCH_FAM_EDU_POST_MATRIC",
        sector="Education & Learning",
        query_text="Post matric scholarship after class 10 for higher secondary school studies and books",
        intent_category="Education & Learning",
        intent_persona="STUDENT",
        citizen_state="Madhya Pradesh",
        citizen_age=16,
        citizen_income=45000.0,
        citizen_income_missing=0,
        citizen_is_student=1,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,STUDENT_CERTIFICATE,INCOME_CERTIFICATE",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q03",
        scenario_family="BENCH_FAM_EDU_GIRL_COLLEGE",
        sector="Education & Learning",
        query_text="Higher education grant and laptop assistance scheme for girl college students",
        intent_category="Education & Learning",
        intent_persona="STUDENT",
        citizen_state="West Bengal",
        citizen_age=20,
        citizen_income=110000.0,
        citizen_income_missing=0,
        citizen_is_student=1,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,STUDENT_CERTIFICATE,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q04",
        scenario_family="BENCH_FAM_EDU_HOSTEL_ALLOWANCE",
        sector="Education & Learning",
        query_text="Hostel mess allowance and boarding fee subsidy for low income college students",
        intent_category="Education & Learning",
        intent_persona="STUDENT",
        citizen_state="Bihar",
        citizen_age=18,
        citizen_income=35000.0,
        citizen_income_missing=0,
        citizen_is_student=1,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,STUDENT_CERTIFICATE,CASTE_CERTIFICATE",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q05",
        scenario_family="BENCH_FAM_EDU_PG_FELLOWSHIP",
        sector="Education & Learning",
        query_text="Merit fellowship and research stipend for post graduate science students",
        intent_category="Education & Learning",
        intent_persona="STUDENT",
        citizen_state="Karnataka",
        citizen_age=24,
        citizen_income=160000.0,
        citizen_income_missing=0,
        citizen_is_student=1,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,STUDENT_CERTIFICATE",
    ),

    # =========================================================================
    # SECTOR 2: Agriculture,Rural & Environment (5 Scenarios)
    # =========================================================================
    BenchmarkScenario(
        scenario_id="BENCH_Q06",
        scenario_family="BENCH_FAM_AGRI_CROP_LOSS",
        sector="Agriculture,Rural & Environment",
        query_text="Heavy rain and drought damaged my standing soybean crop need crop insurance compensation",
        intent_category="Agriculture,Rural & Environment",
        intent_persona="FARMER",
        citizen_state="Maharashtra",
        citizen_age=48,
        citizen_income=72000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=1,
        citizen_held_docs="AADHAAR,FARMER_LAND_RECORD,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q07",
        scenario_family="BENCH_FAM_AGRI_DRIP_IRRIGATION",
        sector="Agriculture,Rural & Environment",
        query_text="Water conservation subsidy for installing micro drip irrigation system and sprinkler in farm",
        intent_category="Agriculture,Rural & Environment",
        intent_persona="FARMER",
        citizen_state="Rajasthan",
        citizen_age=42,
        citizen_income=95000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=1,
        citizen_held_docs="AADHAAR,FARMER_LAND_RECORD",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q08",
        scenario_family="BENCH_FAM_AGRI_TRACTOR_SUBSIDY",
        sector="Agriculture,Rural & Environment",
        query_text="Government capital subsidy scheme for purchasing agriculture tractor and farm machinery",
        intent_category="Agriculture,Rural & Environment",
        intent_persona="FARMER",
        citizen_state="Uttar Pradesh",
        citizen_age=52,
        citizen_income=120000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=1,
        citizen_held_docs="AADHAAR,FARMER_LAND_RECORD,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q09",
        scenario_family="BENCH_FAM_AGRI_SOLAR_PUMP",
        sector="Agriculture,Rural & Environment",
        query_text="Solar irrigation pump installation subsidy under PM Kusum scheme for agricultural borewell",
        intent_category="Agriculture,Rural & Environment",
        intent_persona="FARMER",
        citizen_state="Gujarat",
        citizen_age=39,
        citizen_income=80000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=1,
        citizen_held_docs="AADHAAR,FARMER_LAND_RECORD,ELECTRICITY_BILL",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q10",
        scenario_family="BENCH_FAM_AGRI_ORGANIC_INPUTS",
        sector="Agriculture,Rural & Environment",
        query_text="Financial grant for purchasing organic bio fertilizer and subsidized seeds for kharif season",
        intent_category="Agriculture,Rural & Environment",
        intent_persona="FARMER",
        citizen_state="Odisha",
        citizen_age=46,
        citizen_income=50000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=1,
        citizen_held_docs="AADHAAR,FARMER_LAND_RECORD",
    ),

    # =========================================================================
    # SECTOR 3: Women and Child (5 Scenarios)
    # =========================================================================
    BenchmarkScenario(
        scenario_id="BENCH_Q11",
        scenario_family="BENCH_FAM_WOMEN_MATERNITY",
        sector="Women and Child",
        query_text="Maternity financial assistance and cash incentive for first delivery of pregnant mother",
        intent_category="Women and Child",
        intent_persona="INDIVIDUAL",
        citizen_state="Tamil Nadu",
        citizen_age=26,
        citizen_income=60000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK,INCOME_CERTIFICATE",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q12",
        scenario_family="BENCH_FAM_WOMEN_SHG_LOAN",
        sector="Social welfare & Empowerment, Women and Child",
        query_text="Revolving fund and subsidized bank credit loan for rural women self help group SHG",
        intent_category="Social welfare & Empowerment, Women and Child",
        intent_persona="INDIVIDUAL",
        citizen_state="West Bengal",
        citizen_age=36,
        citizen_income=75000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q13",
        scenario_family="BENCH_FAM_WOMEN_DESTITUTE_WIDOW",
        sector="Social welfare & Empowerment",
        query_text="Monthly maintenance pension and ration support for destitute widow with school going children",
        intent_category="Social welfare & Empowerment",
        intent_persona="INDIVIDUAL",
        citizen_state="Rajasthan",
        citizen_age=41,
        citizen_income=30000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,INCOME_CERTIFICATE,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q14",
        scenario_family="BENCH_FAM_WOMEN_MARRIAGE_AID",
        sector="Women and Child",
        query_text="Marriage financial assistance grant for adult daughter of poor family",
        intent_category="Women and Child",
        intent_persona="FAMILY",
        citizen_state="Bihar",
        citizen_age=48,
        citizen_income=65000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,INCOME_CERTIFICATE",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q15",
        scenario_family="BENCH_FAM_WOMEN_TAILORING_KIT",
        sector="Social welfare & Empowerment, Women and Child",
        query_text="Free sewing machine distribution and skill tool kit for rural women self employment",
        intent_category="Social welfare & Empowerment, Women and Child",
        intent_persona="INDIVIDUAL",
        citizen_state="Madhya Pradesh",
        citizen_age=32,
        citizen_income=-1.0,
        citizen_income_missing=1,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK",
    ),

    # =========================================================================
    # SECTOR 4: Social Welfare & Housing (5 Scenarios)
    # =========================================================================
    BenchmarkScenario(
        scenario_id="BENCH_Q16",
        scenario_family="BENCH_FAM_HOUSING_RURAL_PMAY",
        sector="Housing & Shelter",
        query_text="Financial subsidy grant for constructing rural pucca concrete house under housing scheme",
        intent_category="Housing & Shelter",
        intent_persona="FAMILY",
        citizen_state="Uttar Pradesh",
        citizen_age=44,
        citizen_income=55000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,INCOME_CERTIFICATE,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q17",
        scenario_family="BENCH_FAM_HOUSING_URBAN_LIG",
        sector="Housing & Shelter",
        query_text="Interest subsidy on home loan for affordable urban housing for low income group LIG",
        intent_category="Housing & Shelter",
        intent_persona="INDIVIDUAL",
        citizen_state="Maharashtra",
        citizen_age=38,
        citizen_income=140000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,INCOME_CERTIFICATE",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q18",
        scenario_family="BENCH_FAM_SOCIAL_OLD_AGE",
        sector="Social welfare & Empowerment",
        query_text="Monthly old age pension financial assistance for senior citizens aged above 60 years",
        intent_category="Social welfare & Empowerment",
        intent_persona="INDIVIDUAL",
        citizen_state="Gujarat",
        citizen_age=68,
        citizen_income=25000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q19",
        scenario_family="BENCH_FAM_SOCIAL_DISABILITY",
        sector="Social welfare & Empowerment",
        query_text="Disability pension and motorized tricycle assistive aid grant for physically handicapped divyang",
        intent_category="Social welfare & Empowerment",
        intent_persona="INDIVIDUAL",
        citizen_state="Tamil Nadu",
        citizen_age=34,
        citizen_income=38000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK,DISABILITY_CERTIFICATE",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q20",
        scenario_family="BENCH_FAM_SOCIAL_FOOD_SECURITY",
        sector="Social welfare & Empowerment",
        query_text="Subsidized food grain distribution and free ration card scheme for Antyodaya poorest families",
        intent_category="Social welfare & Empowerment",
        intent_persona="FAMILY",
        citizen_state="Odisha",
        citizen_age=45,
        citizen_income=28000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,RATION_CARD",
    ),

    # =========================================================================
    # SECTOR 5: Employment, Skills & Micro-Enterprise (5 Scenarios)
    # =========================================================================
    BenchmarkScenario(
        scenario_id="BENCH_Q21",
        scenario_family="BENCH_FAM_SKILLS_VOCATIONAL_JOB",
        sector="Skills & Employment",
        query_text="Free vocational skill training course with monthly stipend and industrial job placement",
        intent_category="Skills & Employment",
        intent_persona="STUDENT",
        citizen_state="Karnataka",
        citizen_age=21,
        citizen_income=50000.0,
        citizen_income_missing=0,
        citizen_is_student=1,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,STUDENT_CERTIFICATE",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q22",
        scenario_family="BENCH_FAM_BIZ_MUDRA_LOAN",
        sector="Business & Entrepreneurship",
        query_text="Collateral free business loan under Mudra scheme for working capital of small retail shop",
        intent_category="Business & Entrepreneurship",
        intent_persona="ENTREPRENEUR",
        citizen_state="Maharashtra",
        citizen_age=33,
        citizen_income=150000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q23",
        scenario_family="BENCH_FAM_BIZ_STREET_VENDOR",
        sector="Business & Entrepreneurship",
        query_text="Working capital micro loan and digital cashback subsidy for urban street vendors under PM SVANidhi",
        intent_category="Business & Entrepreneurship",
        intent_persona="ENTREPRENEUR",
        citizen_state="Uttar Pradesh",
        citizen_age=29,
        citizen_income=60000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q24",
        scenario_family="BENCH_FAM_SKILLS_ARTISAN_HANDICRAFT",
        sector="Sports & Culture",
        query_text="Tool kit subsidy grant and exhibition market exposure financial assistance for traditional handicraft artisan",
        intent_category="Sports & Culture",
        intent_persona="ARTISAN",
        citizen_state="Rajasthan",
        citizen_age=47,
        citizen_income=70000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK",
    ),
    BenchmarkScenario(
        scenario_id="BENCH_Q25",
        scenario_family="BENCH_FAM_BIZ_PMEGP_MSME",
        sector="Business & Entrepreneurship",
        query_text="Credit guarantee and margin money capital subsidy scheme for setting up new MSME manufacturing unit",
        intent_category="Business & Entrepreneurship",
        intent_persona="ENTREPRENEUR",
        citizen_state="Gujarat",
        citizen_age=35,
        citizen_income=180000.0,
        citizen_income_missing=0,
        citizen_is_student=0,
        citizen_is_farmer=0,
        citizen_held_docs="AADHAAR,BANK_PASSBOOK,PAN_CARD",
    ),
]


def export_benchmark_scenarios(scenarios: list[BenchmarkScenario], output_path: str):
    """Save scenarios metadata to CSV."""
    records = []
    for s in scenarios:
        records.append({
            "scenario_id": s.scenario_id,
            "scenario_family": s.scenario_family,
            "sector": s.sector,
            "query_text": s.query_text,
            "intent_category": s.intent_category,
            "intent_persona": s.intent_persona,
            "citizen_state": s.citizen_state,
            "citizen_age": s.citizen_age,
            "citizen_income": s.citizen_income,
            "citizen_income_missing": s.citizen_income_missing,
            "citizen_is_student": s.citizen_is_student,
            "citizen_is_farmer": s.citizen_is_farmer,
            "citizen_held_docs": s.citizen_held_docs,
        })
    df = pd.DataFrame(records)
    os.makedirs(os.path.dirname(output_path), exist_ok=True)
    df.to_csv(output_path, index=False)
    logger.info(f"Exported {len(df)} benchmark scenarios to {output_path}")


def main():
    logger.info("=== STEP 1: EXPORT 25 BENCHMARK SCENARIOS ===")
    export_benchmark_scenarios(BENCHMARK_SCENARIOS_DATA, SCENARIOS_CSV_PATH)

    logger.info("=== STEP 2: INITIALIZE HYBRID RETRIEVER ===")
    retriever = HybridRetriever()

    logger.info("=== STEP 3: RUN HYBRID RETRIEVAL FOR ALL 25 SCENARIOS ===")
    unlabeled_pairs = []
    provenance_records = []

    for scenario in BENCHMARK_SCENARIOS_DATA:
        logger.info(f"Retrieving candidate pool for {scenario.scenario_id} ({scenario.sector} - {scenario.citizen_state})...")
        candidates_df, prov_list = retriever.retrieve_candidate_pool(scenario, k_total=20)

        if len(candidates_df) != 20:
            logger.error(f"FATAL: Scenario {scenario.scenario_id} yielded {len(candidates_df)} candidates instead of 20!")
            raise ValueError(f"Incomplete candidate pool for {scenario.scenario_id}")

        for _, row in candidates_df.iterrows():
            sid = int(row["scheme_id"])
            pair_id = f"{scenario.scenario_id}_SCH_{sid:04d}"

            # Format citizen occupation string
            occ = scenario.intent_persona
            if scenario.citizen_is_student:
                occ = f"Student ({scenario.intent_persona})"
            elif scenario.citizen_is_farmer:
                occ = f"Farmer ({scenario.intent_persona})"

            inc_display = "Not Declared / Missing" if scenario.citizen_income_missing else f"Rs. {int(scenario.citizen_income):,}"

            # Clean text fields for human annotators
            desc_text = str(row.get("description", "")) if pd.notna(row.get("description")) else ""
            benefits_text = str(row.get("benefits", "")) if pd.notna(row.get("benefits")) else ""
            eligibility_text = str(row.get("eligibility", "")) if pd.notna(row.get("eligibility")) else ""

            # Unlabeled pair record (NO similarity scores, NO labels, NO predictions)
            unlabeled_pairs.append({
                "pair_id": pair_id,
                "scenario_id": scenario.scenario_id,
                "query_text": scenario.query_text,
                "citizen_state": scenario.citizen_state,
                "citizen_age": scenario.citizen_age,
                "citizen_income": inc_display,
                "citizen_persona": occ,
                "citizen_held_docs": scenario.citizen_held_docs,
                "scheme_id": sid,
                "scheme_name": row["scheme_name"],
                "scheme_category": row["scheme_category"],
                "scheme_state": row["scheme_state"],
                "scheme_description": desc_text[:600] + ("..." if len(desc_text) > 600 else ""),
                "scheme_benefits": benefits_text[:400] + ("..." if len(benefits_text) > 400 else ""),
                "scheme_eligibility": eligibility_text[:400] + ("..." if len(eligibility_text) > 400 else ""),
            })

        for p in prov_list:
            provenance_records.append({
                "pair_id": p.pair_id,
                "scenario_id": p.scenario_id,
                "scheme_id": p.scheme_id,
                "candidate_source": p.candidate_source,
                "retrieval_rank_in_pool": p.retrieval_rank_in_pool,
                "semantic_similarity": round(p.semantic_similarity, 4),
                "scheme_name": p.scheme_name,
                "scheme_category": p.scheme_category,
                "scheme_state": p.scheme_state,
                "is_state_applicable": p.is_state_applicable,
                "is_central_scheme": p.is_central_scheme,
                "is_exact_category_match": p.is_exact_category_match,
                "fallback_note": p.fallback_note,
            })

    # Export blind annotation sheet
    unlabeled_df = pd.DataFrame(unlabeled_pairs)
    unlabeled_df.to_csv(UNLABELED_PAIRS_CSV_PATH, index=False)
    logger.info(f"Successfully exported {len(unlabeled_df)} unlabeled candidate pairs to {UNLABELED_PAIRS_CSV_PATH}")

    # Export internal provenance sheet
    prov_df = pd.DataFrame(provenance_records)
    prov_df.to_csv(PROVENANCE_CSV_PATH, index=False)
    logger.info(f"Successfully exported {len(prov_df)} candidate provenance records to {PROVENANCE_CSV_PATH}")

    # Summary validation check
    total_expected = len(BENCHMARK_SCENARIOS_DATA) * 20
    assert len(unlabeled_df) == total_expected, f"Expected {total_expected} pairs, got {len(unlabeled_df)}"
    assert len(prov_df) == total_expected, f"Expected {total_expected} provenance rows, got {len(prov_df)}"

    print("\n" + "=" * 80)
    print("PHASE 1 CANDIDATE RETRIEVAL COMPLETE SUMMARY:")
    print(f"Total Scenarios: {len(BENCHMARK_SCENARIOS_DATA)}")
    print(f"Total Candidate Pairs: {len(unlabeled_df)} (Exactly 25 x 20 = 500)")
    print(f"Unique Schemes Sampled: {unlabeled_df['scheme_id'].nunique()}")
    print("\nCandidate Source Breakdown (Across All 500 Pairs):")
    print(prov_df["candidate_source"].value_counts())
    print("\nState Applicability Breakdown:")
    print(prov_df["is_state_applicable"].value_counts().rename({1: "Applicable (In-State or Central)", 0: "Out-of-State"}))
    print("\nCentral vs State Scheme Breakdown:")
    print(prov_df["is_central_scheme"].value_counts().rename({1: "Central Scheme ('All India')", 0: "State Specific"}))
    print("=" * 80 + "\n")


if __name__ == "__main__":
    main()
