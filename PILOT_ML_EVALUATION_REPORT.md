# Smart Benefit AI — Pilot ML Evaluation Report (AI-Annotated 50-Pair Subset)

**Document:** `PILOT_ML_EVALUATION_REPORT.md`  
**Date:** 2026-12-10  
**Evaluation Script:** [evaluate_pilot_ai.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/evaluate_pilot_ai.py)  
**Comparison Table:** [PILOT_MODEL_COMPARISON.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/PILOT_MODEL_COMPARISON.csv)  
**Per-Scenario Results:** [PILOT_PER_SCENARIO_RESULTS.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/PILOT_PER_SCENARIO_RESULTS.csv)  

> [!IMPORTANT]
> **Methodological Disclaimer:** Metrics below evaluate frozen models/baselines (no retraining) against **50 `AI_GENERATED` pilot pairs (`2` candidates per scenario across `25` scenarios)**—**not** independent human gold annotations. Only `NDCG@1`, `NDCG@2`, `Precision@1`, `MRR`, and `Macro F1` (classifiers) are reported; `NDCG@5`/`NDCG@10` are invalid for `K=2` pools and omitted.

---

## 1. Track A vs. Track B Ranking Comparison (`25` Scenarios × `2` Candidates)

- **Relevance Thresholds:** `Precision@1` and `MRR` are primarily reported at threshold **`relevance_grade >= 2`** (substantial/direct match) and supplemented with soft threshold **`>= 1`** in `PILOT_MODEL_COMPARISON.csv`.
- **Track A (`TRACK_A_TOPICAL`):** Raw `relevance_grade` (`0–3`) regardless of state boundary. (`24 / 25` scenarios have non-zero ideal DCG; `BENCH_Q09` is `[0, 0]`.)
- **Track B (`TRACK_B_JURISDICTION_FILTERED`):** Out-of-state items (`jurisdiction_status = OUT_OF_STATE`) have effective utility zeroed (`y_accessible = 0`). (`23 / 25` scenarios have non-zero accessible DCG.)

### Track A — Topical Relevance Ranking (`all 25 scenarios`)

| Approach | `NDCG@1` | `NDCG@2` | `P@1 (rel≥2)` | `MRR (rel≥2)` | Ties | Out-of-State Top-1 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `1a_Keyword_Lexical_QueryOnly` | `0.8267` | `0.9142` | `0.60` | `0.64` | `2` | `7 / 25` (`28%`) |
| `1b_Keyword_Lexical_StateGated` | `0.7181` | `0.8795` | `0.56` | `0.62` | `2` | **`0 / 25` (`0%`)** |
| **`2_Semantic_allMiniLM_L6_v2`** | **`0.9067`** | **`0.9437`** | **`0.60`** | **`0.64`** | `0` | `7 / 25` (`28%`) |
| `3_Heuristic_Baseline_0.6Sim_0.2St_0.2Cat` | `0.7981` | `0.9091` | `0.56` | `0.62` | `0` | **`0 / 25` (`0%`)** |
| `4a_Model1_LightGBM_Hybrid_20feat` | `0.8571` | `0.9290` | `0.56` | `0.62` | `6` | `6 / 25` (`24%`) |
| `4b_Model1_LightGBM_Residual_19feat` | `0.8171` | `0.9142` | `0.52` | `0.60` | `9` | `4 / 25` (`16%`) |
| `5a_Model2_RandomForest_8feat` (`E[y]`) | `0.8838` | `0.9371` | `0.60` | `0.64` | `1` | `6 / 25` (`24%`) |
| `5b_Model2_XGBoost_8feat` (`E[y]`) | `0.8400` | `0.9208` | `0.52` | `0.60` | `2` | `6 / 25` (`24%`) |

### Track B — Jurisdiction-Filtered Effective Accessibility (`all 25 scenarios`)

| Approach | `NDCG@1` | `NDCG@2` | `NDCG@1 (23 non-0)` | `P@1 (rel≥2)` | `MRR (rel≥2)` | Out-of-State Top-1 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `1a_Keyword_Lexical_QueryOnly` | `0.5733` | `0.7938` | `0.6232` | `0.36` | `0.48` | `7 / 25` |
| `1b_Keyword_Lexical_StateGated` | `0.8133` | `0.8823` | `0.8841` | `0.56` | `0.58` | **`0 / 25`** |
| `2_Semantic_allMiniLM_L6_v2` | `0.6533` | `0.8233` | `0.7101` | `0.36` | `0.48` | `7 / 25` |
| **`3_Heuristic_Baseline_0.6Sim_0.2St_0.2Cat`** | **`0.8933`** | **`0.9119`** | **`0.9710`** | **`0.56`** | **`0.58`** | **`0 / 25`** |
| `4a_Model1_LightGBM_Hybrid_20feat` | `0.6667` | `0.8299` | `0.7246` | `0.36` | `0.48` | `6 / 25` |
| `4b_Model1_LightGBM_Residual_19feat` | `0.7067` | `0.8447` | `0.7681` | `0.40` | `0.50` | `4 / 25` |
| `5a_Model2_RandomForest_8feat` (`E[y]`) | `0.6933` | `0.8381` | `0.7536` | `0.40` | `0.50` | `6 / 25` |
| `5b_Model2_XGBoost_8feat` (`E[y]`) | `0.6533` | `0.8233` | `0.7101` | `0.32` | `0.46` | `6 / 25` |

---

## 2. Classification Evaluation & Technical Blockers (`Model 2`)

| Classifier (`classes_ = [0, 1, 2]`) | 4-Class Exact Accuracy | **4-Class Macro F1 (`0,1,2,3`)** | Diagnostic 3-Class Macro F1 (`Grade 3→2`) |
| :--- | :---: | :---: | :---: |
| **`RandomForestClassifier` (`8` features)** | `0.2800` (`14 / 50`) | **`0.1250`** | `0.2500` |
| **`XGBClassifier` (`8` features)** | `0.3400` (`17 / 50`) | **`0.2029`** | `0.3987` |

**Confusion Matrices (Rows = True AI Grade `[0, 1, 2, 3]`, Cols = Predicted `[0, 1, 2, 3]`):**
- **Random Forest (`4×4`):** `[[14, 1, 0, 0], [14, 0, 0, 0], [8, 4, 0, 0], [5, 1, 3, 0]]` (`41 / 50` rows predicted `0`!)
- **XGBoost (`4×4`):** `[[14, 1, 0, 0], [11, 3, 0, 0], [7, 5, 0, 0], [2, 2, 5, 0]]` (`34 / 50` rows predicted `0`!)

### Documented Technical Blockers & Findings
1. **Missing `Grade 3` Class in Model 2 Artifacts:** Because `beneficiary_scheme_training_set.csv` had `0` Grade 3 rows (`waterfall_labeler.py`), `classes_ = [0, 1, 2]` — recall on `9` Grade 3 pilot items is **strictly `0.0000`**, making 4-class classification impossible without retraining on human 4-level data.
2. **Severe Teacher-Threshold Calibration Mismatch:** Synthetic rule-teacher grades assigned `Grade 0` whenever cosine `< 0.35` and required `>= 0.80` for `Grade 3`, whereas AI pilot annotations awarded `21 / 50` pairs Grade `2` or `3` at practical MiniLM similarities (`~0.35–0.65`). As a result, RF/XGBoost drastically under-predict (`0` predictions dominate), even though their continuous `E[y]` preserves pairwise ranking reasonably on Track A (`NDCG@2 = 0.9371` / `0.9208`).
3. **Model 1 (`LightGBM`) Tie & OOV Rate:** `preprocessing_pipeline.joblib` encountered **`16` unseen categorical cells** (`-1`) across pilot rows, and shallow trees produced **`6` tied scenarios** (Hybrid) and **`9` tied scenarios** (Residual) out of `25`.
4. **Topical vs. Jurisdiction Contrast:** Unconstrained `all-MiniLM-L6-v2` wins Track A (`NDCG@1 = 0.9067`), while state-aware `Heuristic_Baseline` wins Track B (`NDCG@1 = 0.8933`, `0.9710` on non-zero accessible scenarios) with **`0` out-of-state Top-1 leaks**, validating Spring Boot's deterministic `matchesRequestedState()` guardrail (`1b_Keyword_Lexical_StateGated` also `0` leaks, Track B `NDCG@1 = 0.8133`).
5. **AIBERA Separation Preserved:** Neither relevance ranking nor jurisdiction filtering grants statutory eligibility; `EligibilityRankingService` remains the sole deterministic eligibility authority.
