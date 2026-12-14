# Smart Benefit AI — Research Methodology Limitations & Scientific Integrity Audit

**Document:** `RESEARCH_METHODOLOGY_LIMITATIONS.md`  
**Date:** 2026-12-10  
**Scope:** Scientific Integrity Audit of Training Data (`1,200` rows), Pilot Evaluation Pool (`50` pairs), Feature Schemas, and AI-Generated Evaluation Labels.

---

## 1. Training vs. Pilot Evaluation Overlap Audit

| Dimension | Measured Result | Severity & Impact |
| :--- | :--- | :--- |
| Exact `(query_text, scheme_id)` pair overlap | **`0 / 50`** | Safe against verbatim pair memorization. |
| Literal `scenario_family_id` string overlap | `0` (`BENCH_FAM_*` vs. `FAM_*`) | Misleadingly clean because family IDs were merely renamed. |
| **Query text exact & semantic overlap** | **`1` identical (`cosine = 1.0`) + `15 / 25` (`60%`) pilot queries at `cosine ≥ 0.769`** | **HIGH LEAKAGE RISK:** `BENCH_Q01` matches `FAM_EDU_UG_SCHOLARSHIP` byte-for-byte; `15` scenarios (`Q01, Q02, Q05–Q08, Q11–Q13, Q16, Q18, Q19, Q21, Q22, Q24`) are light synonym paraphrases of the `15` synthetic training families. |
| **Scheme ID overlap** | **`13 / 49` (`26.5%`) unique pilot schemes appear in `beneficiary_scheme_training_set.csv`** | **MODERATE:** `LightGBM` encodes `scheme_category`/`scheme_state`/`scheme_beneficiary_role` directly; shared schemes inflate generalization metrics vs. unseen catalog schemes. |

---

## 2. Feature Leakage & Degenerate Priors

1. **Statutory Boundary Mimicry in Model 1 (`LightGBM`):**
   - `lightgbm_ranker_hybrid.joblib` (`20` features) and `lightgbm_ranker_residual.joblib` (`19` features) directly ingest `citizen_age`, `income_margin_normalized`, `age_in_bounds_flag`, `doc_readiness_ratio`, `income_cap_status`, `age_min_status`, `age_max_status`, and `docs_status`. These leak AIBERA statutory rules into ML ranking.
2. **Degenerate Constant Features in Model 2 (`RandomForest`, `XGBoost`):**
   - In training and pilot extraction (`model2_data_prep.py`), `scheme_verified_prior` is hardcoded to `1` (ignoring MySQL `verified = 0` on all `49` pilot schemes) and `log_scheme_recommendations` is constantly `0.0` (`recommendation_count = 0` in MySQL & absent from `schemes_cache.csv`).
3. **Protected Attributes & Text-Implied Cues:**
   - Explicit columns (`caste_criteria`, `gender_criteria`, `disability_required`, `bpl_required`) are excluded from Models 1 & 2, **but** benchmark scenarios (`BENCH_Q03` `"girl"`, `Q04` `CASTE_CERTIFICATE`, `Q11–15` `"pregnant"/"women"/"widow"/"daughter"`, `Q19` `"divyang"`/`DISABILITY_CERTIFICATE`) still encode protected demographic identity inside natural-language query embeddings and `persona_match_flag`. Model fairness evaluations must therefore audit demographic parity separately.

---

## 3. Circularity & Synthetic Teacher Calibration Bias

- **Synthetic Training Ground Truth:** Models 1 and 2 were trained solely on pseudo-labels generated deterministically by `waterfall_labeler.py` (`Grade 0: 867`, `1: 322`, `2: 11`, `3: 0`). Evaluating them against `waterfall_labeler` gives near-`1.0` F1 by rule memorization; evaluating them against 4-level human/AI semantic grades reveals severe calibration failure (`Macro F1 = 0.125–0.203`).

---

## 4. Limitations of AI-Generated Evaluation & Small Pilot Pools

1. **Single AI Annotator (`AI_GENERATED` ≠ Human Ground Truth):**
   - `Pilot_AI_Annotated.xlsx` contains single-source AI ratings (`0` `INSUFFICIENT_INFORMATION` flags, `0` optional `uncertainty_note` borderline tags) — missing genuine human disagreement patterns, domain nuance, and ambiguity detection. Results must **never** be cited in an IEEE paper as human evaluation.
2. **Two Candidates Per Scenario (`K = 2`):**
   - Pairwise ordering over `2` items yields only `2! = 2` permutations (`random chance NDCG@1 > 0.50`). `NDCG@2` stays artificially high (`> 0.88`) whenever both scores are close or `>= 1` relevant item exists, hiding top-K precision/ranking defects that only appear at `K = 20` candidates (`NDCG@5`, `NDCG@10`).

---

## 5. Recommendations Before Full `500`-Pair Evaluation

1. **Collect Independent Double-Blind Human Pilot First:** Have two human domain reviewers independently annotate `Pilot_Annotator_A.xlsx` and `Pilot_Annotator_B.xlsx`, validate via `validate_pilot_submissions.py`, and gate on $\kappa_w \ge 0.75$ before scaling to `annotator_A_sheet.csv` / `annotator_B_sheet.csv` (`20` candidates/query across `500` pairs).
2. **Construct Truly Unseen Evaluation Queries:** Add new scenario families not paraphrased from the `15` training queries (removing `Q01` cosine `1.0` leakage).
3. **Never Claim Model 2 Classification Performance Until Retrained:** Only train/calibrate a 4-class recommender after genuine dual human gold labels exist, fixing degenerate `log_scheme_recommendations` and `scheme_verified_prior`.
4. **Retain Hybrid Retrieval + AIBERA Boundary:** Keep `all-MiniLM-L6-v2` semantic candidate union combined with Spring Boot deterministic state/domain filters (`SchemeRecommendationService`) and AIBERA (`EligibilityRankingService`).
