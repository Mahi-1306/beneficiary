# Technical Review & Revision Assessment
# Smart Benefit AI – Scheme Recommendation Dataset Design
**Document:** `DATASET_DESIGN_REVIEW.md`  
**Revision:** 2.0 (Post-Review Final Assessment)  
**Date:** November 2026  
**Status:** Complete — Submitted for User Review & Explicit Approval  
**Complementary Document:** [DATASET_DESIGN.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/DATASET_DESIGN.md)

---

## 1. Summary of Identified Defects & Systematic Corrections

Across the review iterations, the dataset design was audited for statistical integrity, database fidelity, legal compliance, and ranking theory. Below is the complete record of defects identified and the definitive corrections made in Revision 3.0:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                             DEFECT IDENTIFICATION & CORRECTION MATRIX                          │
├──────┬──────────────────────────────────┬───────────────────────────────────────────────────────┤
│ #    │ Identified Defect                │ Systematic Correction Implemented in Revision 3.0     │
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 1    │ Pseudo-labels presented as       │ Explicitly framed Model Version 1 as a **weakly       │
│      │ objective "ground truth".        │ supervised student model distilling a heuristic       │
│      │                                  │ teacher**. Acknowledged that it approximates existing │
│      │                                  │ logic and does not discover unstated human preferences│
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 2    │ Overlapping thresholds and gaps  │ Formulated an **exhaustive deterministic waterfall**  │
│      │ in relevance grading.            │ partitioning the 3D space $(s, C, P)$ into exactly one│
│      │                                  │ grade ($0, 1, 2, 3$). Added boundary examples for     │
│      │                                  │ $0.3500$, $0.6000$, and $0.8000$.                     │
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 3    │ Conflating relevance with        │ Recommendation Relevance and Statutory Eligibility are│
│      │ statutory eligibility.           │ strictly decoupled into an orthogonal 2D matrix.      │
│      │                                  │ Relevant schemes are never labeled "irrelevant" due   │
│      │                                  │ to statutory barriers (Quadrant III Policy Gap).      │
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 4    │ Sensitive attributes smuggled    │ Caste, gender, and disability are **strictly banned** │
│      │ into relevance ranking.          │ from the ranking feature matrix. Derived persona flags│
│      │                                  │ are restricted strictly to occupational roles         │
│      │                                  │ (Student, Farmer, Artisan). Statutory checks are      │
│      │                                  │ isolated in Stage 2 (AIBERA).                         │
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 5    │ Naive assumption that NULL ==    │ Implemented **Three-State Criterion Model**:          │
│      │ Unrestricted across DB columns.  │ RESTRICTED, UNRESTRICTED, and UNKNOWN. Verified that  │
│      │                                  │ keyword matches (322 income, 184 caste, 213 age) are  │
│      │                                  │ **candidate records requiring manual domain audit**.  │
│      │                                  │ Age minimum and maximum are evaluated independently.  │
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 6    │ Division-by-zero on zero-income  │ Implemented piecewise normalized income margin that   │
│      │ cap and arbitrary magic numbers. │ explicitly handles $\text{cap} = 0$ (destitute        │
│      │                                  │ schemes) without division by zero. Eliminated `999999`│
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 7    │ Isolated pair classification     │ Designed a **Grouped Query Benchmark Protocol**       │
│      │ benchmark without ranking depth. │ ($25 \text{ queries} \times 20 \text{ candidate       │
│      │                                  │ schemes} = 500 \text{ pairs}$) across 5 welfare       │
│      │                                  │ sectors to evaluate $P@5$, $R@5$, and $NDCG@5$.       │
│      │                                  │ Disclosed benchmark status as **PLANNED PROTOCOL**.   │
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 8    │ Circular feature-target leakage  │ Mandated **Feature Ablation Experiments** comparing   │
│      │ on `semantic_similarity`.        │ Full Hybrid Ranker against a Tabular Residual Ranker  │
│      │                                  │ without raw cosine similarity.                        │
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 9    │ Scenario-family leakage across   │ Enforced **`GroupShuffleSplit` on `scenario_family_id`│
│      │ train and test partitions.       │ (70/15/15), ensuring identical query archetypes never │
│      │                                  │ bridge the train and test split boundaries.           │
├──────┼──────────────────────────────────┼───────────────────────────────────────────────────────┤
│ 10   │ Evaluation metric inaccuracies.  │ Corrected Recall@5 denominator to strictly reflect    │
│      │                                  │ total true relevant schemes. Labeled FAR/FRR as       │
│      │                                  │ **proposed design targets** with confidence bounds.   │
└──────┴──────────────────────────────────┴───────────────────────────────────────────────────────┘
```

---

## 2. Empirical Verification Evidence & Audit Trail

| Entity / Claim | Verified Value | Verifiable SQL Query / Code Inspection Proof |
| :--- | :---: | :--- |
| **MySQL Schemes Table** | `4,703 rows` | `SELECT COUNT(*) FROM government_schemes;` $\implies 4703$ |
| **Columns in Table** | `34 columns` | `DESCRIBE government_schemes;` $\implies 34 \text{ fields}$ |
| **`income_max` Sparsity** | `16.5% populated` | `SELECT COUNT(income_max) FROM government_schemes;` $\implies 778$ |
| **`age_min` Sparsity** | `22.1% populated` | `SELECT COUNT(age_min) FROM government_schemes;` $\implies 1041$ |
| **`age_max` Sparsity** | `16.6% populated` | `SELECT COUNT(age_max) FROM government_schemes;` $\implies 781$ |
| **`caste_criteria` Sparsity**| `84.5% empty []` | `SELECT COUNT(*) FROM government_schemes WHERE caste_criteria = '[]';` $\implies 3973$ |
| **Candidate Text Restrictions**| `322, 184, 213` | Identified via SQL `LIKE` queries on `eligibility` text. Correctly labeled as candidate records requiring manual domain verification. |
| **Beneficiary Profile Attributes**| `18 fields` | Verified in [BeneficiaryData.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/ai/BeneficiaryData.java#L8-L27) |
| **AIBERA Deterministic Logic** | `8 criteria checks`| Verified in [EligibilityRankingService.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/algorithm/EligibilityRankingService.java#L99-L115) |
| **Production Traffic Volume** | `UNCONFIRMED` | No live traffic logs exist yet (`beneficiary_workflows` contains 50 test session rows). |

---

## 3. Remaining Limitations & Unverified Assumptions

The following operational and statistical limitations must be formally acknowledged:

1. **Weakly Supervised Ground Truth:**
   * Labels generated for training Model Version 1 are pseudo-labels. Model Version 1 is an engineering surrogate/distillation of the heuristic similarity and rule pipeline.
2. **Catalog Metadata Incompleteness:**
   * Candidate records identified by SQL `LIKE` indicate that scraping from source government portals captured certain eligibility constraints only within unstructured text. Until manual catalog curation is completed, unknown criteria are handled safely via `INSUFFICIENT_INFORMATION` / `UNKNOWN_CRITERIA` flags.
3. **Synthetic Persona Representation:**
   * Synthetic demographic combinations are bounded by logical sanity rules, but do not represent statistically calibrated Census microdata samples.
4. **Human Gold Benchmark Status:**
   * The 500-pair grouped query benchmark ($25 \times 20$) is a **planned evaluation protocol**. True empirical NDCG@5 and Precision@5 numbers on human ground truth cannot be claimed until the annotation and adjudication process has physically been executed.

---

## 4. Decisions Requiring User Direction

Before proceeding to any code or data execution, please confirm:

1. **Candidate Retrieval Vector Model:**
   * *Option A (Recommended for Baseline):* `all-MiniLM-L6-v2` (Fast, 384-d, $<5\text{ms}$ latency, English focus).
   * *Option B:* `paraphrase-multilingual-MiniLM-L12-v2` (Multilingual Indian languages, higher latency).
2. **Policy on Schemes with Unknown Criteria:**
   * *Option A (Conservative - Recommended):* Surface schemes with unparsed criteria in semantic search, but tag them with an explicit *"Eligibility Verification Pending / Manual Review Required"* advisory banner.
   * *Option B (Strict Filter):* Exclude unverified schemes from candidate ranking entirely until catalog data is curated.
3. **Feature Ablation Execution:**
   * Confirm approval to train both **Variant A** (Full Hybrid) and **Variant B** (Residual Tabular Ranker) to measure feature dependency.

---

## 5. Clear Final Decision & Implementation Readiness

Based on the rigorous technical overhaul completed across [DATASET_DESIGN.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/DATASET_DESIGN.md) and this review document, the definitive status of the project is:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                   DEFINITIVE GOVERNANCE DECISION                                │
├─────────────────────────────────────────────────────────────────────────────────────────────────┤
│                                                                                                 │
│   [✔] READY FOR BASELINE INFRASTRUCTURE IMPLEMENTATION                                          │
│       • Dataset schema, three-state missingness, priority waterfall, and preprocessing are      │
│         mathematically complete, robust, and safe.                                              │
│       • The project is fully ready to build the offline dataset generator script                │
│         (`generate_dataset.py`), train the LightGBM baseline ranker, and construct the          │
│         FastAPI microservice (`smartbenefit-ml-engine` on port 8000).                           │
│                                                                                                 │
│   [X] NOT YET READY FOR INDEPENDENT MODEL-PERFORMANCE CLAIMS                                    │
│       • The system cannot claim to have discovered independent human citizen preferences or     │
│         super-human recommendation quality until the 500-pair Human Gold Benchmark is           │
│         annotated, adjudicated, and evaluated.                                                  │
│       • Model Version 1 must be scientifically presented as a fast, explainable, and decoupled   │
│         distillation baseline.                                                                  │
│                                                                                                 │
└─────────────────────────────────────────────────────────────────────────────────────────────────┘
```

> [!IMPORTANT]
> **Zero Implementation Commitment:**  
> In compliance with your strict instructions, **no Python files, dataset CSVs, trained models, Java code, React code, or MySQL schema changes have been created.**  
> 
> **Awaiting your explicit approval of this review and final authorization to begin baseline infrastructure implementation.**
