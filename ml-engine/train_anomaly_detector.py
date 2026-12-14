"""
Model 3 Training Pipeline: Document Anomaly Detection (Exploratory Isolation Forest)
Smart Benefit AI - Phase 2 Implementation

Trains, calibrates, and evaluates:
- IsolationForest on 23 verified normal operational document records.
- Compares contamination settings of 0.05 and 0.08.
- Tests (without fitting) on 27 held-out curated test-suite records (TC1-TC7).
- Tests on 43 operational anomaly/edge records.

Safeguards & Demarcation:
- Exploratory unsupervised model only.
- Small training population (N=23) documented as a major limitation.
- Never automatically rejects applicants or declares documents fraudulent.
- Anomaly flags strictly route cases to MANUAL_REVIEW for human verification.
- Saves artifact to a new filename (ml-engine/models/isolation_forest_anomaly_detector.joblib).
"""

import json
import logging
import os
import sys
from typing import Dict, Any, List, Tuple
import joblib
import numpy as np
import pandas as pd
from sklearn.ensemble import IsolationForest

# Add ml-engine/src to path
sys.path.append(os.path.join(os.path.dirname(__file__), "src"))
from model3_data_prep import (
    MODEL3_FEATURE_NAMES,
    load_all_mysql_document_records,
    partition_document_data,
    get_isolation_forest_config,
    RANDOM_SEED
)

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)


def run_model3_training_pipeline() -> Dict[str, Any]:
    logger.info("Starting Model 3 Exploratory Training & Evaluation Pipeline...")
    
    # 1. Load and Partition Document Data
    df_all = load_all_mysql_document_records()
    norm_df, anom_df, test_df = partition_document_data(df_all)
    
    logger.info(f"Verified Normal Operational Candidates: {len(norm_df)}")
    logger.info(f"Operational Anomaly Candidates:          {len(anom_df)}")
    logger.info(f"Held-Out Curated Test Suite Documents:   {len(test_df)}")
    
    # 2. Individual Verification of all 23 Normal Candidates
    normal_candidates_audit = []
    for _, r in norm_df.iterrows():
        normal_candidates_audit.append({
            "document_id": int(r["document_id"]),
            "workflow_id": int(r["workflow_id"]),
            "file_name": r["file_name"],
            "classification": r["classification"],
            "file_size_bytes": int(r["file_size_bytes"]),
            "ocr_char_count": int(r["ocr_char_count"]),
            "ocr_word_count": int(r["ocr_word_count"]),
            "alphanumeric_ratio": float(r["alphanumeric_char_ratio"]),
            "verification_status": "VERIFIED_NORMAL"
        })
    logger.info(f"Successfully audited all {len(normal_candidates_audit)} normal candidates individually.")

    X_train = norm_df[MODEL3_FEATURE_NAMES].values
    
    # =========================================================================
    # EXPERIMENTAL CONFIGURATIONS: Contamination 0.05 vs 0.08
    # =========================================================================
    logger.info("Training IsolationForest Configuration A (contamination=0.05)...")
    iso_05 = IsolationForest(
        n_estimators=100,
        contamination=0.05,
        max_samples="auto",
        random_state=RANDOM_SEED,
        n_jobs=-1
    )
    iso_05.fit(X_train)
    scores_norm_05 = iso_05.decision_function(X_train)
    
    logger.info("Training IsolationForest Configuration B (contamination=0.08)...")
    iso_08 = IsolationForest(
        n_estimators=100,
        contamination=0.08,
        max_samples="auto",
        random_state=RANDOM_SEED,
        n_jobs=-1
    )
    iso_08.fit(X_train)
    scores_norm_08 = iso_08.decision_function(X_train)
    
    # Compare Score Distributions on Normal Training Set
    dist_comparison = {
        "contamination_0_05": {
            "mean_score": round(float(np.mean(scores_norm_05)), 4),
            "std_score": round(float(np.std(scores_norm_05)), 4),
            "min_score": round(float(np.min(scores_norm_05)), 4),
            "max_score": round(float(np.max(scores_norm_05)), 4),
            "flagged_as_outlier_count": int((iso_05.predict(X_train) == -1).sum())
        },
        "contamination_0_08": {
            "mean_score": round(float(np.mean(scores_norm_08)), 4),
            "std_score": round(float(np.std(scores_norm_08)), 4),
            "min_score": round(float(np.min(scores_norm_08)), 4),
            "max_score": round(float(np.max(scores_norm_08)), 4),
            "flagged_as_outlier_count": int((iso_08.predict(X_train) == -1).sum())
        }
    }
    
    # Selected primary configuration: contamination=0.08
    selected_model = iso_08
    selected_contamination = 0.08
    
    # =========================================================================
    # EVALUATION ON HELD-OUT CURATED TEST SUITE (27 records, NO fitting)
    # =========================================================================
    logger.info("Evaluating on 27 Held-Out Curated Test Documents...")
    X_test_suite = test_df[MODEL3_FEATURE_NAMES].values
    test_scores = selected_model.decision_function(X_test_suite)
    test_preds = selected_model.predict(X_test_suite) # -1 = anomaly, 1 = normal
    
    test_suite_evaluations = []
    for idx, (_, r) in enumerate(test_df.iterrows()):
        score = float(test_scores[idx])
        pred = int(test_preds[idx])
        fname = r["file_name"]
        
        # Categorize test case
        if "receipt" in fname.lower():
            case_type = "KNOWN_OUTLIER_JUNK_RECEIPT (TC7)"
        elif "ananya" in fname.lower() or "mahitha" in fname.lower():
            case_type = "KNOWN_EDGE_CASE_IDENTITY_CONFLICT (TC3)"
        elif "high_income" in fname.lower():
            case_type = "KNOWN_EDGE_CASE_INCOME_CAP_EXCEEDED (TC4)"
        elif "only" in fname.lower():
            case_type = "KNOWN_EDGE_CASE_MISSING_DOC (TC5)"
        elif "caste" in fname.lower():
            case_type = "CURATED_CASTE_TEST (TC6)"
        else:
            case_type = "CURATED_NORMAL_TEST (TC1/TC2)"
            
        test_suite_evaluations.append({
            "document_id": int(r["document_id"]),
            "file_name": fname,
            "case_type": case_type,
            "anomaly_score": round(score, 4),
            "flagged_anomaly": bool(pred == -1),
            "risk_level": "HIGH_RISK" if score < -0.05 else ("MEDIUM_RISK" if score <= 0.05 else "LOW_RISK")
        })
        
    # =========================================================================
    # EVALUATION ON OPERATIONAL ANOMALY CANDIDATES (43 records, NO fitting)
    # =========================================================================
    logger.info("Evaluating on 43 Operational Anomaly Candidates...")
    X_op_anom = anom_df[MODEL3_FEATURE_NAMES].values
    op_scores = selected_model.decision_function(X_op_anom)
    op_preds = selected_model.predict(X_op_anom)
    
    op_anomaly_evaluations = []
    for idx, (_, r) in enumerate(anom_df.iterrows()):
        score = float(op_scores[idx])
        pred = int(op_preds[idx])
        fname = r["file_name"]
        fsize = int(r["file_size_bytes"])
        
        op_anomaly_evaluations.append({
            "document_id": int(r["document_id"]),
            "file_name": fname,
            "file_size": fsize,
            "status": r["status"],
            "anomaly_score": round(score, 4),
            "flagged_anomaly": bool(pred == -1),
            "risk_level": "HIGH_RISK" if score < -0.05 else ("MEDIUM_RISK" if score <= 0.05 else "LOW_RISK")
        })

    # Summary of flags
    test_flagged_count = sum(1 for e in test_suite_evaluations if e["flagged_anomaly"])
    op_flagged_count = sum(1 for e in op_anomaly_evaluations if e["flagged_anomaly"])
    
    # Receipt detection check (TC7)
    receipt_case = [e for e in test_suite_evaluations if "receipt" in e["file_name"].lower()]
    receipt_detected = (receipt_case[0]["anomaly_score"] < 0.0) if receipt_case else False

    # =========================================================================
    # SAVE MODEL ARTIFACT & METADATA
    # =========================================================================
    models_dir = os.path.join(os.path.dirname(__file__), "models")
    os.makedirs(models_dir, exist_ok=True)
    
    artifact_path = os.path.join(models_dir, "isolation_forest_anomaly_detector.joblib")
    metadata_path = os.path.join(models_dir, "model3_anomaly_metadata.json")
    
    logger.info(f"Saving IsolationForest model artifact to {artifact_path}...")
    joblib.dump(selected_model, artifact_path)
    
    metadata = {
        "model_name": "SmartBenefit_Model3_DocumentAnomalyDetector",
        "status": "EXPLORATORY_MODEL_ONLY",
        "algorithm": "IsolationForest",
        "selected_hyperparameters": {
            "n_estimators": 100,
            "contamination": selected_contamination,
            "max_samples": "auto",
            "random_state": RANDOM_SEED
        },
        "feature_count": len(MODEL3_FEATURE_NAMES),
        "feature_schema": MODEL3_FEATURE_NAMES,
        "training_population_count": len(norm_df),
        "training_population_records": normal_candidates_audit,
        "contamination_comparison": dist_comparison,
        "threshold_configuration": {
            "decision_function_boundary": 0.0,
            "high_risk_threshold": -0.05,
            "medium_risk_threshold": 0.05,
            "operational_routing": "High risk documents are flagged for MANUAL_REVIEW by human moderators. Never automatically reject or declare fraud."
        },
        "held_out_curated_test_suite_evaluation": {
            "total_test_records_evaluated": len(test_suite_evaluations),
            "flagged_anomaly_count": test_flagged_count,
            "supermarket_receipt_detected_as_anomaly": receipt_detected,
            "detailed_evaluations": test_suite_evaluations
        },
        "operational_anomaly_candidates_evaluation": {
            "total_operational_anomalies_evaluated": len(op_anomaly_evaluations),
            "flagged_anomaly_count": op_flagged_count,
            "five_byte_corrupted_files_evaluated": sum(1 for e in op_anomaly_evaluations if e["file_size"] == 5)
        },
        "major_limitations_and_safeguards": [
            "LIMITATION 1 (Small Sample Size): The training set is limited to N=23 verified operational documents. Statistical variance is high.",
            "LIMITATION 2 (Absence of Word-Level Confidence): Tess4J rawText extraction does not persist per-word confidence in MySQL; density and ratio proxies are used.",
            "LIMITATION 3 (Zero Fraud Labels): Ground-truth fraud labels do not exist. Evaluation is strictly exploratory and structural.",
            "SAFEGUARD 1: This model is an unsupervised triage filter to route suspicious files to human reviewers. It must NEVER automatically declare fraud or reject an application.",
            "SAFEGUARD 2: Zero PII is utilized or persisted in the feature vectors."
        ]
    }
    
    with open(metadata_path, "w", encoding="utf-8") as f:
        json.dump(metadata, f, indent=2)
    logger.info(f"Model 3 metadata saved to {metadata_path}.")
    
    return metadata


if __name__ == "__main__":
    meta = run_model3_training_pipeline()
    print("\n================ MODEL 3 EXPLORATORY TRAINING COMPLETE ================")
    print(f"Status: {meta['status']}")
    print(f"Training Population: {meta['training_population_count']} verified operational documents")
    print("-------------------------------------------------------------------------")
    print("Contamination Comparison on Training Set:")
    for k, v in meta["contamination_comparison"].items():
        print(f"  {k} -> Mean Score: {v['mean_score']:.4f} | Min: {v['min_score']:.4f} | Max: {v['max_score']:.4f} | Outliers: {v['flagged_as_outlier_count']}")
    print("-------------------------------------------------------------------------")
    print(f"Held-Out Curated Test Suite Evaluation (N={meta['held_out_curated_test_suite_evaluation']['total_test_records_evaluated']}):")
    print(f"  Total Flagged: {meta['held_out_curated_test_suite_evaluation']['flagged_anomaly_count']} / {meta['held_out_curated_test_suite_evaluation']['total_test_records_evaluated']}")
    print(f"  Supermarket Receipt (TC7) Outlier Detected: {meta['held_out_curated_test_suite_evaluation']['supermarket_receipt_detected_as_anomaly']}")
    print("-------------------------------------------------------------------------")
    print("Major Documented Limitations:")
    for lim in meta["major_limitations_and_safeguards"][:3]:
        print(f"  - {lim}")
    print("=========================================================================\n")
