"""
Model Training Module.
Trains LightGBM LambdaRank models with scenario-family group splitting
and baseline heuristic comparisons according to DATASET_DESIGN.md.
"""

import os
import json
import logging
from typing import List, Tuple, Dict
import numpy as np
import pandas as pd
import joblib
from sklearn.model_selection import GroupShuffleSplit
from sklearn.preprocessing import OrdinalEncoder
import lightgbm as lgb

from src.metrics import evaluate_query_ranking, aggregate_metrics

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

DATASET_CSV = "data/beneficiary_scheme_training_set.csv"
MODEL_DIR = "models"
SPLIT_CACHE = "data/train_val_test_splits.json"

CATEGORICAL_COLS = [
    "citizen_state",
    "scheme_category",
    "scheme_state",
    "scheme_level",
    "scheme_beneficiary_role",
    "income_cap_status",
    "age_min_status",
    "age_max_status",
    "docs_status",
]

NUMERIC_COLS = [
    "citizen_age",
    "citizen_income_missing",
    "citizen_is_student",
    "citizen_is_farmer",
    "state_match_flag",
    "category_match_flag",
    "persona_match_flag",
    "income_margin_normalized",
    "age_in_bounds_flag",
    "doc_readiness_ratio",
]


def prepare_group_splits(df: pd.DataFrame, seed: int = 42) -> Tuple[pd.DataFrame, pd.DataFrame, pd.DataFrame]:
    """
    Split dataset strictly at the scenario_family_id level (70% Train, 15% Val, 15% Test).
    """
    unique_fams = df["scenario_family_id"].unique()
    rng = np.random.RandomState(seed)
    shuffled_fams = list(unique_fams)
    rng.shuffle(shuffled_fams)

    n_fams = len(shuffled_fams)
    n_train = int(0.70 * n_fams)
    n_val = int(0.15 * n_fams)

    train_fams = set(shuffled_fams[:n_train])
    val_fams = set(shuffled_fams[n_train:n_train + n_val])
    test_fams = set(shuffled_fams[n_train + n_val:])

    df_train = df[df["scenario_family_id"].isin(train_fams)].sort_values(by="workflow_id").copy()
    df_val = df[df["scenario_family_id"].isin(val_fams)].sort_values(by="workflow_id").copy()
    df_test = df[df["scenario_family_id"].isin(test_fams)].sort_values(by="workflow_id").copy()

    logger.info(f"Split by Scenario Family: Train={len(train_fams)}, Val={len(val_fams)}, Test={len(test_fams)}")
    logger.info(f"Rows: Train={len(df_train)}, Val={len(df_val)}, Test={len(df_test)}")

    # Verify zero family overlap
    assert len(train_fams.intersection(val_fams)) == 0, "Leakage: Train/Val family overlap!"
    assert len(train_fams.intersection(test_fams)) == 0, "Leakage: Train/Test family overlap!"
    assert len(val_fams.intersection(test_fams)) == 0, "Leakage: Val/Test family overlap!"

    # Save split metadata
    split_meta = {
        "train_families": list(train_fams),
        "val_families": list(val_fams),
        "test_families": list(test_fams),
        "train_queries": list(df_train["workflow_id"].unique().tolist()),
        "val_queries": list(df_val["workflow_id"].unique().tolist()),
        "test_queries": list(df_test["workflow_id"].unique().tolist()),
    }
    with open(SPLIT_CACHE, "w") as f:
        json.dump(split_meta, f, indent=2)

    return df_train, df_val, df_test


def encode_features(
    df_train: pd.DataFrame,
    df_val: pd.DataFrame,
    df_test: pd.DataFrame,
) -> Tuple[pd.DataFrame, pd.DataFrame, pd.DataFrame, OrdinalEncoder]:
    """
    Fit categorical encoder strictly on df_train and transform all splits.
    """
    encoder = OrdinalEncoder(handle_unknown="use_encoded_value", unknown_value=-1)
    df_train_enc = df_train.copy()
    df_val_enc = df_val.copy()
    df_test_enc = df_test.copy()

    df_train_enc[CATEGORICAL_COLS] = encoder.fit_transform(df_train[CATEGORICAL_COLS].astype(str))
    df_val_enc[CATEGORICAL_COLS] = encoder.transform(df_val[CATEGORICAL_COLS].astype(str))
    df_test_enc[CATEGORICAL_COLS] = encoder.transform(df_test[CATEGORICAL_COLS].astype(str))

    return df_train_enc, df_val_enc, df_test_enc, encoder


def evaluate_heuristic_baseline(df_test: pd.DataFrame) -> Dict[str, float]:
    """
    Evaluate heuristic teacher baseline: sorts by weighted sum of similarity and match flags.
    """
    query_metrics = []
    for q_id, group in df_test.groupby("workflow_id"):
        actual_labels = group["relevance_grade"].tolist()
        heuristic_scores = (
            0.6 * group["semantic_similarity"] +
            0.2 * group["state_match_flag"] +
            0.2 * group["category_match_flag"]
        ).tolist()
        m = evaluate_query_ranking(actual_labels, heuristic_scores, k=5)
        query_metrics.append(m)
    return aggregate_metrics(query_metrics)


def train_lightgbm_ranker(
    df_train: pd.DataFrame,
    df_val: pd.DataFrame,
    feature_cols: List[str],
    variant_name: str,
) -> lgb.LGBMRanker:
    """
    Train LightGBM LambdaRank model on grouped queries.
    """
    # Group counts
    train_groups = df_train.groupby("workflow_id").size().tolist()
    val_groups = df_val.groupby("workflow_id").size().tolist()

    X_train = df_train[feature_cols]
    y_train = df_train["relevance_grade"].astype(int)

    X_val = df_val[feature_cols]
    y_val = df_val["relevance_grade"].astype(int)

    logger.info(f"Training {variant_name}: Features={len(feature_cols)}, TrainGroups={len(train_groups)}, ValGroups={len(val_groups)}")

    model = lgb.LGBMRanker(
        objective="lambdarank",
        metric="ndcg",
        eval_at=[1, 3, 5],
        n_estimators=100,
        learning_rate=0.05,
        num_leaves=15,
        min_child_samples=5,
        random_state=42,
        verbosity=-1,
    )

    model.fit(
        X_train,
        y_train,
        group=train_groups,
        eval_set=[(X_val, y_val)],
        eval_group=[val_groups],
        callbacks=[lgb.early_stopping(stopping_rounds=15, verbose=False)],
    )

    return model


def main():
    logger.info("=== STEP 1: LOAD PREPARED DATASET ===")
    df = pd.read_csv(DATASET_CSV)
    logger.info(f"Loaded {len(df)} pairwise records.")

    logger.info("=== STEP 2: GROUP-BASED SPLITTING ===")
    df_train, df_val, df_test = prepare_group_splits(df, seed=42)

    logger.info("=== STEP 3: CATEGORICAL ENCODING ===")
    df_train_enc, df_val_enc, df_test_enc, encoder = encode_features(df_train, df_val, df_test)

    os.makedirs(MODEL_DIR, exist_ok=True)
    joblib.dump(encoder, os.path.join(MODEL_DIR, "preprocessing_pipeline.joblib"))

    logger.info("=== STEP 4: DEFINE FEATURE VARIANTS ===")
    # Variant A: Full Hybrid (Tabular + Semantic Similarity)
    features_variant_a = NUMERIC_COLS + ["semantic_similarity"] + CATEGORICAL_COLS

    # Variant B: Residual Tabular (Tabular Only - Ablation without raw cosine similarity)
    features_variant_b = NUMERIC_COLS + CATEGORICAL_COLS

    logger.info("=== STEP 5: TRAIN VARIANT A (HYBRID RANKER) ===")
    model_hybrid = train_lightgbm_ranker(df_train_enc, df_val_enc, features_variant_a, "Variant A (Hybrid)")
    joblib.dump(model_hybrid, os.path.join(MODEL_DIR, "lightgbm_ranker_hybrid.joblib"))

    logger.info("=== STEP 6: TRAIN VARIANT B (RESIDUAL TABULAR RANKER) ===")
    model_residual = train_lightgbm_ranker(df_train_enc, df_val_enc, features_variant_b, "Variant B (Residual Tabular)")
    joblib.dump(model_residual, os.path.join(MODEL_DIR, "lightgbm_ranker_residual.joblib"))

    # Save feature names
    with open(os.path.join(MODEL_DIR, "feature_names.json"), "w") as f:
        json.dump({
            "variant_a_hybrid": features_variant_a,
            "variant_b_residual": features_variant_b,
        }, f, indent=2)

    logger.info("=== STEP 7: EVALUATE HEURISTIC TEACHER BASELINE ON TEST SET ===")
    baseline_metrics = evaluate_heuristic_baseline(df_test)
    logger.info(f"Heuristic Baseline Results on Test Split: {baseline_metrics}")

    logger.info("=== TRAINING COMPLETE: Models serialized to models/ ===")


if __name__ == "__main__":
    main()
