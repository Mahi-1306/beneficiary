# Smart Benefit AI – Offline Machine Learning Recommendation Engine
## Phase 2: Isolated Baseline & Distillation Module

**Module Directory:** `ml-engine/`  
**Date:** November 2026  
**Status:** Completed — Engineering Baseline Benchmark  
**Framework:** Python 3.13, LightGBM, Scikit-learn, Sentence-Transformers, MySQL Connector  

---

## 1. Overview & Scientific Scope

This isolated module implements the offline dataset generation, safety auditing, model training, and ranking evaluation pipeline for **Smart Benefit AI**.

### Scientific & Distillation Scope
* **Model Version 1 (Current Module):** A **weakly supervised student model** that distills the combined heuristic/embedding teacher into a fast, low-latency ($<15\text{ms}$) LightGBM ranking microservice.
* **Limitations Acknowledged:** This model learns to approximate the heuristic teacher; it **does not independently discover unstated human citizen preferences**.
* **Statutory Demarcation:** The ranking model **never predicts or decides statutory eligibility**. Statutory compliance remains 100% under **AIBERA** in Spring Boot.
* **Human Benchmark Status:** The planned 500-pair human gold benchmark has **NOT** been completed yet; all metrics reported here evaluate distillation performance against the heuristic teacher on a held-out test split.

---

## 2. Directory Structure

```
ml-engine/
├── data/
│   ├── beneficiary_scheme_training_set.csv  # 1,200 pairwise training records
│   ├── dataset_metadata.json                 # Dataset statistics and column manifests
│   ├── schemes_cache.csv                     # Cached catalog (4,703 schemes from MySQL)
│   ├── scheme_embeddings.npy                 # Normalized 384-d dense vectors (4,703 schemes)
│   └── train_val_test_splits.json            # Scenario-family group split manifests
├── models/
│   ├── lightgbm_ranker_hybrid.joblib         # Variant A: Hybrid Ranker (LightGBM LambdaRank)
│   ├── lightgbm_ranker_residual.joblib       # Variant B: Residual Tabular Ranker
│   ├── preprocessing_pipeline.joblib         # Fitted categorical OrdinalEncoder
│   └── feature_names.json                    # Feature name manifests per variant
├── reports/
│   ├── dataset_generation_report.md          # Generation metadata and label distributions
│   ├── feature_safety_audit_report.md        # Programmatic PII and sensitive trait audit
│   └── training_evaluation_report.md         # Held-out test split benchmark results
├── src/
│   ├── __init__.py
│   ├── db.py                                 # MySQL extractor & 3-state missingness parser
│   ├── synthetic_scenarios.py                # Reproducible scenario generator & candidate sampler
│   ├── waterfall_labeler.py                  # Priority waterfall pseudo-labeling engine
│   ├── feature_builder.py                    # Feature assembly, zero-cap margin, doc ratio
│   └── metrics.py                            # Precision@K, Recall@K, NDCG@K calculation
├── generate_dataset.py                       # CLI: Dataset generator
├── feature_audit.py                          # CLI: Programmatic safety & PII verifier
├── train_model.py                            # CLI: Grouped LightGBM LambdaRank trainer
├── evaluate_model.py                         # CLI: Held-out test evaluation runner
├── requirements.txt                          # Python dependencies
└── README.md                                 # Reproducibility instructions & documentation
```

---

## 3. Reproduction Commands (Exact Step-by-Step)

To reproduce the entire pipeline end-to-end, execute the following commands in PowerShell from the project root:

```powershell
# 1. Navigate to ml-engine directory
cd "c:\Users\kmahi\OneDrive\Desktop\new project\ml-engine"

# 2. Install dependencies (if not already installed)
pip install -r requirements.txt

# 3. Step 1: Generate dataset from MySQL catalog
python generate_dataset.py

# 4. Step 2: Run programmatic feature safety and PII audit
python feature_audit.py

# 5. Step 3: Train LightGBM LambdaRank models with scenario-family grouping
python train_model.py

# 6. Step 4: Evaluate models on held-out test queries
python evaluate_model.py
```

---

## 4. Feature Set & Safety Safeguards

### 4.1 Excluded Sensitive Attributes (Verified Zero Presence)
In compliance with fair machine learning and constitutional principles, the following attributes are **strictly excluded** from the LightGBM feature matrix:
* `citizen_category` (Caste/Reservation status: SC, ST, OBC, General)
* `citizen_gender`
* `citizen_disability`
* `caste_criteria` & `caste_match_flag`
* `gender_criteria` & `gender_match_flag`
* `disability_required` & `disability_match_flag`
* All PII (`fullName`, `aadhaarNumber`, `panNumber`, `accountNumber`, `address`, etc.)

### 4.2 Cleansed Derived Features
* `persona_match_flag`: Restricted strictly to non-sensitive occupational and organizational roles (`STUDENT`, `FARMER`, `ARTISAN`, `ENTREPRENEUR`, `INDIVIDUAL`, `FAMILY`).
* `income_margin_normalized`: Strictly handles statutory income caps of zero ($₹0$) without division-by-zero, bounded in $[-2.0, 1.0]$. Zero magic numbers (e.g. `999999`).

---

## 5. Evaluation Results Summary (Held-Out Test Set)

Evaluated on 12 unseen citizen query workflows (240 candidate pairs) belonging to 3 held-out scenario families:

| Model Variant | Features Used | Precision@5 | Recall@5 | NDCG@5 |
| :--- | :--- | :---: | :---: | :---: |
| **Heuristic Baseline (Teacher)** | Cosine Sim + State + Category | 0.6000 (60.0%) | 0.5360 (53.6%) | 0.7771 |
| **Variant A (Full Hybrid)** | All Tabular + Cosine Sim | **0.8167 (81.7%)** | **0.8037 (80.4%)** | **1.0000** |
| **Variant B (Residual Tabular)** | Tabular Only (No Cosine Sim) | 0.5167 (51.7%) | 0.5224 (52.2%) | 0.5743 |

*Conclusion:* Variant A effectively distills the ranking teacher with high precision and ranking gain, while Variant B demonstrates tabular utility when raw semantic similarity is withheld.
