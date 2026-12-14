"""
Model 2 Training Pipeline: Intelligent Scheme Recommendation
Smart Benefit AI - Phase 2 Implementation

Trains, evaluates, and compares:
1. RandomForestClassifier (Baseline)
2. XGBClassifier (Comparison)

Dataset: ml-engine/data/beneficiary_scheme_training_set.csv (1,200 pairwise records)
Grouping: Group-aware splitting by scenario_family_id (Train: 9, Val: 3, Test: 3)
Features: 8 approved fairness-compliant features from model2_data_prep.py
Imbalance handling: Balanced class weights / sample weights (Zero SMOTE, Zero synthetic oversampling)

Preservation Safeguards:
- Preserves existing Model 1 embeddings and catalog cache.
- Preserves existing LightGBM artifacts (saves to distinct filenames).
- Disclaims synthetic teacher-distillation nature of labels; zero real-world accuracy claims.
"""

import json
import logging
import os
import sys
from typing import Dict, Any, List, Tuple
import joblib
import numpy as np
import pandas as pd
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import classification_report, confusion_matrix, f1_score
from sklearn.utils.class_weight import compute_sample_weight
import xgboost as xgb

# Add ml-engine/src to path
sys.path.append(os.path.join(os.path.dirname(__file__), "src"))
from model2_data_prep import (
    MODEL2_FEATURE_NAMES,
    load_synthetic_dataset,
    extract_model2_features,
    generate_group_splits,
    get_model_training_configs,
    RANDOM_SEED
)
from metrics import dcg_at_k, ndcg_at_k, precision_at_k

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)


def compute_mrr_at_k(ranked_labels: List[int], k: int = 5, relevance_threshold: int = 1) -> float:
    """Mean Reciprocal Rank: reciprocal of the rank position of the first relevant item."""
    for i, rel in enumerate(ranked_labels[:k]):
        if rel >= relevance_threshold:
            return 1.0 / (i + 1)
    return 0.0


def evaluate_ranking_metrics_by_query(
    df_subset: pd.DataFrame,
    predicted_relevance_scores: np.ndarray,
    query_col: str = "workflow_id"
) -> Dict[str, float]:
    """
    Evaluate grouped ranking metrics (NDCG@3, NDCG@5, P@1, P@3, MRR) across queries.
    """
    df_eval = df_subset.copy()
    df_eval["pred_score"] = predicted_relevance_scores
    
    ndcg3_list = []
    ndcg5_list = []
    p1_list = []
    p3_list = []
    mrr_list = []

    for q_id, group in df_eval.groupby(query_col):
        actual_labels = group["relevance_grade"].tolist()
        pred_scores = group["pred_score"].tolist()
        
        # Rank actual labels by predicted scores descending
        ranked_indices = np.argsort(pred_scores)[::-1]
        ranked_labels = [actual_labels[i] for i in ranked_indices]
        
        ndcg3_list.append(ndcg_at_k(ranked_labels, k=3))
        ndcg5_list.append(ndcg_at_k(ranked_labels, k=5))
        p1_list.append(precision_at_k(ranked_labels, k=1, relevance_threshold=1))
        p3_list.append(precision_at_k(ranked_labels, k=3, relevance_threshold=1))
        mrr_list.append(compute_mrr_at_k(ranked_labels, k=5, relevance_threshold=1))

    return {
        "mean_ndcg_at_3": round(float(np.mean(ndcg3_list)), 4),
        "mean_ndcg_at_5": round(float(np.mean(ndcg5_list)), 4),
        "mean_precision_at_1": round(float(np.mean(p1_list)), 4),
        "mean_precision_at_3": round(float(np.mean(p3_list)), 4),
        "mean_mrr": round(float(np.mean(mrr_list)), 4),
        "evaluated_queries_count": int(df_eval[query_col].nunique())
    }


def compute_expected_relevance_score(prob_matrix: np.ndarray) -> np.ndarray:
    """
    Compute continuous ranking score as expected relevance grade:
    E[y] = 0*P(y=0) + 1*P(y=1) + 2*P(y=2)
    """
    grades = np.array([0, 1, 2], dtype=float)
    if prob_matrix.shape[1] == 3:
        return np.dot(prob_matrix, grades)
    elif prob_matrix.shape[1] == 2:
        return prob_matrix[:, 1]
    return prob_matrix[:, 0]


def run_model2_training_pipeline() -> Dict[str, Any]:
    logger.info("Starting Model 2 Training & Evaluation Pipeline...")
    
    # 1. Load Dataset
    df = load_synthetic_dataset()
    logger.info(f"Loaded synthetic dataset: {df.shape[0]} rows across {df['workflow_id'].nunique()} queries.")
    
    # 2. Extract Features & Splits
    X, y, groups = extract_model2_features(df, source_type="synthetic")
    splits = generate_group_splits(X, y, groups, random_state=RANDOM_SEED)
    
    train_idx = splits["train_indices"]
    val_idx = splits["val_indices"]
    test_idx = splits["test_indices"]
    
    X_train, y_train = X.iloc[train_idx], y.iloc[train_idx]
    X_val, y_val = X.iloc[val_idx], y.iloc[val_idx]
    X_test, y_test = X.iloc[test_idx], y.iloc[test_idx]
    
    df_val = df.iloc[val_idx]
    df_test = df.iloc[test_idx]
    
    logger.info(f"Splits: Train={len(X_train)} rows ({len(splits['train_groups'])} families), "
                f"Val={len(X_val)} rows ({len(splits['val_groups'])} families), "
                f"Test={len(X_test)} rows ({len(splits['test_groups'])} families)")
    
    configs = get_model_training_configs()
    
    # =========================================================================
    # MODEL A: RandomForestClassifier (Baseline)
    # =========================================================================
    logger.info("Training Model A: RandomForestClassifier Baseline...")
    rf_cfg = configs["random_forest_baseline"]["hyperparameters"]
    rf_model = RandomForestClassifier(**rf_cfg)
    rf_model.fit(X_train, y_train)
    
    # RF Validation Inference
    rf_val_preds = rf_model.predict(X_val)
    rf_val_probs = rf_model.predict_proba(X_val)
    rf_val_scores = compute_expected_relevance_score(rf_val_probs)
    
    rf_val_macro_f1 = f1_score(y_val, rf_val_preds, average="macro")
    rf_val_cls_report = classification_report(y_val, rf_val_preds, output_dict=True, zero_division=0)
    rf_val_cm = confusion_matrix(y_val, rf_val_preds, labels=[0, 1, 2]).tolist()
    rf_val_ranking = evaluate_ranking_metrics_by_query(df_val, rf_val_scores)
    
    logger.info(f"RandomForest Validation Results: Macro F1={rf_val_macro_f1:.4f}, NDCG@5={rf_val_ranking['mean_ndcg_at_5']:.4f}")

    # =========================================================================
    # MODEL B: XGBClassifier (Comparison)
    # =========================================================================
    logger.info("Training Model B: XGBClassifier Comparison...")
    xgb_cfg = configs["xgboost_comparison"]["hyperparameters"]
    sample_weights = compute_sample_weight("balanced", y_train)
    
    xgb_model = xgb.XGBClassifier(**xgb_cfg)
    xgb_model.fit(X_train, y_train, sample_weight=sample_weights)
    
    # XGB Validation Inference
    xgb_val_preds = xgb_model.predict(X_val)
    xgb_val_probs = xgb_model.predict_proba(X_val)
    xgb_val_scores = compute_expected_relevance_score(xgb_val_probs)
    
    xgb_val_macro_f1 = f1_score(y_val, xgb_val_preds, average="macro")
    xgb_val_cls_report = classification_report(y_val, xgb_val_preds, output_dict=True, zero_division=0)
    xgb_val_cm = confusion_matrix(y_val, xgb_val_preds, labels=[0, 1, 2]).tolist()
    xgb_val_ranking = evaluate_ranking_metrics_by_query(df_val, xgb_val_scores)
    
    logger.info(f"XGBoost Validation Results: Macro F1={xgb_val_macro_f1:.4f}, NDCG@5={xgb_val_ranking['mean_ndcg_at_5']:.4f}")

    # =========================================================================
    # MODEL SELECTION (Based on Validation Data)
    # =========================================================================
    # Comparison criterion: Composite ranking performance (NDCG@5) and Macro F1
    rf_val_composite = (rf_val_ranking["mean_ndcg_at_5"] + rf_val_macro_f1) / 2.0
    xgb_val_composite = (xgb_val_ranking["mean_ndcg_at_5"] + xgb_val_macro_f1) / 2.0
    
    selected_name = "XGBClassifier" if xgb_val_composite >= rf_val_composite else "RandomForestClassifier"
    selected_model = xgb_model if selected_name == "XGBClassifier" else rf_model
    logger.info(f"Selected Champion Model: {selected_name} (Composite Validation Score: {max(xgb_val_composite, rf_val_composite):.4f})")

    # =========================================================================
    # HELD-OUT TEST EVALUATION (Evaluated ONCE on Held-Out Test Split)
    # =========================================================================
    logger.info(f"Evaluating Champion Model ({selected_name}) on Held-Out Test Groups...")
    test_preds = selected_model.predict(X_test)
    test_probs = selected_model.predict_proba(X_test)
    test_scores = compute_expected_relevance_score(test_probs)
    
    test_macro_f1 = f1_score(y_test, test_preds, average="macro")
    test_cls_report = classification_report(y_test, test_preds, output_dict=True, zero_division=0)
    test_cm = confusion_matrix(y_test, test_preds, labels=[0, 1, 2]).tolist()
    test_ranking = evaluate_ranking_metrics_by_query(df_test, test_scores)
    
    logger.info(f"Champion Test Results: Macro F1={test_macro_f1:.4f}, NDCG@5={test_ranking['mean_ndcg_at_5']:.4f}, P@1={test_ranking['mean_precision_at_1']:.4f}, MRR={test_ranking['mean_mrr']:.4f}")

    # Also evaluate Baseline on Test Split for strict comparative record
    rf_test_preds = rf_model.predict(X_test)
    rf_test_probs = rf_model.predict_proba(X_test)
    rf_test_scores = compute_expected_relevance_score(rf_test_probs)
    rf_test_macro_f1 = f1_score(y_test, rf_test_preds, average="macro")
    rf_test_ranking = evaluate_ranking_metrics_by_query(df_test, rf_test_scores)
    rf_test_cm = confusion_matrix(y_test, rf_test_preds, labels=[0, 1, 2]).tolist()

    # =========================================================================
    # SAVE NEW MODEL ARTIFACTS & METADATA (Never overwrite LightGBM)
    # =========================================================================
    models_dir = os.path.join(os.path.dirname(__file__), "models")
    os.makedirs(models_dir, exist_ok=True)
    
    rf_artifact_path = os.path.join(models_dir, "random_forest_recommender.joblib")
    xgb_artifact_path = os.path.join(models_dir, "xgboost_recommender.joblib")
    metadata_path = os.path.join(models_dir, "model2_recommender_metadata.json")
    
    logger.info(f"Saving RandomForest model to {rf_artifact_path}...")
    joblib.dump(rf_model, rf_artifact_path)
    
    logger.info(f"Saving XGBoost model to {xgb_artifact_path}...")
    joblib.dump(xgb_model, xgb_artifact_path)
    
    metadata = {
        "model_name": "SmartBenefit_Model2_SchemeRecommender",
        "provenance_statement": "SYNTHETIC TEACHER-DISTILLATION RESULTS. DO NOT CLAIM REAL-WORLD ACCURACY.",
        "dataset_name": "beneficiary_scheme_training_set.csv",
        "total_records": len(df),
        "feature_count": len(MODEL2_FEATURE_NAMES),
        "features_in_order": MODEL2_FEATURE_NAMES,
        "split_configuration": {
            "group_column": "scenario_family_id",
            "train_families": splits["train_groups"],
            "val_families": splits["val_groups"],
            "test_families": splits["test_groups"],
            "train_row_count": len(X_train),
            "val_row_count": len(X_val),
            "test_row_count": len(X_test)
        },
        "models_trained": {
            "random_forest_baseline": {
                "artifact": "random_forest_recommender.joblib",
                "hyperparameters": rf_cfg,
                "validation_metrics": {
                    "macro_f1": round(rf_val_macro_f1, 4),
                    "ranking": rf_val_ranking,
                    "confusion_matrix": rf_val_cm
                },
                "test_metrics": {
                    "macro_f1": round(rf_test_macro_f1, 4),
                    "ranking": rf_test_ranking,
                    "confusion_matrix": rf_test_cm
                }
            },
            "xgboost_comparison": {
                "artifact": "xgboost_recommender.joblib",
                "hyperparameters": xgb_cfg,
                "validation_metrics": {
                    "macro_f1": round(xgb_val_macro_f1, 4),
                    "ranking": xgb_val_ranking,
                    "confusion_matrix": xgb_val_cm
                },
                "test_metrics": {
                    "macro_f1": round(test_macro_f1 if selected_name == "XGBClassifier" else f1_score(y_test, xgb_model.predict(X_test), average="macro"), 4),
                    "ranking": test_ranking if selected_name == "XGBClassifier" else evaluate_ranking_metrics_by_query(df_test, compute_expected_relevance_score(xgb_model.predict_proba(X_test))),
                    "confusion_matrix": test_cm if selected_name == "XGBClassifier" else confusion_matrix(y_test, xgb_model.predict(X_test), labels=[0, 1, 2]).tolist()
                }
            }
        },
        "selected_champion_model": selected_name,
        "selected_model_held_out_test_results": {
            "macro_f1": round(test_macro_f1, 4),
            "ranking": test_ranking,
            "confusion_matrix": test_cm,
            "per_class_metrics": {
                "Grade_0": {
                    "precision": round(test_cls_report["0"]["precision"], 4),
                    "recall": round(test_cls_report["0"]["recall"], 4),
                    "f1": round(test_cls_report["0"]["f1-score"], 4),
                    "support": test_cls_report["0"]["support"]
                },
                "Grade_1": {
                    "precision": round(test_cls_report["1"]["precision"], 4),
                    "recall": round(test_cls_report["1"]["recall"], 4),
                    "f1": round(test_cls_report["1"]["f1-score"], 4),
                    "support": test_cls_report["1"]["support"]
                },
                "Grade_2": {
                    "precision": round(test_cls_report["2"]["precision"], 4),
                    "recall": round(test_cls_report["2"]["recall"], 4),
                    "f1": round(test_cls_report["2"]["f1-score"], 4),
                    "support": test_cls_report["2"]["support"]
                }
            }
        },
        "fairness_guarantee": "ZERO demographic protected classes (caste, gender, religion, disability) or PII utilized in feature matrix.",
        "statutory_boundary_guarantee": "Eligibility decisions belong 100% deterministically to AIBERA. Model 2 performs relevance ranking only."
    }
    
    with open(metadata_path, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)
    logger.info(f"Model 2 metadata saved to {metadata_path}.")

    return metadata


if __name__ == "__main__":
    results = run_model2_training_pipeline()
    print("\n================ MODEL 2 TRAINING & EVALUATION COMPLETE ================")
    print(f"Dataset Provenance: {results['provenance_statement']}")
    print(f"Selected Champion Model: {results['selected_champion_model']}")
    print("-------------------------------------------------------------------------")
    print("Validation Comparison:")
    rf_v = results['models_trained']['random_forest_baseline']['validation_metrics']
    xgb_v = results['models_trained']['xgboost_comparison']['validation_metrics']
    print(f"  RandomForest -> Macro F1: {rf_v['macro_f1']:.4f} | NDCG@3: {rf_v['ranking']['mean_ndcg_at_3']:.4f} | NDCG@5: {rf_v['ranking']['mean_ndcg_at_5']:.4f} | P@1: {rf_v['ranking']['mean_precision_at_1']:.4f} | MRR: {rf_v['ranking']['mean_mrr']:.4f}")
    print(f"  XGBoost      -> Macro F1: {xgb_v['macro_f1']:.4f} | NDCG@3: {xgb_v['ranking']['mean_ndcg_at_3']:.4f} | NDCG@5: {xgb_v['ranking']['mean_ndcg_at_5']:.4f} | P@1: {xgb_v['ranking']['mean_precision_at_1']:.4f} | MRR: {xgb_v['ranking']['mean_mrr']:.4f}")
    print("-------------------------------------------------------------------------")
    print(f"Champion Held-Out Test Set Results ({results['selected_champion_model']}):")
    t = results['selected_model_held_out_test_results']
    print(f"  Macro F1:     {t['macro_f1']:.4f}")
    print(f"  NDCG@3:       {t['ranking']['mean_ndcg_at_3']:.4f}")
    print(f"  NDCG@5:       {t['ranking']['mean_ndcg_at_5']:.4f}")
    print(f"  Precision@1:  {t['ranking']['mean_precision_at_1']:.4f}")
    print(f"  Precision@3:  {t['ranking']['mean_precision_at_3']:.4f}")
    print(f"  Mean MRR:     {t['ranking']['mean_mrr']:.4f}")
    print(f"  Confusion Matrix (Rows=True, Cols=Pred [0, 1, 2]):\n    {t['confusion_matrix']}")
    print(f"  Per-Class Metrics:\n    Grade 0: P={t['per_class_metrics']['Grade_0']['precision']}, R={t['per_class_metrics']['Grade_0']['recall']}, F1={t['per_class_metrics']['Grade_0']['f1']}")
    print(f"    Grade 1: P={t['per_class_metrics']['Grade_1']['precision']}, R={t['per_class_metrics']['Grade_1']['recall']}, F1={t['per_class_metrics']['Grade_1']['f1']}")
    print(f"    Grade 2: P={t['per_class_metrics']['Grade_2']['precision']}, R={t['per_class_metrics']['Grade_2']['recall']}, F1={t['per_class_metrics']['Grade_2']['f1']}")
    print("=========================================================================\n")
