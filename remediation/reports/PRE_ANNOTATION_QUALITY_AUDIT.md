# Pre-Annotation Quality Audit Report — Phase 1 Final Review
# Smart Benefit AI – Recommendation Engine Remediation
**Document:** `remediation/reports/PRE_ANNOTATION_QUALITY_AUDIT.md`  
**Date:** November 2026  
**Status:** Read-Only Audit Completed — Governance Findings & Binding Recommendations  
**Workspace:** `remediation/` (Isolated Experimental Workspace)  
**Target Benchmark:** `remediation/data/benchmark_candidate_pairs_unlabeled.csv` (500 Candidate Pairs)  
**Provenance Reference:** `remediation/data/benchmark_candidate_pairs_provenance.csv`  
**Scenarios Reference:** `remediation/data/benchmark_scenarios.csv` (25 Pilot Scenarios)  

---

## Executive Summary & Formal Audit Verdict

In accordance with user instructions, a comprehensive, read-only quality audit of the generated Phase 1 candidate pools was conducted prior to authorizing human annotation. 

### Audit Verdict: **PASS (WITH BINDING ANNOTATION PROTOCOLS)**
The candidate pools are structurally sound, completely deduplicated, 100% catalog-verified, and strictly isolated from machine predictions. The data is approved for human annotation subject to the binding governance protocols specified in Section 5.

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                 AUDIT AT A GLANCE (N = 500)                                     │
├───────────────────────────────────┬─────────────────────────────────────────────────────────────┤
│ 1. Candidate Pool Completeness    │ **500 Pairs across 25 Scenarios** (Exactly 20 per pool;     │
│                                   │ 0 missing slots; 0 intra-pool duplicate schemes).           │
├───────────────────────────────────┼─────────────────────────────────────────────────────────────┤
│ 2. Catalog Integrity              │ **409 Unique Schemes** sampled; 0 invalid/hallucinated IDs. │
├───────────────────────────────────┼─────────────────────────────────────────────────────────────┤
│ 3. Jurisdiction Verification      │ **365 Geographically In-Scope** (73.0%); **135 Out-of-State│
│                                   │ Schemes** (27.0%); **0 Mismatches** against ground truth.   │
├───────────────────────────────────┼─────────────────────────────────────────────────────────────┤
│ 4. Hard-Negative Spectrum         │ **75 Total**: 69 Obvious Unrelated (92.0%), 6 Potentially   │
│                                   │ Confusable (8.0%), 0 Insufficient Information (0.0%).       │
├───────────────────────────────────┼─────────────────────────────────────────────────────────────┤
│ 5. Double-Blind Sanitization      │ **100% Sanitized**: 0 similarity scores, 0 teacher labels,  │
│                                   │ 0 model scores, 0 AIBERA flags in the blind annotation sheet│
├───────────────────────────────────┼─────────────────────────────────────────────────────────────┤
│ 6. Information Sufficiency        │ **0 Null Fields** across all 500 pairs; 17 institutional/   │
│                                   │ organizational schemes identified requiring persona care.   │
└───────────────────────────────────┴─────────────────────────────────────────────────────────────┘
```

---

## Section 1: Rigorous Jurisdiction & Scope Verification

### 1.1 Critical Terminology Corrections
In earlier draft reports, terminology inadvertently conflated geographic applicability with individual statutory entitlement. This audit establishes three legally and methodologically precise definitions:

1. **"Nationwide Geographic Scope" (replaces "Universal Statutory Validity"):**
   - Applies to Central Government schemes (`scheme_state == 'All India'`).
   - *Meaning:* The scheme is administratively accessible across all Indian states and Union Territories.
   - *Correction:* It does **NOT** mean every citizen is legally entitled to it. A Central scheme still imposes strict statutory requirements (e.g. income ceilings, land ownership, age limits).
2. **"Geographically In-Scope" (replaces "Legally Applicable"):**
   - Defined strictly as:
     $$\text{Geographically In-Scope} \iff (\text{scheme\_state} == \text{citizen\_state}) \lor (\text{scheme\_state} == \text{'All India'})$$
   - *Meaning:* The citizen meets the state residency / jurisdictional criteria.
   - *Correction:* A scheme being geographically in-scope does **NOT** mean the citizen is individually eligible. A farmer in Maharashtra looking at a Maharashtra farm scheme is geographically in-scope, but remains ineligible if their annual income exceeds the statutory threshold.
3. **"Statutory Individual Eligibility":**
   - Evaluated strictly and exclusively by **AIBERA** (the deterministic rule engine).
   - Depends on the intersection of citizen age, income, caste, landholdings, and verified documentation.

---

### 1.2 Verification of Reported Figures & Discrepancy Analysis

A direct census was executed by merging `benchmark_candidate_pairs_provenance.csv` and `benchmark_scenarios.csv`, evaluating `computed_in_scope` directly against the raw `scheme_state` and `citizen_state` values without relying on candidate source labels.

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                             JURISDICTION CROSS-TABULATION AUDIT                                 │
├───────────────────────────────┬───────────────────────────────┬───────────────────┬─────────────┤
│ Candidate Source Strategy     │ Geographically In-Scope       │ Out-of-Scope      │ Total Pairs │
│                               │ (Citizen State or Central)    │ (Other State)     │ Sampled     │
├───────────────────────────────┼───────────────────────────────┼───────────────────┼─────────────┤
│ `IN_STATE_OR_CENTRAL_SEMANTIC`│ **150** (117 Central, 33 State)│ **0**             │ 150         │
│ `SAME_STATE_CATEGORY_CORE`    │ **100** (10 Central, 90 State)│ **0**             │ 100         │
│ `ADJACENT_DOMAIN`             │ **100** (86 Central, 14 State)│ **0**             │ 100         │
│ `CONTROLLED_OUT_OF_STATE`     │ **0**                         │ **75** (All State)│ 75          │
│ `HARD_DISJOINT_NEGATIVE`      │ **15** (11 Central, 4 State)  │ **60** (All State)│ 75          │
├───────────────────────────────┼───────────────────────────────┼───────────────────┼─────────────┤
│ **TOTALS**                    │ **365 (73.0%)**               │ **135 (27.0%)**   │ **500**     │
└───────────────────────────────┴───────────────────────────────┴───────────────────┴─────────────┘
```

#### Detailed Cross-Tabulation: Candidate Source vs. Central Scheme Status:
| Candidate Source Strategy | State-Specific Schemes | Central Government Schemes (`All India`) | Total Candidates |
| :--- | :---: | :---: | :---: |
| `IN_STATE_OR_CENTRAL_SEMANTIC` | 33 | 117 | 150 |
| `SAME_STATE_CATEGORY_CORE` | 90 | 10 | 100 |
| `ADJACENT_DOMAIN` | 14 | 86 | 100 |
| `CONTROLLED_OUT_OF_STATE` | 75 | 0 | 75 |
| `HARD_DISJOINT_NEGATIVE` | 64 | 11 | 75 |
| **TOTALS** | **276 (55.2%)** | **224 (44.8%)** | **500** |

#### Reconciliation of Reported Figures:
1. **75 Controlled Out-of-State Candidates:** Verified. Exactly 75 pairs come from `CONTROLLED_OUT_OF_STATE`, all of which are state-specific schemes from non-resident states ($100\%$ out-of-scope).
2. **75 Hard-Negative Candidates:** Verified. Exactly 75 pairs come from `HARD_DISJOINT_NEGATIVE`.
3. **135 Total Out-of-State Candidates:** Verified. Composed exactly of:
   $$\text{Total Out-of-State} = 75 \ (\text{from CONTROLLED\_OUT\_OF\_STATE}) + 60 \ (\text{from HARD\_DISJOINT\_NEGATIVE}) = \mathbf{135}$$
4. **60 Out-of-State Candidates Attributed to Hard Negatives:** Verified. Of the 75 hard negatives, 11 are Central, 4 are from the citizen's own state, and exactly 60 are from other states.
5. **365 Geographically In-Scope Candidates:** Verified. Composed of $150 + 100 + 100 + 0 + 15 = \mathbf{365}$.
6. **Mismatches / Classification Defects:** Exactly **0 mismatches** detected across all 500 records.

---

### 1.3 State-Level In-Scope Representation
The 365 geographically in-scope and 135 out-of-state candidates are distributed consistently across all 10 pilot states:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               STATE-LEVEL GEOGRAPHIC AUDIT                                      │
├─────────────────────┬──────────────┬────────────────────────┬─────────────────────┬─────────────┤
│ Citizen State       │ Query Count  │ In-Scope Candidates    │ Out-of-State Cands  │ Total Pairs │
├─────────────────────┼──────────────┼────────────────────────┼─────────────────────┼─────────────┤
│ Tamil Nadu          │ 3 Scenarios  │ 42 (70.0%)             │ 18 (30.0%)          │ 60          │
│ Maharashtra         │ 3 Scenarios  │ 45 (75.0%)             │ 15 (25.0%)          │ 60          │
│ Uttar Pradesh       │ 3 Scenarios  │ 45 (75.0%)             │ 15 (25.0%)          │ 60          │
│ Gujarat             │ 3 Scenarios  │ 48 (80.0%)             │ 12 (20.0%)          │ 60          │
│ Rajasthan           │ 3 Scenarios  │ 42 (70.0%)             │ 18 (30.0%)          │ 60          │
│ Madhya Pradesh      │ 2 Scenarios  │ 28 (70.0%)             │ 12 (30.0%)          │ 40          │
│ West Bengal         │ 2 Scenarios  │ 29 (72.5%)             │ 11 (27.5%)          │ 40          │
│ Bihar               │ 2 Scenarios  │ 29 (72.5%)             │ 11 (27.5%)          │ 40          │
│ Karnataka           │ 2 Scenarios  │ 28 (70.0%)             │ 12 (30.0%)          │ 40          │
│ Odisha              │ 2 Scenarios  │ 29 (72.5%)             │ 11 (27.5%)          │ 40          │
├─────────────────────┼──────────────┼────────────────────────┼─────────────────────┼─────────────┤
│ **TOTALS**          │ **25**       │ **365 (73.0%)**        │ **135 (27.0%)**     │ **500**     │
└─────────────────────┴──────────────┴────────────────────────┴─────────────────────┴─────────────┘
```

---

## Section 2: Audit of Hard-Negative Difficulty & Confusability

A critical requirement is assessing whether the 75 hard negatives are all "trivially easy" or whether they include realistic, boundary-testing challenges.

### 2.1 Categorization of the 75 Hard Negatives

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               HARD NEGATIVE SPECTRUM AUDIT                                      │
├─────────────────────────────────────────┬──────────────┬──────────────┬─────────────────────────┤
│ Negative Difficulty Classification      │ Count (N=75) │ Percentage   │ Diagnostic Role         │
├─────────────────────────────────────────┼──────────────┼──────────────┼─────────────────────────┤
│ **1. Obvious Unrelated Negatives**      │ **69**       │ **92.0%**    │ Unambiguous floor anchor│
│                                         │              │              │ (e.g. mining vs tuition)│
├─────────────────────────────────────────┼──────────────┼──────────────┼─────────────────────────┤
│ **2. Potentially Confusable Negatives**  │ **6**        │ **8.0%**     │ Surface semantic traps  │
│                                         │              │              │ requiring careful review│
├─────────────────────────────────────────┼──────────────┼──────────────┼─────────────────────────┤
│ **3. Insufficient Information**         │ **0**        │ **0.0%**     │ All 75 have adequate    │
│                                         │              │              │ descriptions & benefits │
└─────────────────────────────────────────┴──────────────┴──────────────┴─────────────────────────┘
```

### 2.2 Forensic Inspection of the 6 Potentially Confusable Negatives
These 6 pairs test whether an annotator (or model) relies on surface-level keyword matching or genuinely evaluates citizen crisis alignment:

1. **Pair `BENCH_Q01_SCH_3102` & `BENCH_Q01_SCH_4332`:**
   - *Citizen Need (`BENCH_Q01`):* 19-year-old student seeking an undergraduate degree college tuition freeship.
   - *Candidate Schemes:* *"Personality Development and Yogasan Training Camp for Schedule Caste"* & *"Taluka Level Personality Development and Yogasan Training Camp"*.
   - *Confusability Factor:* The scheme targets youth/students and offers stipend/lodging for a camp, but is an extracurricular wellness workshop under *Sports & Culture*, providing zero assistance for university tuition fees.
   - *True Human Grade:* **Grade 0 (Irrelevant)**.
2. **Pair `BENCH_Q04_SCH_4680`:**
   - *Citizen Need (`BENCH_Q04`):* College student in Bihar seeking hostel mess and boarding allowance.
   - *Candidate Scheme:* *"Young Achievers Awards"* (Scheme ID 4680) in *Sports & Culture*.
   - *Confusability Factor:* Mentions financial awards for young achievers, but is a competitive sports distinction, not a statutory hostel subsidy.
   - *True Human Grade:* **Grade 0 (Irrelevant)**.
3. **Pair `BENCH_Q04_SCH_2242` & `BENCH_Q04_SCH_2243`:**
   - *Citizen Need (`BENCH_Q04`):* College student seeking hostel allowance.
   - *Candidate Schemes:* *"Lifetime Contribution to Tiatr Awards (Commercial & Non-Commercial)"*.
   - *Confusability Factor:* Mentions cash prizes/awards under cultural schemes, completely disjoint from student accommodation.
   - *True Human Grade:* **Grade 0 (Irrelevant)**.
4. **Pair `BENCH_Q23_SCH_2997`:**
   - *Citizen Need (`BENCH_Q23`):* Urban street vendor in UP seeking working capital loan under PM SVANidhi.
   - *Candidate Scheme:* *"Orientation Courses in Dramatics"* (Scheme ID 2997).
   - *Confusability Factor:* Mentions training stipend, but applies to dramatic theater arts, not street vendor commerce.
   - *True Human Grade:* **Grade 0 (Irrelevant)**.

*Conclusion:* The hard negatives provide an excellent baseline floor: 92% are obvious rejections that anchor Grade 0, while 8% test surface-level keyword discrimination.

---

## Section 3: Audit of Annotation Information Sufficiency

To guarantee that human annotators can make reliable, reproducible relevance judgments, we audited the contents of `benchmark_candidate_pairs_unlabeled.csv`.

### 3.1 Field Completeness & Text Length Distribution
Across all 500 rows, there are **0 null values**:
* `query_text`: Length $69$ to $109$ characters (mean $87.4$ chars). Unambiguous stated needs.
* `scheme_name`: Length $8$ to $186$ characters (mean $51.4$ chars).
* `scheme_category`: Mean $39.9$ characters.
* `scheme_description`: Length $72$ to $300$ characters (mean $244.3$ chars).
* `scheme_benefits`: Length $19$ to $403$ characters (mean $317.7$ chars).
* `scheme_eligibility`: Length $40$ to $403$ characters (mean $332.3$ chars).

Pairs with both short description and short benefits ($< 50$ chars each): **0 pairs**.

---

### 3.2 Identification of Institutional vs. Individual Schemes
Our semantic audit identified **17 candidate schemes** whose official text references institutions, organizations, or collective bodies (e.g., *Gram Panchayats*, *Cooperative Societies*, *Educational Institutions*).

#### Key Confusable Institutional Examples:
1. **Pair `BENCH_Q09_SCH_0647` (Scenario `BENCH_Q09`):**
   - *Citizen Need:* Smallholder farmer in Gujarat seeking a solar irrigation pump for their farm borewell.
   - *Candidate Scheme:* *"Capital Subsidy Scheme for Setting Up Solar Plant in Milk Cooperatives in Gujarat State (Tribal Area)"* (Scheme ID 647).
   - *The Risk:* Both relate to "solar power" and "Gujarat agriculture". However, Scheme 647 targets **Milk Cooperative Societies**, not individual farmers. An individual cannot apply to set up an institutional solar plant.
   - *Guidance to Annotators:* This scheme must be rated **Grade 0 or Grade 1** (marginal institutional overlap), **NEVER Grade 2 or 3**.
2. **Pair `BENCH_Q01_SCH_1729` (Scenario `BENCH_Q01`):**
   - *Citizen Need:* Student in Tamil Nadu seeking college tuition freeship.
   - *Candidate Scheme:* *"Haryana Provision of Sports Equipment Scheme"* (Scheme ID 1729).
   - *Context:* Equipment is distributed to *Gram Panchayats* and community centers, not individual students.

#### Recommendation for Information Incompleteness:
In rare cases where an official scheme description omits critical exclusions (e.g. whether an artisan grant requires an MSME registration), annotators must **NOT** guess or force an arbitrary grade.  
They will be provided with an explicit outcome: **`INSUFFICIENT_INFORMATION` / `NEEDS_ADJUDICATION`**.

---

## Section 4: Verification of Benchmark Independence & Statistical Clustering

### 4.1 Structural Integrity & Double-Blind Verification
* **Scenario Count:** Exactly 25 distinct scenarios.
* **Pool Size:** Exactly 20 candidate schemes per scenario ($25 \times 20 = 500$ pairs).
* **ID Integrity:** All 409 unique scheme IDs exist in `schemes_cache.csv`.
* **Zero Contamination:** `benchmark_candidate_pairs_unlabeled.csv` contains:
  - ❌ ZERO Cosine Similarity Scores
  - ❌ ZERO LightGBM / GBDT Model Predictions
  - ❌ ZERO Heuristic Teacher Pseudo-Labels
  - ❌ ZERO AIBERA Rule Flags
  - ❌ ZERO Retrieval Source Metadata (`candidate_source` is strictly quarantined in `benchmark_candidate_pairs_provenance.csv`).

---

### 4.2 The Critical Statistical Clustering Effect

> [!IMPORTANT]
> **Methodological Mandate on Data Clustering:**  
> The 500 candidate pairs are **NOT 500 independent and identically distributed (i.i.d.) observations**.  
> They are **25 clusters of 20 candidate schemes**, where candidates within a cluster share the identical query, state, and citizen profile.

#### Implications for Downstream Evaluation:
1. **Per-Scenario Metric Aggregation:**  
   Ranking metrics (Precision@5, Recall@5, NDCG@5, MRR, MAP) must be computed **at the scenario level first**, and then macro-averaged across the 25 scenarios:
   $$\text{Macro-NDCG@5} = \frac{1}{25} \sum_{q=1}^{25} \text{NDCG@5}(q)$$
2. **Cluster Resampling for Uncertainty Quantification:**  
   Confidence intervals or hypothesis tests must **resample entire scenarios ($Q=25$) with replacement (Cluster Bootstrap)**. Treating candidate pairs as independent rows would artificially shrink standard errors and produce false statistical significance.
3. **Pilot Benchmark Framing:**  
   These 25 scenarios constitute a **rigorous pilot benchmark** designed to detect model collapse and distillation artifacts. They provide proof-of-concept verification, not exhaustive coverage of India's 1.4 billion citizens.

---

## Section 5: Standardized Double-Blind Annotation Rubric

Human annotators answer one primary evaluative question:
> **"Based solely on the citizen's stated need, life situation, and the official scheme objectives/benefits, how relevant and valuable is this scheme to addressing the citizen's problem?"**

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                           OFFICIAL 5-LEVEL RELEVANCE SCORING RUBRIC                             │
├───────┬─────────────────────────────┬───────────────────────────────────────────────────────────┤
│ Grade │ Category Name               │ Definitive Operational Criteria                           │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **0** │ **Irrelevant / Unrelated**  │ • Scheme belongs to an unrelated welfare sector.          │
│       │                             │ • Target beneficiary group strictly conflicts with persona│
│       │                             │   (e.g., student applying to commercial heavy industry).  │
│       │                             │ • Scheme provides zero utility for the stated crisis.     │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **1** │ **Marginally Relevant**     │ • Scheme belongs to a broadly related policy domain, but  │
│       │                             │   does not address the specific requested need.           │
│       │                             │ • Universal public benefit providing peripheral utility   │
│       │                             │   (e.g. general digital literacy camp for college fees).  │
│       │                             │ • Institutional grant where an individual need was stated.│
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **2** │ **Moderately Relevant**     │ • Scheme operates in the correct sector and provides      │
│       │                             │   substantial assistance, but is indirect or partial      │
│       │                             │   (e.g., textbook grant or laptop when tuition was asked).│
│       │                             │ • Strong general welfare scheme targeting this demographic│
│       │                             │   (e.g. general youth employment allowance).              │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **3** │ **Highly Relevant /         │ • Scheme directly, specifically, and comprehensively      │
│       │   Direct Match**            │   provides the exact assistance requested by the citizen. │
│       │                             │ • Target persona matches citizen's role exactly.          │
│       │                             │ • Top statutory priority for this specific citizen crisis.│
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **?** │ **Insufficient Info /       │ • Official scheme text is genuinely inadequate, truncated,│
│       │   Needs Adjudication**      │   or ambiguous to determine applicability or benefits.    │
│       │                             │ • Escalated directly to Senior Expert for adjudication.   │
└───────┴─────────────────────────────┴───────────────────────────────────────────────────────────┘
```

### Binding Operational Rules for Reviewers:
1. **Separation of Topical Relevance from Statutory Eligibility:**
   - Reviewers must **NEVER** penalize a scheme's relevance score because a citizen lives in another state or might exceed an income cap.
   - An out-of-state scheme that directly solves the need is **Grade 3 (Highly Relevant)**.
   - Statutory disqualifications are handled downstream by AIBERA.
2. **Zero Quota Forcing:**
   - Annotators must assign grades based purely on merit. There is no quota (e.g. no forced 5% Grade 3 or 50% Grade 0).

---

## Section 6: Comprehensive Risk Register & Controls

| Risk ID | Risk Description | Severity | Likelihood | Impact on Quality | Mandatory Mitigation Control |
| :---: | :--- | :---: | :---: | :--- | :--- |
| **QR-01** | **Cognitive Confirmation Bias** | **HIGH** | Medium | Annotators rate schemes based on machine predictions or similarity scores. | Double-blind export strips all scores, predictions, flags, and source metadata. |
| **QR-02** | **Inter-Annotator Drift** | **HIGH** | Medium | Annotators interpret Grade 1 vs 2 subjectively, lowering $\kappa_w$. | Standardized rubric with multi-domain concrete examples; Quadratic Weighted Kappa ($\kappa_w \ge 0.70$) gate. |
| **QR-03** | **Institutional Confusion** | **MEDIUM** | Medium | Annotators confuse cooperative/institutional schemes with individual welfare. | Explicit guidance in Section 3.2: Institutional schemes capped at Grade 0/1 for individuals. |
| **QR-04** | **Geographic Bias** | **HIGH** | High | Annotators erroneously rate an out-of-state scheme as Grade 0 due to state residency. | Rule 1 in Section 5 explicitly mandates evaluating topical relevance independently of state borders. |
| **QR-05** | **Clustered Variance Underestimation** | **MEDIUM** | High | Downstream evaluation overestimates metric confidence by treating pairs as i.i.d. | Cluster bootstrap resampling mandated at the scenario level ($Q=25$). |

---

## Section 7: Formal Pre-Annotation Verdict & Next Steps

### Formal Verdict: **PASS (WITH BINDING ANNOTATION PROTOCOLS)**

The Phase 1 candidate pools satisfy all technical, mathematical, and data integrity criteria:
- [x] Full candidate pool completeness ($25 \times 20 = 500$ pairs, 0 missing).
- [x] Zero intra-pool duplicate schemes.
- [x] Zero hallucinated scheme IDs.
- [x] 100% verified jurisdiction statistics (365 in-scope, 135 out-of-state, 0 mismatches).
- [x] Hard-negative spectrum confirmed (69 obvious, 6 confusable, 0 insufficient).
- [x] Double-blind isolation verified (0 leaked scores/predictions).
- [x] 5-level rubric with "Insufficient Information" escape hatch established.

> [!IMPORTANT]
> **Governance Confirmation:**
> In accordance with your instructions:
> - No candidate pools have been modified or replaced.
> - No CSV files have been altered.
> - No models have been trained.
> - Human annotation has NOT begun.
> 
> **Execution is STOPPED. Awaiting your explicit authorization before initiating Phase 2 (Double-Blind Human Annotation & Senior Adjudication).**
