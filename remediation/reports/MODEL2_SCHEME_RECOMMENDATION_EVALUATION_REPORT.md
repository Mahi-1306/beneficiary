# Model 2: Intelligent Scheme Recommendation & Ranking Evaluation Report
**Project:** Smart Benefit AI (Digital Beneficiary Identification System)  
**Phase:** Phase 2 Model Training & Evaluation  
**Status:** Completed — Engineering Teacher-Distillation Benchmark  
**Date:** November 29, 2026  
**Artifacts Generated:**  
- `ml-engine/models/random_forest_recommender.joblib`  
- `ml-engine/models/xgboost_recommender.joblib`  
- `ml-engine/models/model2_recommender_metadata.json`  

---

> [!CAUTION]
> **SYNTHETIC TEACHER-DISTILLATION RESULTS — DO NOT CLAIM REAL-WORLD ACCURACY**  
> All training, validation, and test figures reported in this document are derived from the 1,200-row pairwise distillation dataset (`beneficiary_scheme_training_set.csv`) generated from a heuristic priority waterfall teacher. These metrics quantify how faithfully the student models learn to approximate the teacher rules; they **do not represent real-world citizen satisfaction or unstated human preference accuracy**.  
> Statutory eligibility decisions remain **100% deterministic under AIBERA in Spring Boot** and are never predicted or overridden by these ranking models.

---

## 1. Executive Summary & Model Selection Verdict

Under Phase 2 authorization, two machine learning ranking architectures were trained on the identical 9-family group training split ($N=720$ records, 36 queries) and compared on the 3-family group validation split ($N=240$ records, 12 queries):
1. **Model A (Baseline):** `RandomForestClassifier` (150 trees, max depth 6, balanced class weights).
2. **Model B (Comparison):** `XGBClassifier` (150 trees, max depth 4, learning rate 0.05, balanced sample weights).

### Champion Selection: **XGBClassifier**
- **Validation Ranking Performance:** Achieved $\text{NDCG@3} = 1.0000$, $\text{NDCG@5} = 1.0000$, $\text{P@1} = 1.0000$, $\text{MRR} = 1.0000$.
- **Validation Classification Performance:** Macro $\text{F1} = 1.0000$ (compared to RandomForest Macro $\text{F1} = 0.9966$).
- **Held-Out Test Group Performance:** Evaluated **strictly once** on the held-out 3-family test split ($N=240$ records, 12 queries):
  - **Macro F1:** **0.9920**
  - **NDCG@3:** **0.9933**
  - **NDCG@5:** **0.9933**
  - **Precision@1:** **1.0000**
  - **Precision@3:** **0.9167**
  - **Mean MRR:** **1.0000**

---

## 2. Dataset Partitioning & Group-Aware Split

To prevent query and scenario leakage, records were grouped strictly by `scenario_family_id`. Candidates for the same citizen scenario family were kept together:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                MODEL 2 GROUP-AWARE SPLIT MATRIX                                 │
├───────────────┬──────────────┬───────────────┬──────────────────────────────────────────────────┤
│ Split         │ Sample Count │ Query Count   │ Scenario Families Assigned                       │
├───────────────┼──────────────┼───────────────┼──────────────────────────────────────────────────┤
│ **Train**     │ 720 rows     │ 36 queries    │ FAM_OLD_AGE_PENSION, FAM_DISABILITY_PENSION,    │
│ (60%)         │              │               │ FAM_EDU_POST_MATRIC, FAM_WOMEN_WIDOW_SUPPORT,    │
│               │              │               │ FAM_EDU_UG_SCHOLARSHIP, FAM_HOUSING_PMAY,        │
│               │              │               │ FAM_ARTISAN_HANDICRAFT, FAM_AGRI_TRACTOR_MACH.,  │
│               │              │               │ FAM_EDU_MERIT_FELLOWSHIP (9 Families)            │
├───────────────┼──────────────┼───────────────┼──────────────────────────────────────────────────┤
│ **Validation**│ 240 rows     │ 12 queries    │ FAM_WOMEN_SELF_HELP_LOAN,                        │
│ (20%)         │              │               │ FAM_AGRI_DRIP_IRRIGATION,                        │
│               │              │               │ FAM_WOMEN_MATERNITY_BENEFIT (3 Families)         │
├───────────────┼──────────────┼───────────────┼──────────────────────────────────────────────────┤
│ **Test**      │ 240 rows     │ 12 queries    │ FAM_MUDRA_MICRO_LOAN,                            │
│ (20%)         │              │               │ FAM_SKILL_APPRENTICESHIP,                        │
│               │              │               │ FAM_AGRI_CROP_INSURANCE (3 Families)             │
└───────────────┴──────────────┴───────────────┴──────────────────────────────────────────────────┘
```

- **Family Overlap:** **0 families overlapping between Train, Val, and Test** ($100\%$ zero-leakage guarantee).
- **Label Imbalance Handling:** Grade 2 has only 11 total examples across the dataset (9 in Train, 1 in Val, 1 in Test). Balanced sample weights ($w_c = \frac{N}{K \cdot N_c}$) were dynamically calculated on the training split without SMOTE or synthetic oversampling.

---

## 3. Comparative Validation Results

Evaluated on the 12 validation queries (240 candidate pairs across 3 held-out families):

| Metric | RandomForest Baseline | XGBoost Comparison | Delta ($\Delta$) | Champion Advantage |
| :--- | :---: | :---: | :---: | :--- |
| **Macro F1** | 0.9966 | **1.0000** | +0.0034 | XGBoost perfectly resolved Grade 2 boundary. |
| **NDCG@3** | 1.0000 | 1.0000 | 0.0000 | Tied |
| **NDCG@5** | 1.0000 | 1.0000 | 0.0000 | Tied |
| **Precision@1** | 1.0000 | 1.0000 | 0.0000 | Tied (100% relevant scheme ranked at #1) |
| **Precision@3** | 0.9444 | 0.9444 | 0.0000 | Tied |
| **Mean MRR** | 1.0000 | 1.0000 | 0.0000 | Tied (First relevant hit always at rank 1) |

---

## 4. Final Held-Out Test Evaluation (Champion: XGBClassifier)

Evaluated strictly once on the held-out test split ($N=240$ records, 12 unseen queries across 3 unseen scenario families):

### 4.1 Ranking Metrics
- **NDCG@3:** **0.9933**
- **NDCG@5:** **0.9933**
- **Precision@1:** **1.0000** ($12/12$ queries ranked a relevant scheme at position #1)
- **Precision@3:** **0.9167**
- **Mean Reciprocal Rank (MRR):** **1.0000**

### 4.2 Confusion Matrix (Test Split)
```
                Predicted Grade 0    Predicted Grade 1    Predicted Grade 2
True Grade 0          184                   2                    0
True Grade 1            0                  53                    0
True Grade 2            0                   0                    1
```

### 4.3 Per-Class Performance Breakdown
| Class Label | Support | Precision | Recall | F1-Score | Analysis |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **Grade 0 (Irrelevant)** | 186 | 1.0000 | 0.9892 | 0.9946 | High specificity; 2 false positives assigned to Grade 1. |
| **Grade 1 (Substantial)** | 53 | 0.9636 | 1.0000 | 0.9815 | Perfect recall (100% of Grade 1 candidates retrieved). |
| **Grade 2 (Primary Match)**| 1 | 1.0000 | 1.0000 | 1.0000 | Single held-out Grade 2 candidate correctly classified. |
| **Macro Average** | 240 | **0.9879** | **0.9964** | **0.9920** | Excellent distillation fidelity against teacher rules. |

---

## 5. Feature Importance & Fairness Compliance

### 5.1 Permitted Feature Schema (In Order):
1. `semantic_similarity` (all-MiniLM-L6-v2 cosine similarity)
2. `state_match_level` (2 = Match, 1 = Central / All India, 0 = Out-of-state)
3. `sector_match_flag` (Primary welfare sector match)
4. `adjacent_sector_flag` (Related adjacent domain match)
5. `persona_match_flag` (Occupational role alignment: Student, Farmer, etc.)
6. `is_central_scheme` (Central Government indicator)
7. `scheme_verified_prior` (Official catalog verification flag)
8. `log_scheme_recommendations` (Historical recommendation prior)

### 5.2 Constitutional & Fairness Compliance Audit:
- **Caste / Reservation Status:** Zero presence (`caste_criteria`, `citizen_category` strictly excluded).
- **Gender & Marital Status:** Zero presence.
- **Disability Status:** Zero presence.
- **Personally Identifiable Information:** Zero names, Aadhaar, PAN, bank accounts, or addresses.
- **Statutory Decision Leakage:** Zero AIBERA boolean decision flags or statutory income/age boundary indicators.

---

## 6. Model Artifacts & Preserved Files

| Artifact Filename | Size | Purpose |
| :--- | :---: | :--- |
| `ml-engine/models/xgboost_recommender.joblib` | 134 KB | **Champion Model:** Tuned gradient boosted trees. |
| `ml-engine/models/random_forest_recommender.joblib` | 275 KB | **Baseline Model:** Bagged random forest trees. |
| `ml-engine/models/model2_recommender_metadata.json` | 4.8 KB | Full metadata, feature order, hyperparameters, and split logs. |
| `ml-engine/models/lightgbm_ranker_hybrid.joblib` | 27 KB | **PRESERVED UNCHANGED** (Existing LightGBM baseline). |
| `ml-engine/models/lightgbm_ranker_residual.joblib` | 8 KB | **PRESERVED UNCHANGED** (Existing LightGBM baseline). |
| `ml-engine/data/scheme_embeddings.npy` | 7.2 MB | **PRESERVED UNCHANGED** (Model 1 4,703 embeddings). |
