import os
import json
import joblib
import numpy as np

print("="*60)
print("PHASE 6: ML RECOMMENDATION & ANOMALY ENGINE VERIFICATION")
print("="*60)

model_dir = "ml-engine/models"

# 1. LightGBM Hybrid & Residual Rankers
print("\n--- 1. Testing LightGBM Hybrid & Residual Models ---")
lgb_hybrid_path = os.path.join(model_dir, "lightgbm_ranker_hybrid.joblib")
lgb_residual_path = os.path.join(model_dir, "lightgbm_ranker_residual.joblib")
preprocessor_path = os.path.join(model_dir, "preprocessing_pipeline.joblib")

lgb_hybrid = joblib.load(lgb_hybrid_path)
lgb_residual = joblib.load(lgb_residual_path)
preprocessor = joblib.load(preprocessor_path)

print(f"Loaded LightGBM Hybrid: {type(lgb_hybrid).__name__}")
print(f"Loaded LightGBM Residual: {type(lgb_residual).__name__}")
print(f"Loaded Preprocessor: {type(preprocessor).__name__}")

# Check features from feature_names.json
with open(os.path.join(model_dir, "feature_names.json")) as f:
    feature_meta = json.load(f)
print(f"LightGBM Features Count: {len(feature_meta.get('features', []))}")

# 2. Model 2: XGBoost Recommender
print("\n--- 2. Testing Model 2: XGBoost Recommender ---")
xgb_path = os.path.join(model_dir, "xgboost_recommender.joblib")
xgb_model = joblib.load(xgb_path)
print(f"Loaded XGBoost Model: {type(xgb_model).__name__}")
print(f"XGBoost n_estimators: {xgb_model.n_estimators}, max_depth: {xgb_model.max_depth}, classes: {xgb_model.classes_}")

# Test sample inference on 8 approved features:
# [semantic_similarity, sector_match, state_match, ministry_match, eligibility_criteria_count, description_length, benefit_length, document_count]
sample_features = np.array([
    [0.85, 1, 1, 1, 4, 350, 150, 3],  # Highly relevant college scholarship pair
    [0.15, 0, 0, 0, 2, 100, 50, 1]    # Unrelated tractor subsidy pair
])
xgb_pred = xgb_model.predict(sample_features)
xgb_proba = xgb_model.predict_proba(sample_features)
print(f"XGBoost Sample Predictions: {xgb_pred}")
print(f"XGBoost Sample Probabilities (Grade 0, 1, 2):\n{xgb_proba}")
assert len(xgb_pred) == 2, "XGBoost prediction length mismatch"
assert xgb_proba[0][2] > xgb_proba[1][2] or xgb_pred[0] >= xgb_pred[1], "Relevance ordering unexpected"
print(">> Check 1 (XGBoost Recommender Inference): PASS")

# 3. Model 2: Random Forest Recommender Baseline
print("\n--- 3. Testing Model 2: RandomForest Recommender Baseline ---")
rf_path = os.path.join(model_dir, "random_forest_recommender.joblib")
rf_model = joblib.load(rf_path)
print(f"Loaded RandomForest Model: {type(rf_model).__name__}")
print(f"RandomForest n_estimators: {rf_model.n_estimators}, max_depth: {rf_model.max_depth}, classes: {rf_model.classes_}")

rf_pred = rf_model.predict(sample_features)
rf_proba = rf_model.predict_proba(sample_features)
print(f"RandomForest Sample Predictions: {rf_pred}")
print(f"RandomForest Sample Probabilities:\n{rf_proba}")
assert len(rf_pred) == 2, "RandomForest prediction length mismatch"
print(">> Check 2 (RandomForest Recommender Inference): PASS")

# 4. Model 3: Isolation Forest Document Anomaly Detector
print("\n--- 4. Testing Model 3: IsolationForest Document Anomaly Detector ---")
iso_path = os.path.join(model_dir, "isolation_forest_anomaly_detector.joblib")
iso_model = joblib.load(iso_path)
print(f"Loaded IsolationForest Model: {type(iso_model).__name__}")
print(f"IsolationForest n_estimators: {iso_model.n_estimators}, contamination: {iso_model.contamination}")

# Load feature schema from metadata
with open(os.path.join(model_dir, "model3_anomaly_metadata.json")) as f:
    m3_meta = json.load(f)

# Use actual feature vector from verified normal candidate (ID 8)
# [ocr_char_count, ocr_word_count, alphanumeric_char_ratio, ocr_line_count, avg_word_length,
#  file_size_bytes, file_size_to_char_ratio, missing_expected_field_count,
#  aadhaar_pattern_valid, pan_pattern_valid, ifsc_pattern_valid,
#  income_numerical_plausible, age_numerical_plausible, is_unclassified_doc]
norm_doc_features = np.array([[189, 28, 0.6455, 6, 4.3, 105045, 555.8, 0, 1, 1, 1, 1, 1, 0]])
iso_pred = iso_model.predict(norm_doc_features)
iso_score = iso_model.decision_function(norm_doc_features)

print(f"Verified Normal Document (ID 8): Pred={iso_pred[0]} (1=Inlier/Normal, -1=Outlier), Score={iso_score[0]:.4f}")
assert iso_pred[0] == 1, "Expected inlier classification for verified normal candidate"
print(">> Check 3 (IsolationForest Anomaly Detector Execution): PASS")

# 5. Metadata Provenance & Feature Order Verification
print("\n--- 5. Verifying Model Metadata Provenance ---")
with open(os.path.join(model_dir, "model2_recommender_metadata.json")) as f:
    m2_meta = json.load(f)
print(f"Model 2 Champion: {m2_meta.get('selected_champion_model')}")
print(f"Model 2 Provenance Statement: {m2_meta.get('provenance_statement')}")
print(f"Model 2 Features: {m2_meta.get('features_in_order')}")
assert "SYNTHETIC TEACHER-DISTILLATION" in m2_meta.get("provenance_statement", ""), "Provenance statement missing"
assert m2_meta.get("selected_champion_model") == "XGBClassifier", "Champion model mismatch"

with open(os.path.join(model_dir, "model3_anomaly_metadata.json")) as f:
    m3_meta = json.load(f)
print(f"Model 3 Algorithm: {m3_meta.get('algorithm')}")
print(f"Model 3 Contamination: {m3_meta.get('selected_hyperparameters', {}).get('contamination')}")
print(f"Model 3 Training Sample Size: {m3_meta.get('training_population_count')}")
assert m3_meta.get("training_population_count") == 23, "Training sample size mismatch"
print(">> Check 4 (Metadata Provenance & Safeguards Verified): PASS")

print("\n" + "="*60)
print("PHASE 6 ALL CHECKS: PASS [PASS]")
print("="*60)
