# Smart Benefit AI — Pilot Metric Correctness Audit (Phase 2)

**Document:** `PILOT_METRIC_CORRECTNESS_AUDIT.md`  
**Date:** 2026-12-12  
**Audited Script:** [evaluate_pilot_ai.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/evaluate_pilot_ai.py), [metrics.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/metrics.py)  
**Audited Output:** [PILOT_ML_EVALUATION_REPORT.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/PILOT_ML_EVALUATION_REPORT.md)

---

## 1. Line-by-Line Audit of Evaluation Formulas & Behavior

| Verification Area | Status | Audit Finding |
| :--- | :---: | :--- |
| **NDCG gain & discount formula** | **VERIFIED** | `dcg_at_k()` (`metrics.py:10-21`) implements exponential gain $(2^{r_i}-1)/\log_2(i+2)$ (`log2(2)=1.0` at rank 1, `log2(3)=1.58496` at rank 2). `ndcg_at_k_single()` (`evaluate_pilot_ai.py:286-292`) normalizes against sorted ideal DCG over the same `K` cutoff. |
| **Zero-relevant-candidate scenarios** | **VERIFIED WITH CAVEAT** | When `ideal_dcg == 0.0` (`BENCH_Q09` has AI grades `[0, 0]` in Track A; `BENCH_Q08` and `BENCH_Q09` have accessible grades `[0, 0]` in Track B), `ndcg_at_k_single` returns `0.0`. Reporting `ndcg_at_1_all25` caps the maximum achievable score at **`24/25 = 0.9600` (Track A)** and **`23/25 = 0.9200` (Track B)**! Both `all25` and `nonzero_ideal` (`24` / `23`) are reported in `PILOT_MODEL_COMPARISON.csv`, so comparison tables must emphasize `nonzero_ideal` alongside `all25`. |
| **No-jurisdiction-accessible scenarios** | **VERIFIED WITH CAVEAT** | `BENCH_Q08` has `2` `OUT_OF_STATE` candidates (`[3, 0]` -> accessible `[0, 0]`) and `BENCH_Q09` has `[0, 0]`. In strict production filtering (`drop OUT_OF_STATE`), `BENCH_Q08` produces an empty accessible candidate set (must be handled cleanly as fallback/no match rather than crashed or penalized unevenly). |
| **Deterministic tie-breaking** | **VERIFIED WITH CAVEAT** | `evaluate_pilot_ai.py:314` sorts by `(score DESC, pair_id ASC)`. While deterministic, `pair_id` alphabetical order happens to pick lower `scheme_id`s blindly on ties (`2` ties for Keyword, `6` for LightGBM Hybrid, `9` for LightGBM Residual). `tied_scenarios` count is rightly exposed so inflated tie luck is visible. |
| **MRR & Precision@1 definitions** | **VERIFIED WITH CAVEAT** | Primary relevance threshold is `relevance_grade >= 2` (binary hit for substantial/direct match). Note only **`17/25`** scenarios in Track A and **`15/25`** in Track B contain any `>= 2` candidate, capping `all25` `P@1` and `MRR` at `0.68` (Track A) / `0.60` (Track B). Valid-query `MRR` (`0.9412` / `0.9667`) provides essential context. |
| **CRITICAL — Does Track B actually filter candidates?** | **DISCREPANCY DOCUMENTED** | **No.** In `evaluate_pilot_ai.py:424-438`, Track B only replaced `true_grade` with `accessible_grade = 0` for `OUT_OF_STATE` candidates, **then ranked unfiltered candidates by raw `score_col`** (`evaluate_pilot_ai.py:314`). Therefore, Track B penalized unfiltered models (`Semantic_allMiniLM_L6_v2`: `0.6533`) rather than testing *Semantic + Jurisdiction Filtering* (`0.9067` topical ranker paired with a jurisdiction gate!). |
| **Out-of-state leakage calculation** | **VERIFIED** | `evaluate_pilot_ai.py:318-319` increments `oos_top1` iff rank-1 candidate has `jurisdiction_status == "OUT_OF_STATE"`. `UNKNOWN` is not conflated with `OUT_OF_STATE` (`pilot_50` has `0` `UNKNOWN` rows; Phase 3/4 experiments must also count `unknown_top1_count` separately). |

---

## 2. Corrective Requirements Applied in Phase 3 & Phase 4

1. Phase 3 explicitly introduces **Actual Jurisdiction Filtering / Tiering** (`IN_STATE_MATCH` & `CENTRAL_ALL_INDIA` prioritized as Tier 1; `UNKNOWN` preserved in Tier 2; `OUT_OF_STATE` excluded/Tier 3), distinguishing unfiltered vs. jurisdiction-gated semantic retrieval.
2. Track A & Track B report `all25` AND `nonzero_ideal` (`24` / `23`) AND explicit `unknown_jurisdiction_top1_count`, `tied_scenarios`, and `strict_empty_scenarios`.
3. `NDCG@5` and `NDCG@10` remain excluded on `K=2` pilot comparisons; all pilot judgments remain flagged `AI_GENERATED`.
