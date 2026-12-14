"""
Synthetic Scenario Generation Module.
Generates reproducible citizen queries and profiles with scenario-family grouping,
strict persona sanity gates, and candidate scheme sampling (20 schemes per query).
"""

import random
from dataclasses import dataclass, field
from typing import List, Dict, Any
import numpy as np
import pandas as pd

RANDOM_SEED = 42


@dataclass
class CitizenScenario:
    workflow_id: int
    scenario_family_id: str
    sector: str
    query_text: str
    intent_category: str
    intent_persona: str  # STUDENT, FARMER, ARTISAN, ENTREPRENEUR, INDIVIDUAL, FAMILY
    citizen_state: str
    citizen_age: int
    citizen_income: float
    citizen_income_missing: int
    citizen_is_student: int
    citizen_is_farmer: int
    citizen_held_docs: str
    # Sensitive attributes for statutory audit only (PROHIBITED from ranking model)
    citizen_category: str = "General"
    citizen_gender: str = "Male"
    citizen_disability: int = 0


# Pre-defined Scenario Families across 5 welfare sectors
SCENARIO_FAMILIES = [
    # 1. Education & Higher Studies
    {
        "family_id": "FAM_EDU_UG_SCHOLARSHIP",
        "sector": "Education & Learning",
        "category": "Education & Learning",
        "persona": "STUDENT",
        "states": ["Tamil Nadu", "Uttarakhand", "Gujarat", "Maharashtra", "Madhya Pradesh"],
        "age_range": (17, 23),
        "income_range": (45000, 150000),
        "is_student": 1,
        "is_farmer": 0,
        "docs": "AADHAAR,STUDENT_CERTIFICATE,INCOME_CERTIFICATE",
        "query_templates": [
            "Need freeship and financial scholarship for undergraduate degree college tuition fees",
            "I am a college student looking for state government scholarship for my university semester fees",
            "Financial aid and educational grant for poor college students pursuing UG degree",
            "Looking for higher education fee waiver and book grant for undergraduate students",
        ],
    },
    {
        "family_id": "FAM_EDU_POST_MATRIC",
        "sector": "Education & Learning",
        "category": "Education & Learning",
        "persona": "STUDENT",
        "states": ["Tamil Nadu", "Madhya Pradesh", "Rajasthan", "Bihar", "Uttar Pradesh"],
        "age_range": (15, 20),
        "income_range": (30000, 120000),
        "is_student": 1,
        "is_farmer": 0,
        "docs": "AADHAAR,STUDENT_CERTIFICATE,INCOME_CERTIFICATE",
        "query_templates": [
            "Post matric scholarship after class 10 for higher secondary school studies",
            "Financial assistance for post-matric students from low income families",
            "Govt scholarship for class 11 and 12 schooling expenses and hostel allowance",
            "Need monetary support for higher secondary education after 10th standard",
        ],
    },
    {
        "family_id": "FAM_EDU_MERIT_FELLOWSHIP",
        "sector": "Education & Learning",
        "category": "Education & Learning",
        "persona": "STUDENT",
        "states": ["Gujarat", "Tamil Nadu", "All India", "Delhi", "Karnataka"],
        "age_range": (21, 28),
        "income_range": (80000, 350000),
        "is_student": 1,
        "is_farmer": 0,
        "docs": "AADHAAR,STUDENT_CERTIFICATE",
        "query_templates": [
            "Merit based research fellowship and PhD stipend assistance for post graduates",
            "Higher education loan subsidy and fellowship for masters students",
            "Financial assistance for doctoral research scholars in science and engineering",
            "Competitive academic scholarship for postgraduate university studies",
        ],
    },

    # 2. Agriculture & Farmer Welfare
    {
        "family_id": "FAM_AGRI_CROP_INSURANCE",
        "sector": "Agriculture,Rural & Environment",
        "category": "Agriculture,Rural & Environment",
        "persona": "FARMER",
        "states": ["Tamil Nadu", "Madhya Pradesh", "Gujarat", "Maharashtra", "Rajasthan"],
        "age_range": (28, 65),
        "income_range": (35000, 180000),
        "is_student": 0,
        "is_farmer": 1,
        "docs": "AADHAAR,FARMER_LAND_RECORD,BANK_PASSBOOK",
        "query_templates": [
            "Heavy rain and drought damaged my crops need crop insurance compensation",
            "I am a farmer seeking agriculture crop insurance and natural calamity relief",
            "Crop loss financial subsidy and weather failure relief for small farmers",
            "Need financial assistance under PM crop insurance scheme for destroyed paddy",
        ],
    },
    {
        "family_id": "FAM_AGRI_TRACTOR_MACHINERY",
        "sector": "Agriculture,Rural & Environment",
        "category": "Agriculture,Rural & Environment",
        "persona": "FARMER",
        "states": ["Madhya Pradesh", "Haryana", "Gujarat", "Punjab", "Tamil Nadu"],
        "age_range": (30, 60),
        "income_range": (60000, 250000),
        "is_student": 0,
        "is_farmer": 1,
        "docs": "AADHAAR,FARMER_LAND_RECORD,BANK_PASSBOOK",
        "query_templates": [
            "Government subsidy for purchasing agricultural tractor and farm equipment",
            "Subsidy scheme for mechanized farming tools and power tiller purchase",
            "Need agriculture subsidy for farm mechanization and modern agricultural machinery",
            "Loan assistance with capital subsidy for purchasing farm tractor",
        ],
    },
    {
        "family_id": "FAM_AGRI_DRIP_IRRIGATION",
        "sector": "Agriculture,Rural & Environment",
        "category": "Agriculture,Rural & Environment",
        "persona": "FARMER",
        "states": ["Gujarat", "Rajasthan", "Maharashtra", "Tamil Nadu", "Karnataka"],
        "age_range": (25, 62),
        "income_range": (40000, 200000),
        "is_student": 0,
        "is_farmer": 1,
        "docs": "AADHAAR,FARMER_LAND_RECORD",
        "query_templates": [
            "Subsidy for installing micro drip irrigation system and sprinkler in farm land",
            "Need water conservation subsidy for drip irrigation pipe installation on farm",
            "Agricultural tube well and micro irrigation subsidy scheme for dry land farmers",
            "Financial support for farm pond and drip irrigation installation",
        ],
    },

    # 3. Women & Child Development
    {
        "family_id": "FAM_WOMEN_MATERNITY_BENEFIT",
        "sector": "Women and Child",
        "category": "Women and Child",
        "persona": "INDIVIDUAL",
        "states": ["Tamil Nadu", "Gujarat", "Madhya Pradesh", "Uttarakhand", "Odisha"],
        "age_range": (19, 35),
        "income_range": (25000, 120000),
        "is_student": 0,
        "is_farmer": 0,
        "docs": "AADHAAR,BANK_PASSBOOK,INCOME_CERTIFICATE",
        "query_templates": [
            "Maternity financial assistance and nutritional support for pregnant mother",
            "Government cash benefit scheme for first institutional delivery of pregnant women",
            "Mother and child welfare cash incentive and nutritional food aid",
            "Financial aid for newborn girl child and pregnant mother healthcare",
        ],
    },
    {
        "family_id": "FAM_WOMEN_SELF_HELP_LOAN",
        "sector": "Social welfare & Empowerment, Women and Child",
        "category": "Social welfare & Empowerment, Women and Child",
        "persona": "INDIVIDUAL",
        "states": ["Tamil Nadu", "Andhra Pradesh", "Kerala", "Maharashtra", "West Bengal"],
        "age_range": (24, 52),
        "income_range": (40000, 160000),
        "is_student": 0,
        "is_farmer": 0,
        "docs": "AADHAAR,BANK_PASSBOOK",
        "query_templates": [
            "Revolving fund and low interest bank loan for women self help group SHG",
            "Women micro enterprise loan and livelihood subsidy for self help group members",
            "Financial loan assistance for rural women starting small home business",
            "Subsidized loan for women collective self employment and cottage industry",
        ],
    },
    {
        "family_id": "FAM_WOMEN_WIDOW_SUPPORT",
        "sector": "Social welfare & Empowerment",
        "category": "Social welfare & Empowerment",
        "persona": "INDIVIDUAL",
        "states": ["Tamil Nadu", "Madhya Pradesh", "Rajasthan", "Haryana", "Bihar"],
        "age_range": (35, 65),
        "income_range": (15000, 80000),
        "is_student": 0,
        "is_farmer": 0,
        "docs": "AADHAAR,INCOME_CERTIFICATE,BANK_PASSBOOK",
        "query_templates": [
            "Monthly pension support for destitute widow with two school children",
            "Widow pension scheme and livelihood grant for single destitute women",
            "Financial assistance for rehabilitation and monthly maintenance of widows",
            "Destitute women pension and free ration support scheme",
        ],
    },

    # 4. Social Welfare & Housing
    {
        "family_id": "FAM_HOUSING_PMAY",
        "sector": "Housing & Shelter",
        "category": "Housing & Shelter",
        "persona": "FAMILY",
        "states": ["Madhya Pradesh", "Uttar Pradesh", "Bihar", "Tamil Nadu", "Gujarat"],
        "age_range": (28, 58),
        "income_range": (30000, 150000),
        "is_student": 0,
        "is_farmer": 0,
        "docs": "AADHAAR,INCOME_CERTIFICATE,BANK_PASSBOOK",
        "query_templates": [
            "Financial grant for constructing pucca house under rural housing scheme",
            "Subsidized housing assistance for homeless BPL rural families",
            "Financial aid to build concrete house for low income rural household",
            "Housing subsidy grant for poor family living in kutchha hut",
        ],
    },
    {
        "family_id": "FAM_OLD_AGE_PENSION",
        "sector": "Social welfare & Empowerment",
        "category": "Social welfare & Empowerment",
        "persona": "INDIVIDUAL",
        "states": ["Tamil Nadu", "Gujarat", "Kerala", "Uttarakhand", "Punjab"],
        "age_range": (62, 78),
        "income_range": (10000, 75000),
        "is_student": 0,
        "is_farmer": 0,
        "docs": "AADHAAR,BANK_PASSBOOK",
        "query_templates": [
            "Old age monthly pension assistance for senior citizen aged above 60 years",
            "Senior citizen pension scheme for elderly person with no family income",
            "Monthly financial allowance for destitute old age senior citizens",
            "Maintenance pension for poor elderly citizens living alone",
        ],
    },
    {
        "family_id": "FAM_DISABILITY_PENSION",
        "sector": "Social welfare & Empowerment",
        "category": "Social welfare & Empowerment",
        "persona": "INDIVIDUAL",
        "states": ["Tamil Nadu", "Maharashtra", "Madhya Pradesh", "Gujarat", "West Bengal"],
        "age_range": (20, 60),
        "income_range": (15000, 90000),
        "is_student": 0,
        "is_farmer": 0,
        "docs": "AADHAAR,BANK_PASSBOOK,INCOME_CERTIFICATE",
        "query_templates": [
            "Disability pension and assistive aid grant for person with physical disability",
            "Monthly financial pension support for handicapped person divyangjan",
            "Assistance scheme for purchasing motorized tricycle and hearing aid for disabled",
            "Divyang disability pension for severely physically challenged citizens",
        ],
    },

    # 5. Employment, Skills & Micro-Enterprise
    {
        "family_id": "FAM_SKILL_APPRENTICESHIP",
        "sector": "Skills & Employment",
        "category": "Skills & Employment",
        "persona": "STUDENT",
        "states": ["Tamil Nadu", "Gujarat", "Haryana", "Karnataka", "Maharashtra"],
        "age_range": (18, 27),
        "income_range": (40000, 180000),
        "is_student": 1,
        "is_farmer": 0,
        "docs": "AADHAAR,STUDENT_CERTIFICATE",
        "query_templates": [
            "Free vocational skill training with monthly stipend and job placement",
            "Youth technical apprenticeship and employment training scheme",
            "Industrial training institute ITI pass student skill upgrade and placement",
            "Skill development scheme for unemployed youth seeking technical job",
        ],
    },
    {
        "family_id": "FAM_MUDRA_MICRO_LOAN",
        "sector": "Business & Entrepreneurship",
        "category": "Business & Entrepreneurship",
        "persona": "ENTREPRENEUR",
        "states": ["Gujarat", "Tamil Nadu", "Maharashtra", "Uttar Pradesh", "Rajasthan"],
        "age_range": (23, 50),
        "income_range": (70000, 350000),
        "is_student": 0,
        "is_farmer": 0,
        "docs": "AADHAAR,BANK_PASSBOOK",
        "query_templates": [
            "Collateral free business loan to start small grocery shop or retail store",
            "Micro enterprise loan under Mudra scheme for working capital funding",
            "Financial credit loan for expanding small enterprise and buying raw materials",
            "Government subsidized loan for self employed shopkeeper and entrepreneur",
        ],
    },
    {
        "family_id": "FAM_ARTISAN_HANDICRAFT",
        "sector": "Sports & Culture",
        "category": "Sports & Culture",
        "persona": "ARTISAN",
        "states": ["Rajasthan", "Gujarat", "Tamil Nadu", "Odisha", "Jammu and Kashmir"],
        "age_range": (25, 60),
        "income_range": (35000, 140000),
        "is_student": 0,
        "is_farmer": 0,
        "docs": "AADHAAR,BANK_PASSBOOK",
        "query_templates": [
            "Tool kit grant and marketing subsidy for traditional handicraft artisan",
            "Financial assistance for traditional handloom weaver and artisan cluster",
            "Weaver working capital subsidy and modern handloom equipment grant",
            "Artisan identity card and market exposure financial grant",
        ],
    },
]


def generate_scenarios(seed: int = RANDOM_SEED) -> List[CitizenScenario]:
    """
    Generate synthetic citizen scenarios.
    Each family generates 4 workflow queries across varying states and demographics.
    """
    random.seed(seed)
    np.random.seed(seed)

    scenarios = []
    workflow_id_counter = 1

    for fam in SCENARIO_FAMILIES:
        family_id = fam["family_id"]
        templates = fam["query_templates"]
        states = fam["states"]
        age_low, age_high = fam["age_range"]
        inc_low, inc_high = fam["income_range"]

        for i, query_text in enumerate(templates):
            state = states[i % len(states)]
            age = random.randint(age_low, age_high)
            income = round(random.uniform(inc_low, inc_high), -2)
            # 5% chance of missing income to test missingness flag
            income_missing = 1 if random.random() < 0.05 else 0
            if income_missing:
                income = -1.0

            sc = CitizenScenario(
                workflow_id=workflow_id_counter,
                scenario_family_id=family_id,
                sector=fam["sector"],
                query_text=query_text,
                intent_category=fam["category"],
                intent_persona=fam["persona"],
                citizen_state=state,
                citizen_age=age,
                citizen_income=income,
                citizen_income_missing=income_missing,
                citizen_is_student=fam["is_student"],
                citizen_is_farmer=fam["is_farmer"],
                citizen_held_docs=fam["docs"],
            )
            scenarios.append(sc)
            workflow_id_counter += 1

    return scenarios


def sample_candidates_for_query(
    scenario: CitizenScenario,
    schemes_df: pd.DataFrame,
    k_candidates: int = 20,
    seed: int = RANDOM_SEED,
) -> pd.DataFrame:
    """
    Sample exactly k_candidates schemes for a citizen query:
    - 5 in-category same-state / Central schemes (likely high/medium relevance)
    - 5 in-category different-state schemes (tests jurisdiction gating)
    - 5 adjacent/general welfare schemes (tests moderate relevance)
    - 5 hard negatives from totally disjoint sectors (tests Grade 0 disqualification)
    """
    rng = random.Random(seed + scenario.workflow_id)

    cat = scenario.intent_category
    state = scenario.citizen_state

    # Subsets
    in_cat_valid_state = schemes_df[
        (schemes_df["scheme_category"].str.contains(cat[:10], case=False, na=False)) &
        (schemes_df["scheme_state"].isin([state, "All India"]))
    ]
    in_cat_diff_state = schemes_df[
        (schemes_df["scheme_category"].str.contains(cat[:10], case=False, na=False)) &
        (~schemes_df["scheme_state"].isin([state, "All India"]))
    ]
    broad_schemes = schemes_df[
        schemes_df["scheme_category"].str.contains("Social welfare|General|Individual", case=False, na=False)
    ]
    disjoint_schemes = schemes_df[
        ~schemes_df["scheme_category"].str.contains(cat[:8], case=False, na=False)
    ]

    selected_ids = []

    def sample_from_df(sub_df, n):
        if len(sub_df) == 0:
            return []
        avail = [x for x in sub_df["scheme_id"].tolist() if x not in selected_ids]
        k = min(n, len(avail))
        return rng.sample(avail, k) if k > 0 else []

    # 1. 6 top sector matches in valid state
    s1 = sample_from_df(in_cat_valid_state, 6)
    selected_ids.extend(s1)

    # 2. 4 sector matches in different state (interstate test)
    s2 = sample_from_df(in_cat_diff_state, 4)
    selected_ids.extend(s2)

    # 3. 5 broad welfare schemes
    s3 = sample_from_df(broad_schemes, 5)
    selected_ids.extend(s3)

    # 4. Fill remainder up to k_candidates with disjoint negatives
    needed = k_candidates - len(selected_ids)
    s4 = sample_from_df(disjoint_schemes, needed)
    selected_ids.extend(s4)

    # Fallback if catalog distribution doesn't fill
    if len(selected_ids) < k_candidates:
        remaining_all = [x for x in schemes_df["scheme_id"].tolist() if x not in selected_ids]
        fill = rng.sample(remaining_all, k_candidates - len(selected_ids))
        selected_ids.extend(fill)

    # Return exactly k_candidates in deterministic order
    sampled_df = schemes_df[schemes_df["scheme_id"].isin(selected_ids[:k_candidates])].copy()
    return sampled_df


if __name__ == "__main__":
    from db import fetch_all_schemes

    scenarios = generate_scenarios()
    print(f"Generated {len(scenarios)} scenarios across {len(set(s.scenario_family_id for s in scenarios))} families.")
    schemes = fetch_all_schemes()
    candidates = sample_candidates_for_query(scenarios[0], schemes, k_candidates=20)
    print(f"Sampled {len(candidates)} candidate schemes for Scenario 1:")
    print(candidates[["scheme_id", "scheme_name", "scheme_category", "scheme_state"]].head(5))
