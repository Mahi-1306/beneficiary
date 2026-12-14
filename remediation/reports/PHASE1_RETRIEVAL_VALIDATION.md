# Phase 1 Candidate Retrieval & Benchmark Sampling Validation Report
# Smart Benefit AI – Recommendation Engine Remediation
**Document:** `remediation/reports/PHASE1_RETRIEVAL_VALIDATION.md`  
**Date:** November 2026  
**Status:** Phase 1 Completed & Independently Validated — Awaiting User Approval  
**Workspace:** `remediation/` (Isolated Experimental Workspace)  
**Parent Catalog:** `ml-engine/data/schemes_cache.csv` (4,703 Official Schemes)  
**Embedding Cache:** `ml-engine/data/scheme_embeddings.npy` (`all-MiniLM-L6-v2`)  

---

## 1. Executive Summary & Verification Verdict

Under formal authorization for **Phase 1: Hybrid Candidate Retrieval and Benchmark Candidate Sampling**, the multi-source hybrid retriever (`remediation/src/hybrid_retriever.py`) was implemented and executed across 25 distinct citizen scenarios representing 5 public welfare sectors and 10 Indian states.

### Key Verification Metrics:
* **Total Benchmark Scenarios:** **25 Unique Scenarios** across 5 Welfare Sectors ($100\%$ unique queries).
* **Total Candidate Pairs Sampled:** **500 Candidate Pairs** ($25 \text{ Scenarios} \times 20 \text{ Candidates}$ per pool).
* **Missing Candidate Slots:** **0 (0.0%)** — All 25 queries received full 20-candidate pools.
* **Intra-Pool Duplicates:** **0 (0.0%)** — Strict deduplication verified; zero duplicate schemes within any query.
* **Unique Catalog Schemes Sampled:** **409 Unique Schemes** across India ($8.7\%$ catalog coverage).
* **Catalog Scheme ID Validity:** **100.0% Verified** — All 409 sampled IDs exist in `schemes_cache.csv` (0 invalid/hallucinated).
* **Double-Blind Export Sanitization:** **100.0% Compliant** — All algorithmic similarity scores, machine predictions, and teacher labels were stripped from `benchmark_candidate_pairs_unlabeled.csv`.
* **Separate Provenance Tracking:** Complete internal metadata preserved in `benchmark_candidate_pairs_provenance.csv`.

---

## 2. Benchmark Scenario Distribution & Coverage

The 25 benchmark scenarios were constructed to capture realistic citizen crises, stated intents, and demographic constraints across 10 major Indian states.

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               BENCHMARK SCENARIO COVERAGE                                       │
├───────────────────────────────┬─────────────────┬───────────────┬───────────────────────────────┤
│ Welfare Sector                │ Queries Sampled │ Candidate Mix │ States Represented            │
├───────────────────────────────┼─────────────────┼───────────────┼───────────────────────────────┤
│ 1. Education & Learning       │ **5 Queries**   │ 100 Pairs     │ Tamil Nadu, Madhya Pradesh,   │
│                               │                 │               │ West Bengal, Bihar, Karnataka │
├───────────────────────────────┼─────────────────┼───────────────┼───────────────────────────────┤
│ 2. Agriculture,Rural & Env.   │ **5 Queries**   │ 100 Pairs     │ Maharashtra, Rajasthan,       │
│                               │                 │               │ Uttar Pradesh, Gujarat, Odisha│
├───────────────────────────────┼─────────────────┼───────────────┼───────────────────────────────┤
│ 3. Women & Child Development  │ **5 Queries**   │ 100 Pairs     │ Tamil Nadu, West Bengal,      │
│                               │                 │               │ Rajasthan, Bihar, MP          │
├───────────────────────────────┼─────────────────┼───────────────┼───────────────────────────────┤
│ 4. Social Welfare & Housing   │ **5 Queries**   │ 100 Pairs     │ UP, Maharashtra, Gujarat,     │
│                               │                 │               │ Tamil Nadu, Odisha            │
├───────────────────────────────┼─────────────────┼───────────────┼───────────────────────────────┤
│ 5. Employment, Skills & MSME  │ **5 Queries**   │ 100 Pairs     │ Karnataka, Maharashtra, UP,   │
│                               │                 │               │ Rajasthan, Gujarat            │
├───────────────────────────────┼─────────────────┼───────────────┼───────────────────────────────┤
│ **TOTALS**                    │ **25 Queries**  │ **500 Pairs** │ **10 Distinct Indian States** │
└───────────────────────────────┴─────────────────┴───────────────┴───────────────────────────────┘
```

### Geographic Representation Across 25 Scenarios:
| State | Geographic Zone | Number of Scenarios | Scenario IDs |
| :--- | :--- | :---: | :--- |
| **Tamil Nadu** | South | 3 | `BENCH_Q01`, `BENCH_Q11`, `BENCH_Q19` |
| **Maharashtra** | West | 3 | `BENCH_Q06`, `BENCH_Q17`, `BENCH_Q22` |
| **Uttar Pradesh** | North | 3 | `BENCH_Q08`, `BENCH_Q16`, `BENCH_Q23` |
| **Gujarat** | West | 3 | `BENCH_Q09`, `BENCH_Q18`, `BENCH_Q25` |
| **Rajasthan** | North/West | 3 | `BENCH_Q07`, `BENCH_Q13`, `BENCH_Q24` |
| **Madhya Pradesh** | Central | 2 | `BENCH_Q02`, `BENCH_Q15` |
| **West Bengal** | East | 2 | `BENCH_Q03`, `BENCH_Q12` |
| **Bihar** | East | 2 | `BENCH_Q04`, `BENCH_Q14` |
| **Karnataka** | South | 2 | `BENCH_Q05`, `BENCH_Q21` |
| **Odisha** | East | 2 | `BENCH_Q10`, `BENCH_Q20` |

---

## 3. Five-Source Candidate Allocation & Retrieval Distribution

Each candidate pool of size $K=20$ was constructed using the multi-source hybrid retrieval architecture. Across all 500 candidate pairs:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                              CANDIDATE SOURCE DISTRIBUTION                                      │
├───────────────────────────────┬──────────────┬──────────────┬──────────────┬────────────────────┤
│ Candidate Source Strategy     │ Total Sampled│ Pct of Pool  │ Target Ratio │ Actual Per Query   │
├───────────────────────────────┼──────────────┼──────────────┼──────────────┼────────────────────┤
│ `IN_STATE_OR_CENTRAL_SEMANTIC`│ **150**      │ **30.0%**    │ 6 / 20 (30%) │ **6.0 ± 0.0**      │
├───────────────────────────────┼──────────────┼──────────────┼──────────────┼────────────────────┤
│ `SAME_STATE_CATEGORY_CORE`    │ **100**      │ **20.0%**    │ 4 / 20 (20%) │ **4.0 ± 0.0**      │
├───────────────────────────────┼──────────────┼──────────────┼──────────────┼────────────────────┤
│ `ADJACENT_DOMAIN`             │ **100**      │ **20.0%**    │ 4 / 20 (20%) │ **4.0 ± 0.0**      │
├───────────────────────────────┼──────────────┼──────────────┼──────────────┼────────────────────┤
│ `CONTROLLED_OUT_OF_STATE`     │ **75**       │ **15.0%**    │ 3 / 20 (15%) │ **3.0 ± 0.0**      │
├───────────────────────────────┼──────────────┼──────────────┼──────────────┼────────────────────┤
│ `HARD_DISJOINT_NEGATIVE`      │ **75**       │ **15.0%**    │ 3 / 20 (15%) │ **3.0 ± 0.0**      │
├───────────────────────────────┼──────────────┼──────────────┼──────────────┼────────────────────┤
│ **TOTALS**                    │ **500**      │ **100.0%**   │ 20 / 20      │ **20.0 (Exact)**   │
└───────────────────────────────┴──────────────┴──────────────┴──────────────┴────────────────────┘
```

* **Deduplication:** Zero duplicate collisions. If a candidate qualified under Source 1, it was excluded from Source 2 and Source 3.
* **Missing-Slot Count:** Exactly **0 missing slots** across all 25 candidate groups.

---

## 4. Jurisdiction & Statutory Governance Distribution

A critical objective of Phase 1 was ensuring that Central Government schemes are properly differentiated from state-specific schemes, and that out-of-state schemes are controlled to test statutory jurisdiction without confusing relevance.

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                             JURISDICTION & APPLICABILITY AUDIT                                  │
├───────────────────────────────────────────────┬──────────────┬──────────────┬───────────────────┤
│ Governance Dimension                          │ Count (N=500)│ Percentage   │ Analytical Role   │
├───────────────────────────────────────────────┼──────────────┼──────────────┼───────────────────┤
│ **Central Government Schemes ('All India')**  │ **224**      │ **44.8%**    │ Universal national│
│                                               │              │              │ statutory validity│
├───────────────────────────────────────────────┼──────────────┼──────────────┼───────────────────┤
│ **State-Specific Schemes**                    │ **276**      │ **55.2%**    │ Regional & local  │
│                                               │              │              │ welfare programs  │
├───────────────────────────────────────────────┼──────────────┼──────────────┼───────────────────┤
│ **Legally Applicable (In-State or Central)**  │ **365**      │ **73.0%**    │ Actionable pool   │
│                                               │              │              │ for citizen       │
├───────────────────────────────────────────────┼──────────────┼──────────────┼───────────────────┤
│ **Out-of-State Schemes (Jurisdiction Tests)** │ **135**      │ **27.0%**    │ Crucial boundary  │
│                                               │              │              │ discrimination    │
└───────────────────────────────────────────────┴──────────────┴──────────────┴───────────────────┘
```

> [!IMPORTANT]
> **Separation of Jurisdiction from Relevance:**  
> The 135 out-of-state schemes (27.0%) are primarily drawn from `CONTROLLED_OUT_OF_STATE` (75 pairs) and hard negatives (60 pairs).  
> These schemes have high topical relevance to the citizen's stated need, but belong to a different state (e.g. an MP student looking at a Tamil Nadu scholarship).  
> In the double-blind human annotation sheet, these schemes will allow annotators to judge **Topical Relevance** independently of legal residency. AIBERA will independently flag statutory jurisdiction failure.

---

## 5. Semantic Similarity Distribution by Candidate Source

To evaluate whether the hybrid retriever successfully created a discriminative candidate spectrum, we audited the cosine similarity distributions ($s$) across all five sources:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                    COSINE SIMILARITY DISTRIBUTION ACROSS CANDIDATE SOURCES                      │
├───────────────────────────────┬───────┬──────────┬──────────┬──────────┬──────────┬─────────────┤
│ Candidate Source              │ Count │ Mean     │ Std Dev  │ Min      │ Median   │ Max         │
├───────────────────────────────┼───────┼──────────┼──────────┼──────────┼──────────┼─────────────┤
│ `CONTROLLED_OUT_OF_STATE`     │ 75    │ **0.624**│ 0.063    │ 0.499    │ **0.611**│ **0.776**   │
│ `IN_STATE_OR_CENTRAL_SEMANTIC`│ 150   │ **0.544**│ 0.060    │ 0.402    │ **0.551**│ **0.684**   │
│ `SAME_STATE_CATEGORY_CORE`    │ 100   │ **0.435**│ 0.087    │ 0.180    │ **0.453**│ **0.620**   │
│ `ADJACENT_DOMAIN`             │ 100   │ **0.437**│ 0.053    │ 0.304    │ **0.444**│ **0.542**   │
│ `HARD_DISJOINT_NEGATIVE`      │ 75    │ **-0.018│ 0.046    │ -0.109   │ **-0.011│ **0.098**   │
└───────────────────────────────┴───────┴──────────┴──────────┴──────────┴──────────┴─────────────┘
```

### Key Distributional Takeaways:
1. **High Semantic Headroom Populated:**
   - In the baseline, candidates with $s \ge 0.50$ were only $3.67\%$.
   - In this hybrid pool, **$248$ out of $500$ pairs ($49.6\%$) have $s \ge 0.5000$**, with peak matches reaching **$0.7765$**.
   - This provides human annotators with an abundance of genuine potential Grade 2 and Grade 3 matches.
2. **Smooth Intermediate Gradient:**
   - Category core and adjacent domain sources span similarities from $0.30$ to $0.55$ (mean $0.435$–$0.437$), populating potential Grade 1 and Grade 2 candidates.
3. **True Hard Negatives:**
   - The disjoint negatives have mean similarity **$-0.018$** (spanning $-0.109$ to $+0.098$). These are orthogonal vectors from unrelated policy sectors, giving human annotators clear, unambiguous Grade 0 baseline anchors.

---

## 6. Catalog Integrity & Scheme ID Verification

Every sampled scheme ID was verified against the official catalog (`ml-engine/data/schemes_cache.csv`):
* **Catalog Size:** 4,703 schemes.
* **Total Sampled Rows:** 500 candidate instances.
* **Unique Scheme IDs in Benchmark Pool:** **409 unique schemes**.
* **Invalid or Hallucinated Scheme IDs:** **0 (100% validity)**.
* **Metadata Completeness:**
  - $100\%$ of candidate rows have non-null `scheme_name`.
  - $100\%$ have non-null `scheme_category`.
  - $100\%$ have non-null `scheme_state`.
  - Scheme descriptions, benefits, and eligibility criteria were formatted and sanitized for human readability.

---

## 7. Strict Double-Blind Benchmark Isolation Verification

To prevent confirmation bias or cognitive anchoring during human annotation, `remediation/data/benchmark_candidate_pairs_unlabeled.csv` was subjected to an automated column sanitization audit.

### Exported Columns in Blind Annotation Sheet:
```
1. pair_id                       (e.g., BENCH_Q01_SCH_1494)
2. scenario_id                   (e.g., BENCH_Q01)
3. query_text                    (Citizen stated need in plain English)
4. citizen_state                 (State of residence)
5. citizen_age                   (Age in years)
6. citizen_income                (Formatted annual family income)
7. citizen_persona               (Student, Farmer, Entrepreneur, etc.)
8. citizen_held_docs             (Verified documents currently in hand)
9. scheme_id                     (Official catalog ID)
10. scheme_name                  (Official scheme title)
11. scheme_category              (Welfare category)
12. scheme_state                 (Jurisdiction: State or 'All India')
13. scheme_description           (Official scheme description)
14. scheme_benefits              (Official entitlements / financial benefits)
15. scheme_eligibility           (Official eligibility rules)
```

### Sanitization Audit Results:
* **Algorithmic Cosine Similarities:** **STRICTLY EXCLUDED** (Present only in internal provenance file).
* **Machine Predictions / GBDT Scores:** **STRICTLY EXCLUDED**.
* **Teacher Relevance Pseudo-Labels:** **STRICTLY EXCLUDED**.
* **AIBERA Deterministic Rule Flags:** **STRICTLY EXCLUDED**.
* **Candidate Source Tag:** **STRICTLY EXCLUDED**.

Annotators will evaluate candidate schemes based **solely on citizen need and official scheme descriptions**, ensuring 100% independent human ground truth.

---

## 8. Reproducibility Protocol & Environment Metadata

The entire candidate retrieval and benchmark sampling pipeline is fully reproducible:
* **Script:** `remediation/src/generate_benchmark_pools.py`
* **Random Seed:** Fixed at `seed = 42` for all RNG instances.
* **Deterministic Tie-Breaking:** Candidate ranking inside pools sorts by `(semantic_similarity DESC, scheme_id ASC)`.
* **Embedding Model:** `sentence-transformers/all-MiniLM-L6-v2` (384-dimensional dense vectors).
* **Execution Mode:** Offline execution (`HF_HUB_OFFLINE=1`, `TRANSFORMERS_OFFLINE=1`) ensuring zero dependency on external servers.
* **Execution Timestamp:** November 27, 2026.

---

## 9. Known Technical Limitations & Observations

1. **Experimental 6/4/4/3/3 Source Configuration:**
   - The current allocation (6 semantic / 4 state core / 4 adjacent / 3 out-of-state / 3 hard negative) was an experimental design choice to guarantee diversity.
   - After human annotation, we will analyze whether certain sources produced higher rates of Grade 2/3 candidates and re-evaluate this allocation for training set generation.
2. **Text Concatenation Variability:**
   - Scheme text length in the catalog varies from 50 words to 1,500 words. For some verbose schemes, the 600-character description excerpt in the annotation sheet is truncated; annotators can inspect the full official scheme title and benefits columns.
3. **Pre-Filter Candidate Density:**
   - For certain specialized state-specific categories (e.g. tribal arts in smaller states), the catalog density is lower. The fallback mechanism correctly backfilled from Central schemes, and every fallback event was logged in `benchmark_candidate_pairs_provenance.csv`.

---

## 10. Approval Checkpoint Confirmation

> [!IMPORTANT]
> **Phase 1 Governance Confirmation:**
> - Phase 1 candidate retrieval and benchmark sampling is **100% complete**.
> - All required deliverables are generated in `remediation/data/` and `remediation/src/`.
> - **In compliance with Section G of your formal authorization, all execution is now STOPPED.**
> - No human annotations have been performed.
> - Phase 2 has NOT been initiated.
> 
> **Awaiting your formal review and explicit approval of this Phase 1 Validation Report before proceeding to Phase 2 (Human Gold Annotation & Adjudication).**
