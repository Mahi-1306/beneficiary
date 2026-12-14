# Human Gold Benchmark Design Specification
# Smart Benefit AI – Recommendation Engine Verification Protocol
**Document:** `remediation/HUMAN_GOLD_BENCHMARK_DESIGN.md`  
**Date:** November 2026  
**Status:** Planned Protocol Specification — Zero Fabricated Labels  
**Workspace:** `remediation/` (Isolated Experimental Workspace)  

---

## 1. Executive Summary & Purpose

The independent audit of the Phase 2 baseline demonstrated that machine-generated pseudo-labels cannot serve as an objective ground truth for measuring recommendation quality. Training on pseudo-labels produces a **distillation student** that mimics the heuristic teacher's threshold splits, leading to artificial evaluation artifacts such as $\text{NDCG@5} = 1.0000$.

To establish an immutable, scientifically valid ground truth, this document designs the **500-Pair Independent Human Gold Benchmark**. 

### Core Scientific Principles
1. **Independent Judgments:** Human annotators assess scheme relevance based solely on citizen need and official scheme benefits, completely decoupled from algorithmic similarity scores or existing teacher rules.
2. **Double-Blind Review:** Annotators are never shown cosine similarity scores, machine predictions, or automated eligibility flags.
3. **Multi-Domain Breadth:** The benchmark spans 25 distinct citizen query scenarios across 5 major public welfare sectors, evaluating 20 candidate schemes per query ($25 \times 20 = 500$ pairs).
4. **Rigorous Inter-Annotator Agreement:** Every pair is evaluated independently by two annotators, with disagreements measured via Cohen's Weighted Kappa ($\kappa_w$) and adjudicated by a senior domain expert.
5. **Zero Fabrication Commitment:** No synthetic or pseudo-labeled data is claimed as human ground truth. This protocol specifies the design; human annotations will be executed only upon formal approval.

---

## 2. Sampling Architecture & Grouped Query Protocol

To evaluate ranking metrics (Precision@5, Recall@5, NDCG@5, MRR, MAP) meaningfully, candidate pairs must be structured into **grouped query candidate sets** with sufficient ranking depth ($K=20$).

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               BENCHMARK GROUPED QUERY STRUCTURE                                 │
├───────────────────────────────┬─────────────────────────────────────────────────────────────────┤
│ Sector Coverage               │ 5 Welfare Sectors (Education, Agriculture, Women/Child,         │
│                               │ Social Welfare/Housing, Employment/Skills)                      │
├───────────────────────────────┼─────────────────────────────────────────────────────────────────┤
│ Distinct Query Scenarios ($Q$)│ **25 Unique Citizen Need Scenarios** (5 Scenarios per Sector)   │
├───────────────────────────────┼─────────────────────────────────────────────────────────────────┤
│ Candidate Schemes per Query   │ **20 Candidate Schemes** per Query Group                        │
├───────────────────────────────┼─────────────────────────────────────────────────────────────────┤
│ Total Annotated Pairs ($N$)   │ **$25 \text{ Queries} \times 20 \text{ Candidates} = 500$ Pairs**│
├───────────────────────────────┼─────────────────────────────────────────────────────────────────┤
│ Candidate Diversity Mix per   │ • 6 High Semantic Matches (Top vector retrieval candidates)     │
│ Query Pool ($K=20$)           │ • 4 Same-State Broad Candidates (Regional welfare context)      │
│                               │ • 4 Adjacent-Domain Candidates (Tests fine-grained relevance)   │
│                               │ • 3 Out-of-State Identical Topic Candidates (Jurisdiction tests)│
│                               │ • 3 Hard Disjoint Negatives (Different sector, wrong persona)   │
└───────────────────────────────┴─────────────────────────────────────────────────────────────────┘
```

---

## 3. The 4-Level Relevance Scoring Guidelines (Grades 0 to 3)

Human annotators answer one primary evaluative question:
> **"Based solely on the citizen's stated need, life situation, and the official scheme objectives/benefits, how relevant and valuable is this scheme to addressing the citizen's problem?"**

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               HUMAN RELEVANCE SCORING RUBRIC                                    │
├───────┬─────────────────────────────┬───────────────────────────────────────────────────────────┤
│ Grade │ Label Name                  │ Definitive Operational Criteria                           │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **0** │ **Irrelevant**              │ • Scheme belongs to an unrelated welfare sector.          │
│       │                             │ • Target beneficiary group strictly conflicts with persona│
│       │                             │   (e.g. Student applying to Commercial Heavy Industry).   │
│       │                             │ • Scheme provides zero utility for the stated crisis.     │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **1** │ **Marginally Relevant**     │ • Scheme belongs to a broadly related policy sector, but  │
│       │                             │   does not address the specific requested need.           │
│       │                             │ • Universal public benefit that provides peripheral       │
│       │                             │   utility (e.g. general digital literacy camp for someone │
│       │                             │   seeking college tuition fee relief).                    │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **2** │ **Moderately Relevant**     │ • Scheme operates in the correct sector and provides      │
│       │                             │   substantial assistance, but is indirect or partial      │
│       │                             │   (e.g. Textbook grant when tuition fees were requested). │
│       │                             │ • A strong general welfare scheme targeting this specific │
│       │                             │   demographic (e.g. general youth employment allowance). │
├───────┼─────────────────────────────┼───────────────────────────────────────────────────────────┤
│ **3** │ **Highly Relevant /         │ • Scheme directly, specifically, and comprehensively      │
│       │   Perfect Match**           │   provides the exact assistance requested by the citizen. │
│       │                             │ • Target persona matches citizen's role exactly.          │
│       │                             │ • Top statutory priority for this specific citizen crisis.│
└───────┴─────────────────────────────┴───────────────────────────────────────────────────────────┘
```

> [!IMPORTANT]
> **Separation of Statutory Eligibility from Relevance:**  
> Annotators are explicitly instructed **NOT to penalize a scheme's relevance score** because a citizen might exceed an income cap or live in another state. If a distressed farmer asks for crop damage compensation and a scheme provides crop damage compensation, the scheme is **Grade 3 (Highly Relevant)**. Administrative eligibility restrictions are evaluated separately by AIBERA.

---

## 4. Concrete Multi-Domain Annotation Walkthrough Examples

### 4.1 Domain: Education & Higher Studies
* **Citizen Scenario:** 19-year-old undergraduate student in Tamil Nadu.  
* **Stated Need:** *"Need financial aid and fee freeship for undergraduate engineering degree college tuition fees."*

| Scheme Evaluated | Official Scheme Description & Scope | True Human Grade | Detailed Justification |
| :--- | :--- | :---: | :--- |
| **Post-Matric Scholarship Scheme for College Students** | Provides 100% tuition fee waiver and maintenance allowance for undergraduate degree programs. | **Grade 3** | Exact match. Directly covers college tuition fees for undergraduate degree students. |
| **Free Laptop Distribution Scheme for College Students** | Provides free laptops to enrolled undergraduate students to assist digital coursework. | **Grade 2** | Substantially related. College student demographic matches; provides educational aid, though not direct fee waiver. |
| **National Digital Literacy Mission Awareness Camp** | Free 10-hour basic computer training for all citizens aged 14 to 60. | **Grade 1** | Marginally relevant. General educational literacy, but completely fails to address the tuition fee crisis. |
| **Mechanized Powerloom Capital Subsidy Scheme** | 20% capital subsidy for setting up commercial textile powerlooms. | **Grade 0** | Completely irrelevant. Industrial manufacturing grant with zero relevance to student tuition. |

---

### 4.2 Domain: Agriculture & Farmer Relief
* **Citizen Scenario:** 45-year-old farmer in Madhya Pradesh.  
* **Stated Need:** *"Severe unseasonal hailstorm destroyed my standing wheat crop; need urgent compensation and insurance relief."*

| Scheme Evaluated | Official Scheme Description & Scope | True Human Grade | Detailed Justification |
| :--- | :--- | :---: | :--- |
| **PM Fasal Bima Yojana (Crop Insurance Scheme)** | Comprehensive financial compensation for localized crop loss caused by unseasonal storms and hail. | **Grade 3** | Perfect match. Specifically designed for weather-induced crop loss compensation. |
| **Subsidized Seed Distribution Grant** | Provides 50% subsidy on high-yield wheat seeds for the upcoming sowing season. | **Grade 2** | Moderately relevant. Helps farmer recover for the next season, but does not provide immediate crop loss indemnity. |
| **Solar Water Pump Installation Subsidy** | Subsidizes installation of solar irrigation pumps for farmers with borewells. | **Grade 1** | Marginally relevant. General agricultural infrastructure, but unrelated to the hailstorm disaster relief. |
| **Pre-Matric Hostel Allowance for Minorities** | Hostel food and lodging stipend for school students in classes 6 to 10. | **Grade 0** | Completely irrelevant. School student welfare scheme with zero agricultural utility. |

---

### 4.3 Domain: Women & Child Welfare
* **Citizen Scenario:** 38-year-old destitute widow with two school-aged children in Rajasthan.  
* **Stated Need:** *"Husband passed away; need monthly widow pension and basic financial assistance to support my two children."*

| Scheme Evaluated | Official Scheme Description & Scope | True Human Grade | Detailed Justification |
| :--- | :--- | :---: | :--- |
| **Destitute Widow Pension Scheme** | Monthly direct financial maintenance transfer to destitute widows with dependent children. | **Grade 3** | Perfect match. Directly provides the exact monthly sustenance pension requested. |
| **Palhar Yojana (Foster Care Support for Orphans/Widow Children)** | Monthly financial grant for education and upbringing of children of widowed mothers. | **Grade 2** | Moderately relevant. Specifically supports her children's education and maintenance expenses. |
| **Free Sewing Machine Scheme for Poor Women** | One-time grant providing a sewing machine for home-based tailoring self-employment. | **Grade 1** | Marginally relevant. Livelihood asset, but does not provide immediate monthly family maintenance. |
| **Export Promotion Subsidy for Handicraft Units** | Freight subsidy for registered handicraft exporting commercial firms. | **Grade 0** | Completely irrelevant. Commercial trade incentive. |

---

## 5. Double-Blind Review & Information Isolation Protocol

To ensure 100% human objectivity without cognitive confirmation bias:
1. **Hidden Fields:** The annotation interface **strictly conceals**:
   * Algorithmic cosine similarity scores ($s$).
   * Machine-generated pseudo-labels ($\tilde{y}_{\text{rel}}$).
   * LightGBM model prediction scores.
   * Statutory eligibility evaluation flags.
2. **Displayed Fields:** Annotators see only:
   * Citizen need statement (exact text).
   * Citizen demographic context (Age, State, Occupational Role).
   * Scheme official title, department, and state scope.
   * Official scheme description, benefits, and target group summary.

---

## 6. Inter-Annotator Agreement & Adjudication Protocol

```mermaid
flowchart TD
    Pair["Candidate Pair (Citizen Query × Scheme)"] --> Annotator1["Independent Annotator 1 (Scores 0-3)"]
    Pair --> Annotator2["Independent Annotator 2 (Scores 0-3)"]
    
    Annotator1 & Annotator2 --> Compare{"Do Annotators Agree?\n(|Score1 - Score2| == 0)"}
    
    Compare -- YES --> FinalScore["Final Ground Truth Score = Score1"]
    
    Compare -- "Minor Discrepancy (|Score1 - Score2| == 1)" --> AvgScore["Reviewer Consensus Discussion\nor Adjudication"]
    
    Compare -- "Severe Discrepancy (|Score1 - Score2| >= 2)" --> SeniorAdjudicator["Senior Domain Expert Arbitration\n(Binding Ground Truth Decision)"]
```

### 6.1 Statistical Agreement Measurement
* **Metric:** **Cohen’s Weighted Kappa ($\kappa_w$)** using quadratic weights:
  $$\kappa_w = 1 - \frac{\sum_{i=1}^k \sum_{j=1}^k w_{ij} O_{ij}}{\sum_{i=1}^k \sum_{j=1}^k w_{ij} E_{ij}}$$
  where $w_{ij} = \frac{(i - j)^2}{(k - 1)^2}$, penalizing larger disagreements (e.g. 0 vs 3) much more heavily than adjacent disagreements (e.g. 2 vs 3).
* **Quality Gate:** If initial inter-annotator agreement on a 50-pair pilot is $\kappa_w < 0.70$, annotation guidelines are calibrated and annotators re-trained before full 500-pair annotation.

---

## 7. Status Disclosure & Governance

> [!IMPORTANT]
> **Status Disclosure:**  
> This document specifies the **planned execution protocol**. In compliance with project integrity constraints, **zero human labels have been fabricated or synthesized**. True empirical human evaluation will only be conducted upon formal authorization of this design.
