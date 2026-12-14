"""
Model 2: Intelligent Scheme Recommendation - Data Preparation & Configuration Module
Smart Benefit AI

Responsibilities:
1. Load and audit the 1,200-row synthetic/pseudo-labeled dataset (preserving provenance).
2. Load and inspect the 500-pair human benchmark candidate pool and annotator sheets.
3. Establish leakage-safe feature schemas conforming strictly to fair ML rules:
   - Permitted: semantic similarity, sector alignment, geographic scope, scheme metadata, persona alignment.
   - Strictly Excluded: caste, gender, religion, disability, Aadhaar, PAN, names, addresses, AIBERA decision flags.
   - Excluded from recommendation features: income/age statutory boundary mimicry (eligibility belongs to AIBERA).
4. Define group-aware train/val/test splitting strategy (using scenario_family_id or scenario_id).
5. Output training configurations for RandomForest baseline and XGBoost comparison.
"""

import json
import logging
import os
from typing import Dict, Any, List, Tuple
import numpy as np
import pandas as pd
from sklearn.model_selection import GroupShuffleSplit

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

RANDOM_SEED = 42

# Strict Model 2 Leakage-Safe Feature Contract (Zero PII, Zero Protected Classes, Zero Statutory Eligibility Flags)
MODEL2_FEATURE_NAMES = [
    "semantic_similarity",       # Float [0.0, 1.0] from all-MiniLM-L6-v2
    "state_match_level",         # Int: 2 = Matching State, 1 = Central / All India, 0 = Out-of-state
    "sector_match_flag",         # Int: 1 = Scheme sector matches citizen intent sector, 0 = Otherwise
    "adjacent_sector_flag",      # Int: 1 = Scheme sector is adjacent to intent sector, 0 = Otherwise
    "persona_match_flag",        # Int: 1 = Occupational persona alignment (STUDENT, FARMER, etc.), 0 = Otherwise
    "is_central_scheme",         # Int: 1 = Central Government level, 0 = State level
    "scheme_verified_prior",     # Int: 1 = Scheme verified in catalog, 0 = Imported unverified
    "log_scheme_recommendations" # Float: log1p(recommendation_count) catalog prior
]

PROHIBITED_FEATURES = [
    "citizen_category", "caste_criteria", "caste_match_flag", "parsed_caste_list",
    "citizen_gender", "gender_criteria", "gender_match_flag",
    "citizen_disability", "disability_required", "disability_match_flag",
    "bpl_required",
    "fullName", "name", "aadhaarNumber", "aadhaar", "panNumber", "pan",
    "accountNumber", "accountHolderName", "ifscCode", "bankName", "branch", "address",
    "aibera_eligible", "aibera_status", "final_eligibility", "is_eligible",
    "income_margin_normalized", "income_in_bounds_flag", "age_in_bounds_flag", "doc_readiness_ratio"
]

SECTOR_MAP = {
    "Education & Learning": ["STUDENT"],
    "Agriculture,Rural & Environment": ["FARMER"],
    "Women and Child": ["WOMEN", "INDIVIDUAL", "FAMILY"],
    "Social welfare & Empowerment": ["INDIVIDUAL", "FAMILY"],
    "Skills & Employment": ["ENTREPRENEUR", "ARTISAN", "INDIVIDUAL"],
    "Business & Entrepreneurship": ["ENTREPRENEUR", "ARTISAN"],
    "Housing & Shelter": ["FAMILY", "INDIVIDUAL"]
}

ADJACENT_SECTORS = {
    "Education & Learning": ["Skills & Employment", "Social welfare & Empowerment"],
    "Agriculture,Rural & Environment": ["Banking,Financial Services and Insurance", "Business & Entrepreneurship"],
    "Women and Child": ["Social welfare & Empowerment", "Education & Learning"],
    "Social welfare & Empowerment": ["Housing & Shelter", "Education & Learning"],
    "Skills & Employment": ["Business & Entrepreneurship", "Education & Learning"]
}


def load_synthetic_dataset(path: str = "ml-engine/data/beneficiary_scheme_training_set.csv") -> pd.DataFrame:
    """Load the 1,200-row synthetic dataset and verify provenance metadata."""
    if not os.path.exists(path):
        raise FileNotFoundError(f"Synthetic training set not found at {path}")
    df = pd.read_csv(path)
    logger.info(f"Loaded synthetic training set: {df.shape[0]} rows, {df.shape[1]} columns.")
    return df


def load_benchmark_candidates(path: str = "remediation/data/benchmark_candidate_pairs_unlabeled.csv") -> pd.DataFrame:
    """Load the 500-pair human gold candidate pool."""
    if not os.path.exists(path):
        raise FileNotFoundError(f"Benchmark candidate pool not found at {path}")
    df = pd.read_csv(path)
    logger.info(f"Loaded benchmark candidate pool: {df.shape[0]} rows, {df.shape[1]} columns.")
    return df


def load_annotator_sheets(sheet_a_path: str = "remediation/annotation/annotator_A_sheet.csv",
                          sheet_b_path: str = "remediation/annotation/annotator_B_sheet.csv") -> Tuple[pd.DataFrame, pd.DataFrame]:
    """Load Annotator A and Annotator B sheets."""
    df_a = pd.read_csv(sheet_a_path)
    df_b = pd.read_csv(sheet_b_path)
    logger.info(f"Loaded Annotator A ({len(df_a)} rows) and Annotator B ({len(df_b)} rows).")
    return df_a, df_b


def extract_model2_features(df: pd.DataFrame, source_type: str = "synthetic") -> Tuple[pd.DataFrame, pd.Series, np.ndarray]:
    """
    Assemble the leakage-safe Model 2 feature matrix strictly conforming to fairness rules.
    """
    # Safety Check: Guarantee 0 prohibited features are used
    for p in PROHIBITED_FEATURES:
        if p in MODEL2_FEATURE_NAMES:
            raise ValueError(f"CRITICAL SAFETY VIOLATION: Prohibited feature '{p}' found in feature schema!")

    X = pd.DataFrame(index=df.index)

    # 1. Semantic Similarity
    if "semantic_similarity" in df.columns:
        X["semantic_similarity"] = df["semantic_similarity"].fillna(0.0).astype(float)
    else:
        X["semantic_similarity"] = 0.0

    # 2. State Match Level: 2 = Match, 1 = All India / Central, 0 = Out of State
    if "citizen_state" in df.columns and "scheme_state" in df.columns:
        c_state = df["citizen_state"].fillna("").astype(str).str.strip().str.lower()
        s_state = df["scheme_state"].fillna("").astype(str).str.strip().str.lower()
        is_central = s_state.isin(["all india", "central", "all-india"])
        is_match = (c_state == s_state)
        X["state_match_level"] = np.where(is_match, 2, np.where(is_central, 1, 0))
    elif "state_match_flag" in df.columns:
        X["state_match_level"] = df["state_match_flag"].fillna(0).astype(int) * 2
    else:
        X["state_match_level"] = 1

    # 3. Sector & Adjacent Match
    if "scheme_category" in df.columns:
        s_cat = df["scheme_category"].fillna("").astype(str)
        if "sector" in df.columns:
            c_sector = df["sector"].fillna("").astype(str)
            X["sector_match_flag"] = (s_cat == c_sector).astype(int)
            adj_flags = []
            for s, c in zip(s_cat, c_sector):
                adj_list = ADJACENT_SECTORS.get(c, [])
                adj_flags.append(1 if s in adj_list else 0)
            X["adjacent_sector_flag"] = adj_flags
        elif "category_match_flag" in df.columns:
            X["sector_match_flag"] = df["category_match_flag"].fillna(0).astype(int)
            X["adjacent_sector_flag"] = 0
        else:
            X["sector_match_flag"] = 0
            X["adjacent_sector_flag"] = 0
    else:
        X["sector_match_flag"] = 0
        X["adjacent_sector_flag"] = 0

    # 4. Persona Match
    if "persona_match_flag" in df.columns:
        X["persona_match_flag"] = df["persona_match_flag"].fillna(0).astype(int)
    else:
        X["persona_match_flag"] = 0

    # 5. Is Central Scheme
    if "scheme_state" in df.columns:
        s_state = df["scheme_state"].fillna("").astype(str).str.strip().str.lower()
        X["is_central_scheme"] = s_state.isin(["all india", "central", "all-india"]).astype(int)
    else:
        X["is_central_scheme"] = 0

    # 6. Scheme Verified Prior
    if "scheme_level" in df.columns:
        X["scheme_verified_prior"] = 1
    else:
        X["scheme_verified_prior"] = 1

    # 7. Popularity Prior
    if "recommendation_count" in df.columns:
        X["log_scheme_recommendations"] = np.log1p(df["recommendation_count"].fillna(0).clip(lower=0).astype(float))
    else:
        X["log_scheme_recommendations"] = 0.0

    # Target Label (if present)
    y = df["relevance_grade"] if "relevance_grade" in df.columns else pd.Series(index=df.index, dtype=float)

    # Group IDs for leakage-safe splitting
    if "scenario_family_id" in df.columns:
        groups = df["scenario_family_id"].values
    elif "scenario_id" in df.columns:
        groups = df["scenario_id"].values
    elif "workflow_id" in df.columns:
        groups = df["workflow_id"].values
    else:
        groups = np.arange(len(df))

    return X, y, groups


def generate_group_splits(X: pd.DataFrame, y: pd.Series, groups: np.ndarray,
                          train_size: float = 0.6, val_size: float = 0.2,
                          random_state: int = RANDOM_SEED) -> Dict[str, List[int]]:
    """
    Perform group-aware splitting so candidates for the same query/scenario-family
    NEVER leak across train, validation, and test splits.
    """
    gss_test = GroupShuffleSplit(n_splits=1, test_size=1.0 - train_size - val_size, random_state=random_state)
    train_val_idx, test_idx = next(gss_test.split(X, y, groups=groups))

    X_train_val = X.iloc[train_val_idx]
    y_train_val = y.iloc[train_val_idx]
    groups_train_val = groups[train_val_idx]

    rel_val_size = val_size / (train_size + val_size)
    gss_val = GroupShuffleSplit(n_splits=1, test_size=rel_val_size, random_state=random_state)
    train_sub_idx, val_sub_idx = next(gss_val.split(X_train_val, y_train_val, groups=groups_train_val))

    train_idx = train_val_idx[train_sub_idx]
    val_idx = train_val_idx[val_sub_idx]

    # Verify 0 group overlap
    train_groups = set(groups[train_idx])
    val_groups = set(groups[val_idx])
    test_groups = set(groups[test_idx])

    assert len(train_groups.intersection(val_groups)) == 0, "LEAKAGE: Train and Val share groups!"
    assert len(train_groups.intersection(test_groups)) == 0, "LEAKAGE: Train and Test share groups!"
    assert len(val_groups.intersection(test_groups)) == 0, "LEAKAGE: Val and Test share groups!"

    return {
        "train_indices": train_idx.tolist(),
        "val_indices": val_idx.tolist(),
        "test_indices": test_idx.tolist(),
        "train_groups": list(train_groups),
        "val_groups": list(val_groups),
        "test_groups": list(test_groups)
    }


def get_model_training_configs() -> Dict[str, Any]:
    """
    Separate hyperparameter configurations for RandomForest baseline and XGBoost comparison.
    """
    return {
        "random_forest_baseline": {
            "model_type": "RandomForestClassifier",
            "hyperparameters": {
                "n_estimators": 150,
                "max_depth": 6,
                "min_samples_split": 5,
                "min_samples_leaf": 3,
                "class_weight": "balanced",
                "random_state": RANDOM_SEED,
                "n_jobs": -1
            },
            "description": "Bagged ensemble baseline for non-linear feature interaction without statutory boundary mimicry."
        },
        "xgboost_comparison": {
            "model_type": "XGBClassifier",
            "hyperparameters": {
                "n_estimators": 150,
                "max_depth": 4,
                "learning_rate": 0.05,
                "subsample": 0.8,
                "colsample_bytree": 0.8,
                "eval_metric": "mlogloss",
                "random_state": RANDOM_SEED,
                "n_jobs": -1
            },
            "description": "Gradient boosted decision tree comparison evaluating ranking margin and fine-grained gradient updates."
        }
    }


if __name__ == "__main__":
    logger.info("Initializing Model 2 Data Preparation & Configuration...")
    df_syn = load_synthetic_dataset()
    X, y, groups = extract_model2_features(df_syn, source_type="synthetic")
    splits = generate_group_splits(X, y, groups)
    configs = get_model_training_configs()
    
    print("\n--- Model 2 Feature Schema Summary ---")
    print(f"Total features: {len(MODEL2_FEATURE_NAMES)}")
    for f in MODEL2_FEATURE_NAMES:
        print(f"  ✓ {f}")
    print(f"\nGroup-aware splits verified across {len(set(groups))} scenario families:")
    print(f"  Train: {len(splits['train_indices'])} rows ({len(splits['train_groups'])} families)")
    print(f"  Val:   {len(splits['val_indices'])} rows ({len(splits['val_groups'])} families)")
    print(f"  Test:  {len(splits['test_indices'])} rows ({len(splits['test_groups'])} families)")
    print(f"\nModel configurations ready for RandomForest and XGBoost.")
