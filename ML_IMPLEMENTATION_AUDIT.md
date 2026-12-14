# Smart Benefit AI — ML Implementation Read-Only Audit Report

**Date:** 2026-12-06  
**Scope:** Complete read-only audit of `ml-engine/`, serialized model artifacts, training datasets, splits/leakage, evaluation results, Isolation Forest design, FastAPI service, and Spring Boot integration.  
**Audit Constraints Observed:** Zero source edits, zero retraining, zero dataset/artifact modifications, zero database modifications.

---

## 1. Executive Summary & Production Readiness Assessment

Smart Benefit AI's ML layer currently contains **three trained offline model families** (Model 1: LightGBM LambdaRank; Model 2: Random Forest & XGBoost Scheme Recommender; Model 3: Isolation Forest Document Anomaly Detector) plus an **isolated offline semantic retrieval engine** (`all-MiniLM-L6-v2` embeddings).

- **Integrated at Runtime (Feature-Flagged Off by Default):** Only the **Semantic Retrieval Service** (`ml-engine/service/app.py`, `all-MiniLM-L6-v2` over 4,703 scheme embeddings) has a live FastAPI API and Spring Boot client (`SemanticRetrievalClient` + hybrid candidate-union in `SchemeRecommendationService`, disabled by default via `app.ml.enabled=false`).
- **Offline / Not Integrated & Not Production-Ready:**
  - **Model 1 (`LGBMRanker`)** and **Model 2 (`RandomForestClassifier`, `XGBClassifier`)** are trained solely on **1,200 synthetic pairs with deterministic rule-teacher pseudo-labels** (`waterfall_labeler.py`), while all **500 human annotation pairs** remain unlabeled (`0 / 500` completed in `annotator_A_sheet.csv` and `annotator_B_sheet.csv`). High F1/NDCG metrics reflect rule-distillation fidelity, **not real-world accuracy**.
  - **Model 3 (`IsolationForest`)** is explicitly marked `EXPLORATORY_MODEL_ONLY`, trained on **N=23 duplicated operational documents across 3 workflows**, missed `supermarket_receipt_invalid.pdf` (`LOW_RISK`, score `0.0602`), missed **all 43 operational anomaly candidates** (`0 / 43` flagged, including 42 five-byte corrupted files), and false-flagged **3 valid `.png` test documents**.
- **Statutory Eligibility Authority:** **AIBERA** (`EligibilityRankingService.java`) remains 100% deterministic in Spring Boot and is completely decoupled from all ML models and FastAPI.

---

## 2. `ml-engine` Directory Structure

Excluding `__pycache__`, [ml-engine](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine) contains 28 source, data, model, report, and test files:

```text
ml-engine/
├── README.md                                  (6,154 B)
├── requirements.txt                           (227 B)
├── generate_dataset.py                        (9,268 B)   # Embeddings + 1,200-row synthetic pair dataset
├── feature_audit.py                           (5,817 B)   # PII / bounds / sentinel validation
├── test_semantic_sampling.py                  (1,352 B)
├── train_model.py                             (7,925 B)   # Model 1: LightGBM LambdaRank training
├── evaluate_model.py                          (7,052 B)   # Model 1: Held-out evaluation & report
├── train_recommendation_models.py             (17,090 B)  # Model 2: RandomForest + XGBoost training
├── train_anomaly_detector.py                  (12,693 B)  # Model 3: IsolationForest training
├── data/
│   ├── schemes_cache.csv                      (15,143,878 B; 4,703 rows × 25 cols)
│   ├── scheme_embeddings.npy                  (7,223,936 B; 4703 × 384 float32)
│   ├── beneficiary_scheme_training_set.csv    (415,597 B; 1,200 rows × 29 cols)
│   ├── dataset_metadata.json                  (1,571 B)
│   └── train_val_test_splits.json             (1,163 B)
├── models/
│   ├── preprocessing_pipeline.joblib          (13,163 B; OrdinalEncoder, 9 cols)
│   ├── lightgbm_ranker_hybrid.joblib          (27,324 B; LGBMRanker, 20 features)
│   ├── lightgbm_ranker_residual.joblib        (7,819 B; LGBMRanker, 19 features)
│   ├── feature_names.json                     (1,061 B)
│   ├── random_forest_recommender.joblib       (305,585 B; RandomForestClassifier, 8 features)
│   ├── xgboost_recommender.joblib             (389,921 B; XGBClassifier, 8 features)
│   ├── model2_recommender_metadata.json       (5,598 B)
│   ├── isolation_forest_anomaly_detector.joblib (173,337 B; IsolationForest, 14 features)
│   └── model3_anomaly_metadata.json           (17,441 B)
├── reports/
│   ├── dataset_generation_report.md           (2,448 B)
│   ├── feature_safety_audit_report.md         (1,271 B)
│   └── training_evaluation_report.md          (2,394 B)
├── service/
│   ├── __init__.py                            (72 B)
│   ├── config.py                              (694 B)
│   ├── schemas.py                             (2,089 B)
│   ├── retriever.py                           (6,735 B)
│   ├── app.py                                 (3,150 B)
│   ├── README.md                              (3,523 B)
│   └── tests/
│       ├── __init__.py                        (67 B)
│       └── test_semantic_retrieval.py         (6,611 B)
└── src/
    ├── __init__.py                            (39 B)
    ├── db.py                                  (5,233 B)
    ├── synthetic_scenarios.py                 (18,681 B)
    ├── waterfall_labeler.py                   (5,428 B)
    ├── feature_builder.py                     (6,920 B)
    ├── metrics.py                             (2,831 B)
    ├── model2_data_prep.py                    (12,653 B)
    ├── model2_validation.py                   (10,540 B)
    ├── model3_data_prep.py                    (13,668 B)
    └── model3_validation.py                   (8,331 B)
```

*(Related human-benchmark preparation artifacts also reside in `remediation/` — including `remediation/data/benchmark_candidate_pairs_unlabeled.csv`, `remediation/annotation/annotator_A_sheet.csv`, and `remediation/annotation/annotator_B_sheet.csv`.)*

---

## 3. Model-by-Model Audit

### 3.1 Model 1 — LightGBM LambdaRank (Baseline Distillation Ranker)

- **Purpose:** Learned-to-rank re-ranker over candidate scheme lists (`k=20` per query), trained as a baseline rule-distillation benchmark in two ablations: **Variant A (Full Hybrid)** (`20` features) and **Variant B (Residual Tabular)** (`19` features without `semantic_similarity`).
- **Algorithm:** `lightgbm.LGBMRanker` (`objective="lambdarank"`, `metric="ndcg"`, `eval_at=[1, 3, 5]`, `n_estimators=100`, `learning_rate=0.05`, `num_leaves=15`, `min_child_samples=5`, early stopping `15` rounds) paired with `sklearn.preprocessing.OrdinalEncoder(handle_unknown="use_encoded_value", unknown_value=-1)` on `9` categorical columns.
- **Training Script:** [train_model.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/train_model.py) / [evaluate_model.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/evaluate_model.py).
- **Dataset Used:** [beneficiary_scheme_training_set.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/data/beneficiary_scheme_training_set.csv) (`1,200` rows, `60` synthetic workflows across `15` scenario families, `20` candidates/query).
- **Training Status:** Trained offline and loadable via `joblib.load()` (`LGBMRanker` with `20` and `19` features; `OrdinalEncoder` with `9` features). **Not integrated** into FastAPI or Spring Boot.
- **Model Artifact Locations:**
  - [lightgbm_ranker_hybrid.joblib](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/lightgbm_ranker_hybrid.joblib) (`27,324` B)
  - [lightgbm_ranker_residual.joblib](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/lightgbm_ranker_residual.joblib) (`7,819` B)
  - [preprocessing_pipeline.joblib](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/preprocessing_pipeline.joblib) (`13,163` B)
  - [feature_names.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/feature_names.json)
- **Evaluation Metrics (Held-Out Test Split — `12` queries, `240` rows, `3` unseen scenario families, from [training_evaluation_report.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/reports/training_evaluation_report.md)):**
  - **Heuristic Baseline (`0.6*sim + 0.2*state + 0.2*cat`):** `Precision@5 = 0.6000`, `Recall@5 = 0.5360`, `NDCG@5 = 0.7771`
  - **Variant A (Full Hybrid):** `Precision@5 = 0.8167`, `Recall@5 = 0.8037`, `NDCG@5 = 1.0000`
  - **Variant B (Residual Tabular):** `Precision@5 = 0.5167`, `Recall@5 = 0.5224`, `NDCG@5 = 0.5743`
  - **Top Feature Gain (Variant A):** `semantic_similarity` (`1480.07` gain, `50` splits), `category_match_flag` (`173.09` gain, `12` splits).
- **Known Limitations:**
  1. **Synthetic rule-teacher tautology:** Labels (`relevance_grade`) are generated deterministically by `assign_relevance_grade()` in [waterfall_labeler.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/waterfall_labeler.py) from `semantic_similarity` thresholds (`0.35`, `0.60`, `0.80`) plus category/persona overlap — so Variant A is re-learning the deterministic formula.
  2. **Statutory boundary mimicry:** Includes `citizen_age`, `income_margin_normalized`, `age_in_bounds_flag`, `doc_readiness_ratio`, `income_cap_status`, `age_min_status`, `age_max_status`, `docs_status`, which conflict with AIBERA ownership (later stripped in Model 2).
  3. **Severe grade sparsity:** Zero `Grade 3` rows globally; only `1` `Grade 2` row in validation and `1` `Grade 2` row in test.
- **Remaining Implementation Tasks:**
  - Replace pseudo-labels with completed human gold labels (`remediation/annotation/`).
  - Decide whether Model 1 is superseded by Model 2 or retained as a ranking ablation without statutory features.

---

### 3.2 Model 2 — Random Forest & XGBoost Scheme Recommender

- **Purpose:** Leakage-safe, fairness-compliant ordinal relevance classifier and continuous re-ranker (`E[y] = 0*P(0) + 1*P(1) + 2*P(2)`) using strictly `8` non-sensitive features without statutory eligibility mimicry (`income`, `age`, `docs`, `caste`, `gender`, `disability`, `PII`).
- **Algorithm:**
  - **Baseline:** `sklearn.ensemble.RandomForestClassifier` (`n_estimators=150`, `max_depth=6`, `min_samples_split=5`, `min_samples_leaf=3`, `class_weight="balanced"`, `random_state=42`).
  - **Comparison / Champion:** `xgboost.XGBClassifier` (`n_estimators=150`, `max_depth=4`, `learning_rate=0.05`, `subsample=0.8`, `colsample_bytree=0.8`, `eval_metric="mlogloss"`, `compute_sample_weight("balanced", y_train)`, `random_state=42`).
- **Training Script:** [train_recommendation_models.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/train_recommendation_models.py), [model2_data_prep.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/model2_data_prep.py), [model2_validation.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/model2_validation.py).
- **Dataset Used:** [beneficiary_scheme_training_set.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/data/beneficiary_scheme_training_set.csv) (`1,200` rows, `8` extracted features).
- **Training Status:** Trained offline and loadable via `joblib.load()` (`RandomForestClassifier`, `XGBClassifier`, both `n_features_in_=8`). **Not integrated** into FastAPI or Spring Boot.
- **Model Artifact Locations:**
  - [random_forest_recommender.joblib](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/random_forest_recommender.joblib) (`305,585` B)
  - [xgboost_recommender.joblib](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/xgboost_recommender.joblib) (`389,921` B)
  - [model2_recommender_metadata.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/model2_recommender_metadata.json) (`5,598` B)
- **Evaluation Metrics (Actual recorded values from [model2_recommender_metadata.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/model2_recommender_metadata.json)):**
  - **Random Forest (Validation, `240` rows / `12` queries):** `Macro F1 = 0.9966`, `NDCG@3 = 1.0000`, `NDCG@5 = 1.0000`, `P@1 = 1.0000`, `P@3 = 0.9722`, `MRR = 1.0000`; Confusion matrix `[[169,0,0],[1,69,0],[0,0,1]]`.
  - **Random Forest (Test, `240` rows / `12` queries):** `Macro F1 = 1.0000`, `NDCG@3 = 1.0000`, `NDCG@5 = 1.0000`, `P@1 = 1.0000`, `P@3 = 0.9167`, `MRR = 1.0000`; Confusion matrix `[[186,0,0],[0,53,0],[0,0,1]]`.
  - **XGBoost (Validation, `240` rows / `12` queries):** `Macro F1 = 1.0000`, `NDCG@3 = 1.0000`, `NDCG@5 = 1.0000`, `P@1 = 1.0000`, `P@3 = 0.9722`, `MRR = 1.0000`; Confusion matrix `[[169,0,0],[0,70,0],[0,0,1]]`.
  - **XGBoost — Selected Champion (Test, `240` rows / `12` queries):** `Macro F1 = 0.9920`, `NDCG@3 = 0.9933`, `NDCG@5 = 0.9933`, `P@1 = 1.0000`, `P@3 = 0.9167`, `MRR = 1.0000`; Confusion matrix `[[184,2,0],[0,53,0],[0,0,1]]`; Per-class test metrics: Grade 0 (`P=1.0, R=0.9892, F1=0.9946, support=186`), Grade 1 (`P=0.9636, R=1.0, F1=0.9815, support=53`), Grade 2 (`P=1.0, R=1.0, F1=1.0, support=1`).
- **Known Limitations:**
  1. **Synthetic teacher distillation only:** Explicitly carries provenance warning `"SYNTHETIC TEACHER-DISTILLATION RESULTS. DO NOT CLAIM REAL-WORLD ACCURACY."` High metrics occur because `relevance_grade` is deterministically derived from `semantic_similarity`, `sector_match_flag`, and `persona_match_flag`, which are all in the `8`-feature input.
  2. **Three degenerate/constant features on synthetic data:** In [model2_data_prep.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/model2_data_prep.py#L138-L171), `adjacent_sector_flag` is always `0` (no `sector` column in CSV), `scheme_verified_prior` is hardcoded to `1`, and `log_scheme_recommendations` is always `0.0` (no `recommendation_count` column in CSV). Effectively only `5` of `8` features carry variance during training.
  3. **Degenerate `Grade 2`/`Grade 3` test support:** Only `1` `Grade 2` test sample (`0` `Grade 3` samples), invalidating claims about multi-grade calibration.
  4. **Human gold benchmark unfinished:** `annotator_A_sheet.csv` and `annotator_B_sheet.csv` (`500` pairs each) have `0` completed annotations.
- **Remaining Implementation Tasks:**
  - Complete dual human annotation of the 500-pair benchmark (`remediation/annotation/`), compute quadratic weighted Cohen's Kappa, and retrain/evaluate Model 2 on real human labels.
  - Supply real catalog `verified` and `recommendation_count` priors and `sector` mapping if keeping the 8-feature schema.
  - Validate real-world ranking lift over pure semantic retrieval (`all-MiniLM-L6-v2`) before exposing via FastAPI.

---

### 3.3 Model 3 — Isolation Forest Document Anomaly Detector

- **Purpose:** Exploratory unsupervised structural/OCR anomaly triage filter designed to route unusual uploads to `MANUAL_REVIEW` for human verification (never auto-rejects or accuses fraud).
- **Algorithm:** `sklearn.ensemble.IsolationForest` (`n_estimators=100`, `contamination=0.08`, `max_samples="auto"`, `random_state=42`), compared offline against `contamination=0.05`.
- **Training Script:** [train_anomaly_detector.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/train_anomaly_detector.py), [model3_data_prep.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/model3_data_prep.py), [model3_validation.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/model3_validation.py).
- **Dataset Used:** MySQL `beneficiary_system_v2.documents` partitioned at training time (`93` documents total when trained: `23` operational "normal" documents, `43` operational anomaly candidates, `27` held-out curated test documents).
- **Training Status:** Trained offline (`EXPLORATORY_MODEL_ONLY`), loadable via `joblib.load()` (`IsolationForest`, `n_features_in_=14`). **Not integrated** into FastAPI or Spring Boot.
- **Model Artifact Locations:**
  - [isolation_forest_anomaly_detector.joblib](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/isolation_forest_anomaly_detector.joblib) (`173,337` B)
  - [model3_anomaly_metadata.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/model3_anomaly_metadata.json) (`17,441` B)
- **Evaluation Metrics (Actual recorded values from [model3_anomaly_metadata.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/model3_anomaly_metadata.json)):**
  - **Training set (`N=23`, `contamination=0.08`):** `mean_score = 0.124`, `std_score = 0.0713`, `min_score = -0.1169`, `max_score = 0.161`, `flagged_as_outlier_count = 2` (`8.7%`). (`contamination=0.05`: `mean = 0.1687`, `min = -0.0721`, `max = 0.2057`, `flagged = 2`.)
  - **Held-out curated test suite (`N=27`):** `flagged_anomaly_count = 3 / 27`; `supermarket_receipt_detected_as_anomaly = false` (`document_id=41`, `supermarket_receipt_invalid.pdf` scored `+0.0602` → `LOW_RISK`); the 3 flagged `HIGH_RISK` records (`document_id=90, 91, 93`) were valid `.png` test marksheets/income certificates (`-0.0694`, `-0.0694`, `-0.0683`).
  - **Operational anomaly pool (`N=43`, including `42` five-byte corrupted files):** **`flagged_anomaly_count = 0 / 43`**.
- **Known Limitations:**
  1. **Severe under-sampling & duplication (`N=23`):** All `23` training rows came from just `3` workflows (`workflow_id` `7`, `9`, `12`) and are repeated uploads of `7` sample PDF filenames (`sample aadhar.pdf` x6, `student_certificate_Mahitha_K_corrected (1).pdf` x5, `03_income_certificate.pdf` x4, `03_income_certificate_Mahitha_K.pdf` x4, plus 3 singles).
  2. **Failed anomaly sensitivity in recorded run:** Failed to flag the junk `supermarket_receipt_invalid.pdf` (`+0.0602`, `LOW_RISK`) and flagged `0 / 43` operational anomaly candidates (including `42` 5-byte dummy files), while flagging legitimate `.png` image certificates (all 23 training files were PDFs).
  3. **No word-level OCR confidence:** Tess4J does not persist per-word OCR confidence in MySQL; only proxy character/file-size ratios exist.
  4. **Zero ground-truth fraud labels:** Cannot measure true precision, recall, or false-positive rate against genuine vs. tampered documents.
- **Remaining Implementation Tasks:**
  - Collect a diverse, deduplicated multi-format corpus of real normal vs. defective/corrupted/unrelated documents (PDF + PNG/JPG) before trusting unsupervised splits.
  - Add deterministic pre-checks (e.g. minimum file size, zero-text/short-text gates, classification=`UNKNOWN` gates) instead of relying on a 23-row `IsolationForest`.
  - Persist OCR confidence metrics in Spring Boot if OCR quality scoring is needed later.

---

### 3.4 Semantic Retrieval Engine (Embedding Retrieval — Active Runtime Component)

- **Purpose:** Stateless natural-language scheme discovery returning top-`K` (`1`–`100`, default `30`) scheme IDs ranked by cosine similarity against `4,703` precomputed scheme embeddings.
- **Algorithm:** `sentence-transformers/all-MiniLM-L6-v2` (`384`-D L2-normalized dense embeddings + exact dot product).
- **Generation & Serving Scripts:** [generate_dataset.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/generate_dataset.py), [service/retriever.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/retriever.py), [service/app.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/app.py).
- **Catalog / Cache Artifacts:**
  - [schemes_cache.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/data/schemes_cache.csv) (`4,703` schemes × `25` columns)
  - [scheme_embeddings.npy](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/data/scheme_embeddings.npy) (`(4703, 384)`, `float32`, `finite=True`)
- **Integration Status:** Implemented as isolated FastAPI service (`8/8` `unittest` checks passing) and wired into Spring Boot behind `app.ml.enabled=false`.
- **Known Limitations:** Embeddings are cached statically in `.npy`/`.csv` and do not auto-sync when new schemes are added in MySQL unless regenerated offline; `schemes_cache.csv` has 4,703 rows aligned by row index at generation time.

---

## 4. Training Datasets & Label Distributions

### 4.1 Pairwise Recommendation Dataset (`beneficiary_scheme_training_set.csv`)
- **Rows / Shape:** `1,200` rows × `29` columns (`60` synthetic citizen queries across `15` scenario families, `20` candidate schemes per query).
- **Label Source:** Deterministic teacher rules in [waterfall_labeler.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/waterfall_labeler.py).
- **Actual Verified Label Distribution:**

| `relevance_grade` | Meaning | Count | Share |
| :---: | :--- | :---: | :---: |
| `0` | Irrelevant (`sim < 0.35`, or `DISJOINT` category/persona) | `867` | `72.25%` |
| `1` | Marginally Relevant (`0.35 <= sim < 0.60`, valid category/persona) | `322` | `26.83%` |
| `2` | Moderately Relevant (`0.60 <= sim < 0.80` or `sim >= 0.80` with `OVERLAP`) | `11` | `0.92%` |
| `3` | Highly Relevant (`sim >= 0.80` & `EXACT` category & valid persona) | `0` | `0.00%` |

- **PII / Protected Attribute Audit:** Verified `0` prohibited columns (`caste*`, `gender*`, `disability*`, `aadhaar*`, `pan*`, `account*`, `bank*`, `ifsc*`, `address`, `bpl_required`) in CSV and training feature sets.

### 4.2 Unlabeled Human Gold Benchmark (`remediation/`)
- `remediation/data/benchmark_candidate_pairs_unlabeled.csv`: `500` candidate pairs across `25` scenarios (`20` candidates/scenario).
- `remediation/annotation/annotator_A_sheet.csv` & `annotator_B_sheet.csv`: `500` rows each; **`0` non-null annotations** in either sheet (`PENDING_HUMAN_ANNOTATION`).

### 4.3 Document Anomaly Partition (`model3_data_prep.py`)
- Extracted at runtime from MySQL `documents` (`93` rows when trained):
  - `23` verified normal operational rows (`workflow_id` `7`, `9`, `12`)
  - `43` operational anomaly candidates (including `42` 5-byte dummy files)
  - `27` curated test-suite rows (strictly excluded from training)

---

## 5. Splitting Methodology & Data Leakage Audit

| Pipeline | Grouping Key | Train / Val / Test Split | Split Label Counts (`0 / 1 / 2`) | Leakage & Methodological Findings |
| :--- | :--- | :--- | :--- | :--- |
| **Model 1 (`train_model.py`)** | `scenario_family_id` | `10 / 2 / 3` families (`800 / 160 / 240` rows; `40 / 8 / 12` queries) | Train `581/210/9`; Val `115/44/1`; Test `171/68/1` | Zero family/query overlap (`train_val_test_splits.json`), `OrdinalEncoder` fit only on train. **Critical issue:** Labels are a deterministic rule of input features (`semantic_similarity`, category, persona); `Grade 2` has only `1` val and `1` test row; `sample_candidates_for_query` uses artificial stratified candidate pools (`6` same-state sector, `4` diff-state sector, `5` broad, `5` disjoint) rather than real retrieval pools; includes statutory cap features (`income_margin_normalized`, `age_in_bounds_flag`, `doc_readiness_ratio`). |
| **Model 2 (`model2_data_prep.py`)** | `scenario_family_id` | `GroupShuffleSplit` (`9 / 3 / 3` families; `720 / 240 / 240` rows) | Test `186 / 53 / 1` (RF & XGB); Val `169 / 70 / 1` | Zero family overlap; zero PII/statutory leakage. **Critical issue:** Same deterministic rule-teacher circularity; `Grade 2` test support = `1`; `3` of `8` features (`adjacent_sector_flag`, `scheme_verified_prior`, `log_scheme_recommendations`) are constant across all rows; Model 1 & Model 2 use different family partitions on the same CSV (`int(0.7*15)` vs `GroupShuffleSplit(0.6/0.2/0.2)`). |
| **Model 3 (`model3_data_prep.py`)** | Test filename holdout + operational rule filter | Fit on `23` operational rows; Eval on `27` test + `43` op-anomaly | Unsupervised (`0` fraud labels) | Zero `test-documents/` IDs leaked into fit (`validate_test_suite_isolation` passes). **Critical issue:** `N=23` training pool is heavily duplicated across only `3` workflows (`6` copies of `sample aadhar.pdf`, `5` of `student_certificate_Mahitha_K_corrected (1).pdf`, etc.), causing poor generalization to valid `.png` files and `0/43` sensitivity on operational anomalies. |

---

## 6. Isolation Forest Features & Threshold Selection

- **14 Features (`MODEL3_FEATURE_NAMES`, [model3_data_prep.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/model3_data_prep.py#L31-L46)):**
  - *OCR Density / Structure (5):* `ocr_char_count`, `ocr_word_count`, `alphanumeric_char_ratio`, `ocr_line_count`, `avg_word_length`
  - *File Size Ratios (2):* `file_size_bytes`, `file_size_to_char_ratio`
  - *Schema / Pattern Checks (7):* `missing_expected_field_count`, `aadhaar_pattern_valid`, `pan_pattern_valid`, `ifsc_pattern_valid`, `income_numerical_plausible`, `age_numerical_plausible`, `is_unclassified_doc`
  - *PII Protection:* Raw names, addresses, Aadhaar, PAN, and bank numbers are never stored in features; regex pattern flags are computed inside `extract_document_anomaly_features()` and reduced to `{0, 1}`. (Note: when `cls != "AADHAAR"`/`"PAN"`/`"BANK_PASSBOOK"`, the corresponding `*_pattern_valid` defaults to `1`.)
- **Threshold & Contamination Calibration ([train_anomaly_detector.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/train_anomaly_detector.py#L75-L154), [model3_anomaly_metadata.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/models/model3_anomaly_metadata.json#L284-L305)):**
  - Compared `contamination=0.05` (`mean=0.1687`, `2/23` outliers) vs. selected `contamination=0.08` (`mean=0.1240`, `2/23` outliers).
  - Scikit-learn `predict()` flags `decision_function(X) < 0.0`.
  - Operational triage bands in metadata:
    - `HIGH_RISK`: `decision_function < -0.05` (route to `MANUAL_REVIEW`)
    - `MEDIUM_RISK`: `-0.05 <= decision_function <= 0.05` (borderline / optional spot check)
    - `LOW_RISK`: `decision_function > 0.05`
  - **Empirical Threshold Failure:** Under `contamination=0.08` on `N=23`, `supermarket_receipt_invalid.pdf` scored `+0.0602` (`LOW_RISK`), and all `43` operational anomaly records (including `42` 5-byte files) failed to cross `< 0.0`, while `3` valid `.png` test documents fell below `-0.05` (`HIGH_RISK`).

---

## 7. FastAPI Implementation & Inference Endpoints

Implemented under [ml-engine/service/](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/app.py):

- **Exposed Endpoints:**
  1. `GET /api/v1/health` → `HealthResponse`: `{status, embeddingCount: 4703, embeddingDimension: 384, modelName: "all-MiniLM-L6-v2", offlineLoaded: true}`.
  2. `POST /api/v1/retrieve` → `RetrieveRequest{need: str (1..2000 chars), topK: StrictInt (1..100, default 30)}` returning `RetrieveResponse{results: [{schemeId, semanticSimilarity}], embeddingCount: 4703}`.
- **Safeguards Verified in [schemas.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/schemas.py) & [retriever.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/retriever.py):**
  - `HF_HUB_OFFLINE=1`, `TRANSFORMERS_OFFLINE=1`, `HF_HUB_DISABLE_TELEMETRY=1`, and `SentenceTransformer(..., local_files_only=True)` enforced before loading.
  - `ConfigDict(extra="forbid")` rejects unknown/sensitive beneficiary fields (caste, religion, gender, disability, income, age, Aadhaar, etc.) with HTTP `422`.
  - Alignment check verifies `scheme_embeddings.npy` `(4703, 384)` matches `schemes_cache.csv` `4,703` unique `scheme_id`s, finite values, and non-zero norms.
- **Verification Status:** `python -m unittest discover -s "ml-engine/service/tests" -p "test_*.py" -v` passed **8/8 tests** in `6.287s` during this audit.
- **Not Served:** FastAPI exposes **no endpoints** for LightGBM (`lightgbm_ranker_*.joblib`), Random Forest (`random_forest_recommender.joblib`), XGBoost (`xgboost_recommender.joblib`), or Isolation Forest (`isolation_forest_anomaly_detector.joblib`).

---

## 8. Spring Boot Integration Status

- **Integrated Components:**
  - [SemanticRetrievalClient.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/ai/SemanticRetrievalClient.java): `java.net.http.HttpClient` calling `POST /api/v1/retrieve` with `{need, topK}` only, single attempt (`0` retries), strict response validation, safe `Optional.empty()` fallback on outages/timeouts/malformed responses.
  - [SchemeRecommendationService.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/workflow/SchemeRecommendationService.java): Hybrid candidate-union (`findByActiveTrue()` + deduplicated semantic IDs via `findAllById()`), preserving `isRecommendable()`, `matchesRequestedState()`, `!hasIntentDomainMismatch()`, and existing `relevanceScore()` ordering.
  - [application.properties](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/resources/application.properties#L18-L21): `app.ml.enabled=false` (default), `app.ml.base-url=http://127.0.0.1:8000`, `app.ml.timeout-ms=2000`, `app.ml.top-k=30`.
- **Unintegrated / Decoupled:**
  - **Zero** Spring Boot code loads or calls LightGBM, Random Forest, XGBoost, or Isolation Forest.
  - **AIBERA (`EligibilityRankingService.java`)** and **`BeneficiaryProfileFusionService.java`** have zero ML dependencies and enforce all statutory eligibility and conflict rules deterministically.
