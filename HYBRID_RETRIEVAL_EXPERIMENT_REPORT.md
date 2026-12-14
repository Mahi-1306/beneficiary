# Smart Benefit AI — Offline Hybrid Retrieval Experiment Report (Phase 3)

**Document:** `HYBRID_RETRIEVAL_EXPERIMENT_REPORT.md`  
**Date:** 2026-12-12  
**Experiment Script:** [run_hybrid_experiments.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/run_hybrid_experiments.py)  
**Comparison CSV:** [HYBRID_RETRIEVAL_COMPARISON.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/HYBRID_RETRIEVAL_COMPARISON.csv)  
**Raw Summary JSON:** [hybrid_experiment_summary.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/human_annotation/coordinator/hybrid_experiment_summary.json)

> [!IMPORTANT]
> **Methodological Disclosure:** All pilot evaluation metrics in this report are measured on the **50-pair (`25` scenarios × `2` candidates per scenario) `AI_GENERATED` exploratory development benchmark** ([pilot_ai_annotations.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/human_annotation/coordinator/pilot_ai_annotations.csv)). These are **NOT** independent human gold-standard labels. Furthermore, `15/25` pilot scenarios overlap query text/templates with synthetic training data, `NDCG@5`/`NDCG@10` are invalid for `K=2`, and no statistical superiority claims can be drawn from `25` scenarios.

---

## 1. Pre-Specified Experimental Configurations (Frozen Before Measurement)

To avoid post-hoc tuning on the `50`-pair exploratory set, all `7` retrieval configurations and hyperparameters (`LEX_SATURATION_K = 200.0`, `RRF_K = 60`, and the explicit 3-tier jurisdiction ordering) were fixed in [run_hybrid_experiments.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/run_hybrid_experiments.py#L60-L316) prior to execution:

| Config ID | Candidate Scoring Rule | Jurisdiction Handling | Sensitivity / Eligibility Guardrails |
| :--- | :--- | :--- | :--- |
| `Exp1_Keyword_Baseline` | Deterministic Java lexical + intent token score with `requested_state = citizen_state` | Legacy `matchesRequestedState` / state term boost inside lexical score | No protected attributes, age, income, or docs used |
| `Exp2_Semantic_Baseline` | Pure `all-MiniLM-L6-v2` cosine similarity `clamped [0, 1]` | **Unfiltered** (ignores `OUT_OF_STATE` & `UNKNOWN`) | Query text only |
| `Exp3_Heuristic_Baseline` | `0.6 * sem + 0.2 * state_accessible_flag + 0.2 * cat_flag` | Additive state bonus (`+0.2` when `IN_STATE_MATCH` or `CENTRAL_ALL_INDIA`) | Query + state/category only |
| `Exp4_Semantic_Strict_Jurisdiction` | Tier sort `(jurisdiction_tier ASC, sem DESC, pair_id ASC)` | **Explicit 4-class -> 3-tier:** Tier `0` (`IN_STATE_MATCH`, `CENTRAL_ALL_INDIA`) > Tier `1` (`UNKNOWN`) > Tier `2` (`OUT_OF_STATE`) | No arbitrary state/category weights; `UNKNOWN` preserved |
| `Exp5_Semantic_Plus_Lexical_Jurisdiction` | Tier sort + `0.5 * sem + 0.5 * (lex / (lex + 200.0))` (topical lexical without state term inflation) | Explicit 3-tier gate | Equal linear blend (pre-specified) |
| `Exp6_Semantic_Lexical_Category_Jurisdiction` | Tier sort + `0.0` if `domain_mismatch` else `0.50 * sem + 0.30 * lex_norm + 0.20 * cat_score` (`EXACT=1.0`, `OVERLAP=0.5`, `DISJOINT=0.0`) | Explicit 3-tier gate + deterministic domain mismatch gate | Mirrors Java `hasIntentDomainMismatch` |
| `Exp7_RRF_Semantic_Lexical_Jurisdiction` | Tier sort + `1/(60 + rank_sem) + [1/(60 + rank_lex) if lex_norm > 0 else 0]` | Explicit 3-tier gate | Scale-invariant rank fusion (`k=60`) |

---

## 2. Exploratory Pilot Results (Track A: Topical vs. Track B: Jurisdiction-Filtered)

Remember from [PILOT_METRIC_CORRECTNESS_AUDIT.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/PILOT_METRIC_CORRECTNESS_AUDIT.md):
- **Track A (`all25` max = `0.9600`)** measures topical relevance regardless of state (`BENCH_Q09` has `[0, 0]`, giving `24` nonzero-ideal scenarios).
- **Track B (`all25` max = `0.9200`)** sets `accessible_grade = 0` for `OUT_OF_STATE` candidates (`BENCH_Q08` and `BENCH_Q09` have `[0, 0]`, giving `23` nonzero-ideal scenarios).
- Primary threshold for `P@1` and `MRR` is `grade >= 2` (`17/25` valid scenarios in Track A; `15/25` in Track B). `pilot_50` contains `0` `UNKNOWN` jurisdiction pairs (`unknown_top1_count = 0` across all rows).

### 2.1 Track A — Pure Topical Relevance (AI-Annotated Exploratory Set)

| Config ID | NDCG@1 (all25) | NDCG@1 (nz24) | NDCG@2 (all25) | P@1 (>=2) | MRR (>=2 valid) | Ties | OOS Top-1 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| `Exp1_Keyword_Baseline` | `0.7181` | `0.7480` | `0.8795` | `0.56` | `0.9118` | `2` | `0` |
| `Exp2_Semantic_Baseline` | **`0.9067`** | **`0.9444`** | **`0.9437`** | **`0.60`** | **`0.9412`** | `0` | **`7`** |
| `Exp3_Heuristic_Baseline` | `0.7981` | `0.8313` | `0.9091` | `0.56` | `0.9118` | `0` | `0` |
| `Exp4_Semantic_Strict_Jurisdiction` | `0.7981` | `0.8313` | `0.9091` | `0.56` | `0.9118` | `0` | `0` |
| `Exp5_Semantic_Plus_Lexical_Jurisdiction` | `0.7581` | `0.7897` | `0.8943` | `0.56` | `0.9118` | `0` | `0` |
| `Exp6_Semantic_Lexical_Category_Jurisdiction` | `0.7581` | `0.7897` | `0.8943` | `0.56` | `0.9118` | `1` | `0` |
| `Exp7_RRF_Semantic_Lexical_Jurisdiction` | `0.7581` | `0.7897` | `0.8943` | `0.56` | `0.9118` | `2` | `0` |

### 2.2 Track B — Jurisdiction-Accessible Relevance (AI-Annotated Exploratory Set)

| Config ID | NDCG@1 (all25) | NDCG@1 (nz23) | NDCG@2 (all25) | P@1 (>=2) | MRR (>=2 valid) | Ties | OOS Top-1 |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| `Exp1_Keyword_Baseline` | `0.8133` | `0.8841` | `0.8823` | `0.56` | `0.9667` | `2` | `0` |
| `Exp2_Semantic_Baseline` | `0.6533` | `0.7101` | `0.8233` | `0.36` | `0.8000` | `0` | **`7`** |
| `Exp3_Heuristic_Baseline` | **`0.8933`** | **`0.9710`** | **`0.9119`** | `0.56` | **`0.9667`** | `0` | **`0`** |
| `Exp4_Semantic_Strict_Jurisdiction` | **`0.8933`** | **`0.9710`** | **`0.9119`** | `0.56` | **`0.9667`** | `0` | **`0`** |
| `Exp5_Semantic_Plus_Lexical_Jurisdiction` | `0.8533` | `0.9275` | `0.8971` | `0.56` | `0.9667` | `0` | `0` |
| `Exp6_Semantic_Lexical_Category_Jurisdiction` | `0.8533` | `0.9275` | `0.8971` | `0.56` | `0.9667` | `1` | `0` |
| `Exp7_RRF_Semantic_Lexical_Jurisdiction` | `0.8533` | `0.9275` | `0.8971` | `0.56` | `0.9667` | `2` | `0` |

---

## 3. Technical Analysis & Findings

1. **Unfiltered Semantic Retrieval Fails Jurisdiction Compliance:**
   `Exp2_Semantic_Baseline` achieves `0.9067` (`nz24 = 0.9444`) on Track A topical relevance, confirming `all-MiniLM-L6-v2` effectively captures citizen intent. However, ignoring state boundaries produces **`7/25` (`28%`) out-of-state Top-1 recommendations**, dropping Track B `NDCG@1` to `0.6533` (`nz23 = 0.7101`).
2. **Jurisdiction-Gated Semantic Retrieval (`Exp4`) Resolves Track B Without Arbitrary Weights:**
   Simply pairing `all-MiniLM-L6-v2` with explicit jurisdiction tiering (`Exp4_Semantic_Strict_Jurisdiction`) eliminates all `7` out-of-state Top-1 leaks (`oos_top1 = 0`) and lifts Track B `NDCG@1` from `0.6533` to **`0.8933` (`nz23 = 0.9710`)**, tying `Exp3_Heuristic_Baseline` while avoiding arbitrary `+0.2` category/state heuristics. (`0.8933` is `0.0267` below the `0.9200` `all25` ceiling caused by `[0, 0]` ideal scenarios).
3. **Why Naive Lexical Blending & RRF Underperformed Pure Semantic Ranking Inside Tier 0 on `K=2` (`Exp5`–`Exp7`):**
   Adding 30–50% weight (`Exp5`, `Exp6`) or equal RRF rank voting (`Exp7`) from `java_lexical_score` lowered Track B `NDCG@1` by `-0.0400` (`0.8933` -> `0.8533`, `nz23` `0.9710` -> `0.9275`). Because `java_lexical_score` relies on raw substring occurrence checks and has weaker topical accuracy (`0.7181` Track A `NDCG@1`), equal/heavy lexical weighting overruled stronger semantic discrimination in within-tier comparisons. Note also that `RRF` across `K=2` candidates can only assign ranks `{1, 2}`, causing ties whenever semantic rank `1` has no positive lexical advantage over semantic rank `2` (`2` tied scenarios in `Exp7`).
4. **Role of Lexical Retrieval Going Forward:**
   On the full `4,703`-scheme catalog (not testable inside `K=2` candidate pairs), lexical/BM25 retrieval remains valuable for **exact scheme acronyms/names (e.g., PM-USP, PMFBY, NSAP)** and as the deterministic **zero-ML outage fallback** when FastAPI is unavailable or `app.ml.enabled=false`. However, lexical signals should not dominate semantic similarity (`50%` weight) or override `semanticSimilarity` blindly as current Java `compareCandidates()` does.
5. **AIBERA Isolation Preserved:**
   None of `Exp1`–`Exp7` read beneficiary income, age, gender, caste, disability, or uploaded documents; AIBERA remains untouched as the sole statutory eligibility engine.
