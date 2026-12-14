# Phase 2 Human Gold Annotation Protocol & Statistical Verification Framework
# Smart Benefit AI – Recommendation Engine Remediation
**Document:** `remediation/reports/PHASE2_ANNOTATION_PROTOCOL.md`  
**Date:** November 2026  
**Status:** Protocol Formally Established — Annotation Sheets Prepared & Quarantined  
**Workspace:** `remediation/` (Isolated Experimental Workspace)  
**Deliverable Sheets:** `annotator_A_sheet.csv` & `annotator_B_sheet.csv` in `remediation/annotation/`  
**Guidelines Reference:** `remediation/annotation/ANNOTATION_GUIDELINES.md`  

---

## 1. Executive Summary & Purpose

Under formal authorization for **Phase 2: Human Gold Annotation Preparation & Collection**, this document establishes the binding scientific protocol for collecting, reconciling, and adjudicating independent human ground-truth judgments across the 500 candidate pairs generated in Phase 1.

### Core Objectives:
1. **Independent Dual-Blind Collection:** Two human annotators independently evaluate identical 500-pair candidate sets presented in independently randomized orders, with zero access to algorithmic scores, machine predictions, or teacher labels.
2. **Standardized 5-Level Rubric:** Explicit ordinal grading (Grades 0, 1, 2, 3) with an official escape hatch (`INSUFFICIENT_INFORMATION`) to prevent forced guessing on truncated records.
3. **Quadratic Weighted Agreement Metric:** Comprehensive agreement analysis using Cohen's Quadratic Weighted Kappa ($\kappa_w$) on ordinal pairs, with explicit separate reporting of insufficient-information cases.
4. **Senior Expert Adjudication:** Systematic dispute resolution where all discordant pairs ($R_1 \ne R_2$) and insufficient-information cases are adjudicated by a senior welfare domain expert.
5. **Cluster-Aware Statistical Framework:** Recognition that the 500 pairs represent 25 clusters of 20 candidates, requiring per-scenario reporting and scenario-level cluster bootstrap uncertainty quantification.
6. **Zero-Fabrication Commitment:** Absolute prohibition against synthetic, simulated, or automated label assignment.

---

## 2. Independent Annotation Sheets & Randomization Audit

To prevent cognitive ordering bias, position fatigue, and mutual influence, two distinct annotation sheets were generated using `remediation/src/prepare_annotation_sheets.py`.

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                              ANNOTATION SHEETS SPECIFICATION                                    │
├───────────────────────────────┬───────────────────────────────┬─────────────────────────────────┤
│ Dimension                     │ Annotator A Sheet             │ Annotator B Sheet               │
├───────────────────────────────┼───────────────────────────────┼─────────────────────────────────┤
│ **File Path**                 │ `annotator_A_sheet.csv`       │ `annotator_B_sheet.csv`         │
│ **Randomization Seed**        │ `seed = 101`                  │ `seed = 202`                    │
│ **Row Count**                 │ **Exactly 500 Candidate Pairs**│ **Exactly 500 Candidate Pairs**│
│ **Candidate Ordering**        │ Permutation A (Independent)   │ Permutation B (Independent)     │
│ **First 3 Pair IDs**          │ `BENCH_Q01_SCH_4332`,         │ `BENCH_Q16_SCH_1634`,           │
│                               │ `BENCH_Q19_SCH_2786`,         │ `BENCH_Q17_SCH_2234`,           │
│                               │ `BENCH_Q06_SCH_2135`          │ `BENCH_Q02_SCH_3992`            │
│ **Pair ID Match Rate**        │ **100.0% Exact Match**        │ **100.0% Exact Match**          │
│ **Pre-Filled Suggestions**    │ **None (100% Blank)**         │ **None (100% Blank)**           │
│ **Leaked Scores / Metadata**  │ **Zero (100% Blind)**         │ **Zero (100% Blind)**           │
└───────────────────────────────┴───────────────────────────────┴─────────────────────────────────┘
```

### Information Isolation Verification:
The exported sheets present **strictly**:
1. Citizen situation: `query_text`, `citizen_state`, `citizen_age`, `citizen_income`, `citizen_persona`, `citizen_held_docs`.
2. Official scheme data: `scheme_id`, `scheme_name`, `scheme_category`, `scheme_state`, `scheme_description`, `scheme_benefits`, `scheme_eligibility`.
3. Blank annotation inputs: `relevance_grade`, `insufficient_information_flag`, `reasoning_note`, `uncertainty_note`.

All retrieval-source tags (`candidate_source`), similarity scores, teacher labels, and AIBERA rule flags remain strictly quarantined in `benchmark_candidate_pairs_provenance.csv` and are completely inaccessible to the annotators.

---

## 3. The 5-Level Ordinal Rubric & Binding Rules

Annotators evaluate:
> *"Based on the citizen's stated need, life situation, and the official scheme's objectives, intended beneficiaries, and assistance, how relevant and valuable is this scheme for addressing the citizen's problem?"*

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                             BINDING RELEVANCE SCORING CRITERIA                                  │
├───────┬─────────────────────────────┬───────────────────────────────────────────────────────────┤
│ Grade │ Official Label              │ Definitive Operational Criteria                           │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **0** │ **Irrelevant**              │ Does not meaningfully address the stated need. Unrelated   │
│       │                             │ welfare sector or strictly conflicting target persona.    │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **1** │ **Marginally Relevant**     │ Broadly related sector, but weak, indirect, or peripheral │
│       │                             │ utility. Community/literacy camps; institutional grants.  │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **2** │ **Moderately Relevant**     │ Substantial assistance in the correct area, but partial or│
│       │                             │ indirect (e.g. laptop/books for tuition; seeds for loss). │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **3** │ **Highly Relevant**         │ Directly and specifically addresses the citizen's stated  │
│       │                             │ need and life situation. Top statutory priority.          │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **?** │ **INSUFFICIENT_INFORMATION**│ Official scheme text is genuinely inadequate or ambiguous;│
│       │                             │ escalated directly to Senior Expert adjudication.         │
└───────┴─────────────────────────────┴───────────────────────────────────────────────────────────┘
```

### Seven Non-Negotiable Operational Directives:
1. **Topical Relevance vs Statutory Eligibility:** Annotators judge whether the scheme addresses the citizen's need. They must **never penalize** a scheme because the citizen resides in another state or exceeds an income ceiling. An out-of-state scheme that solves the crisis is Grade 3 or 2. Geographic and statutory eligibility are evaluated separately by AIBERA.
2. **Nationwide Geographic Scope is Not Individual Eligibility:** Central schemes (`"All India"`) apply nationally, but annotators must judge topical relevance to the citizen's specific crisis.
3. **Beneficiary Alignment (Individual vs. Institutional):** Distinguish individual citizen entitlements from cooperative, gram panchayat, or commercial factory grants. Institutional schemes providing no direct citizen aid are capped at Grade 0 or 1.
4. **No Assumption of Unstated Conditions:** Do not invent assumed restrictions not found in the official text.
5. **Zero Grade Quotas:** Grade each pair on its own merits without forcing artificial percentages.
6. **Use `INSUFFICIENT_INFORMATION` Rather Than Guessing:** Ambiguous or truncated records are marked for senior expert review.
7. **Strict Reviewer Blinding:** Annotators must not communicate until both completed sheets are formally submitted.

---

## 4. Agreement Measurement & Adjudication Mathematical Framework

### 4.1 Quadratic Weighted Cohen's Kappa ($\kappa_w$)
For ordinal relevance ratings ($0, 1, 2, 3$), standard percentage agreement is scientifically insufficient because it treats a minor disagreement (Grade 2 vs. Grade 3) with the identical penalty as a catastrophic disagreement (Grade 0 vs. Grade 3).

The protocol mandates **Cohen's Quadratic Weighted Kappa**:
$$\kappa_w = 1 - \frac{\sum_{i=0}^3 \sum_{j=0}^3 w_{ij} O_{ij}}{\sum_{i=0}^3 \sum_{j=0}^3 w_{ij} E_{ij}}$$
where:
* $O_{ij}$ is the observed proportion of candidate pairs assigned Grade $i$ by Reviewer A and Grade $j$ by Reviewer B.
* $E_{ij}$ is the expected proportion under chance agreement based on marginal totals:
  $$E_{ij} = \left(\sum_k O_{ik}\right) \times \left(\sum_k O_{kj}\right)$$
* $w_{ij}$ is the quadratic penalty weight:
  $$w_{ij} = \frac{(i - j)^2}{(k - 1)^2} = \frac{(i - j)^2}{3^2} = \frac{(i - j)^2}{9}$$

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                        QUADRATIC WEIGHT PENALTY MATRIX (w_ij)                                   │
├───────────────┬───────────────────┬───────────────────┬───────────────────┬─────────────────────┤
│               │ Reviewer B: Gr 0  │ Reviewer B: Gr 1  │ Reviewer B: Gr 2  │ Reviewer B: Gr 3    │
├───────────────┼───────────────────┼───────────────────┼───────────────────┼─────────────────────┤
│ **Rev A: Gr 0**│ **0.000** (Agree) │ 0.111 (Minor)     │ 0.444 (Moderate)  │ **1.000 (Severe)**  │
│ **Rev A: Gr 1**│ 0.111 (Minor)     │ **0.000** (Agree) │ 0.111 (Minor)     │ 0.444 (Moderate)    │
│ **Rev A: Gr 2**│ 0.444 (Moderate)  │ 0.111 (Minor)     │ **0.000** (Agree) │ 0.111 (Minor)       │
│ **Rev A: Gr 3**│ **1.000 (Severe)**│ 0.444 (Moderate)  │ 0.111 (Minor)     │ **0.000** (Agree)   │
└───────────────┴───────────────────┴───────────────────┴───────────────────┴─────────────────────┘
```

* **Interpretation Target:** Target agreement is **$\kappa_w \ge 0.70$ (Substantial Agreement)**.  
  *Note:* As mandated by user instructions, $\kappa_w \ge 0.70$ is an **agreement target**, not proof that labels are automatically correct.

---

### 4.2 Handling of `INSUFFICIENT_INFORMATION` Cases
* Pairs marked as `INSUFFICIENT_INFORMATION` represent non-ordinal labels and **cannot be mathematically averaged into an ordinal distance matrix**.
* **Zero Conversion Rule:** Insufficient-information cases will **NEVER be silently converted to Grade 0**.
* **Sample Size Transparency:**
  - If $N_{\text{insuf}}$ pairs are marked as insufficient information by either reviewer, they will be excluded from the initial $4 \times 4$ ordinal Kappa calculation.
  - The exact count $N_{\text{insuf}}$ and the effective sample size $N_{\text{ordinal}} = 500 - N_{\text{insuf}}$ will be prominently reported in the agreement report.
  - All $N_{\text{insuf}}$ pairs are escalated immediately to the Senior Adjudicator.

---

### 4.3 Senior Adjudication Workflow

```mermaid
flowchart TD
    RevA["Reviewer A Submission\n(500 Judgments)"]
    RevB["Reviewer B Submission\n(500 Judgments)"]

    RevA & RevB --> Match{"Do Reviewers Agree?\n(Grade A == Grade B)"}

    Match -->|Yes (Consensus)| Confirmed["Consensus Grade Accepted\n(Gold Ground Truth)"]
    Match -->|No (Disagreement)| Dispute["Disputed Pair Queue\n(Discordant Grades)"]
    Match -->|Either marked Insufficient| Insuf["Insufficient Information Queue"]

    Dispute & Insuf --> Adjudicator["Senior Welfare Domain Expert\n(Third Blind Evaluation)"]
    Adjudicator --> FinalLabel["Adjudicated Gold Label\n(Documented Justification)"]
    
    Confirmed & FinalLabel --> GoldBenchmark["Final Locked Benchmark:\nhuman_gold_benchmark.csv"]
```

#### Adjudication Records Preserved:
The final dataset `remediation/data/human_gold_benchmark.csv` will preserve:
* `pair_id`
* `reviewer_a_grade`
* `reviewer_b_grade`
* `initial_consensus` (1 if $R_A = R_B$, else 0)
* `adjudicated_grade` (Final ground-truth label: 0, 1, 2, or 3)
* `adjudication_reason` (Senior expert's documented reasoning)
* `adjudicator_id`

---

## 5. Statistical Reporting & Cluster-Aware Methodology

The 500 candidate pairs are **nested within 25 citizen queries** ($K=20$).

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               NESTED CLUSTER STRUCTURE (Q = 25)                                 │
├───────────────────────────────┬─────────────────────────────────────────────────────────────────┤
│ Number of Independent Clusters│ **25 Unique Citizen Scenarios** (5 per Sector, 10 States)       │
├───────────────────────────────┼─────────────────────────────────────────────────────────────────┤
│ Cluster Size ($K$)            │ **20 Candidate Schemes** per Scenario                           │
├───────────────────────────────┼─────────────────────────────────────────────────────────────────┤
│ Total Evaluated Pairs ($N$)   │ **$25 \times 20 = 500$ Pairs**                                  │
├───────────────────────────────┼─────────────────────────────────────────────────────────────────┤
│ Analytical Requirement        │ Candidate pairs within a scenario share query text and context. │
│                               │ Treating them as 500 i.i.d. observations violates independence. │
└───────────────────────────────┴─────────────────────────────────────────────────────────────────┘
```

### Statistical Deliverables Required Upon Collection:
1. **Overall Grade Distribution:** Absolute counts and percentages across Grades 0, 1, 2, and 3.
2. **Scenario-Level Distributions:** Breakdown of grades per scenario (verifying whether certain queries have 0 or multiple Grade 3s).
3. **Sector-Stratified Agreement:** Cohen's $\kappa_w$ evaluated separately across the 5 welfare sectors to detect domain-specific annotator ambiguity.
4. **Cluster Bootstrap Confidence Intervals:** Uncertainty bounds for ranking metrics will be estimated by resampling **scenarios ($Q=25$) with replacement**, not individual candidate rows.

---

## 6. Formal Protocol Sign-Off & Governance Statement

> [!IMPORTANT]
> **Phase 2 Governance Commitment:**
> 1. Annotation sheets `annotator_A_sheet.csv` and `annotator_B_sheet.csv` have been generated and independently randomized.
> 2. `ANNOTATION_GUIDELINES.md` has been authored and verified.
> 3. **Execution is now completely STOPPED.**
> 4. No synthetic, simulated, or automated labels will ever be created.
> 5. We await the receipt of actual human judgments from Reviewer A and Reviewer B before executing agreement calculations or senior adjudication.
> 6. No model training, threshold calibration, or Phase 3 work will occur without separate, explicit authorization.
