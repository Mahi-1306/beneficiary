# Evaluation Redesign & NDCG Diagnostic Specification
# Smart Benefit AI – Recommendation Engine Remediation
**Document:** `remediation/EVALUATION_REDESIGN.md`  
**Date:** November 2026  
**Status:** Completed Investigation — Evaluation Framework Redesign  
**Workspace:** `remediation/` (Isolated Experimental Workspace)  

---

## 1. Executive Summary & Forensic Verdict

The independent technical audit identified that Variant A reported $\text{NDCG@5} = 1.0000$ across all 12 test queries on the held-out test split.

This document presents:
1. **The Forensic Diagnostic:** Conclusive proof that NDCG = 1.0000 is an artificial artifact driven jointly by **Label Degeneracy** (single-class positive sets in 11/12 test queries) and **Circular Feature Dependency** (decision trees splitting on the teacher's exact threshold boundary).
2. **The Redesigned Metrics Framework:** Implementation specifications for **Precision@5, Recall@5, NDCG@5, MRR, and MAP**.
3. **Multi-Level Reporting Structure:** Per-query reporting, macro-averages, and stratified evaluation across the 5 public welfare sectors.
4. **The Two-Track Evaluation Firewall:** Permanent separation of Recommendation Ranking from Statutory Eligibility verification.

---

## 2. Forensic Analysis of the NDCG@5 = 1.0000 Phenomenon

### 2.1 The Double-Driver Collapse

The audit proved that the "perfect" NDCG score was driven by two intersecting structural conditions:

```mermaid
flowchart TD
    subgraph Driver1["Driver 1: Label Degeneracy (Single-Class Positive Sets)"]
        D1["In 11 of 12 test queries, candidate pools contained ONLY Grade 1 and Grade 0.\nZero Grade 2 or Grade 3 items existed."]
        D1 --> E1["Any ranking placing Grade 1 items at top gives DCG == IDCG.\nNDCG mathematically evaluates to 1.0000!"]
    end

    subgraph Driver2["Driver 2: Circular Feature-Target Distillation"]
        D2["Teacher Rule: Grade >= 1 IF sim >= 0.3500 AND cat_match == 1 AND per_match == 1"]
        D2 --> E2["Input Matrix contained: semantic_similarity, category_match_flag, persona_match_flag.\nTrees trivially learned the teacher's exact threshold!"]
    end

    E1 & E2 --> Artifact["Result: Artificial Metric Artifact\nNDCG@5 = 1.0000\n(Student-Teacher Imitation, NOT Independent Discovery)"]
```

### 2.2 Proof via Feature Ablation (Variant B)
When `semantic_similarity` was withheld in Variant B (forcing the model to rank candidates using only structured demographic match flags):
* **Mean NDCG@5 collapsed from 1.0000 to 0.5743.**
* **Mean Precision@5 dropped from 0.8167 to 0.5167.**
* **Mean Recall@5 dropped from 0.8037 to 0.5224.**

This 43% drop in NDCG confirms beyond doubt that Variant A's performance was tied directly to circular reconstruction of the teacher's cosine threshold.

---

## 3. The Redesigned Evaluation Metrics Suite

To evaluate ranking quality comprehensively across both binary and multi-grade relevance distributions, the evaluation suite is expanded to 5 complementary ranking metrics:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               REDESIGNED RANKING METRICS SUITE                                  │
├─────────────┬───────────────────────────┬───────────────────────────────────────────────────────┤
│ Metric      │ Focus / Dimension         │ Plain English Question Answered                       │
├─────────────┼───────────────────────────┼───────────────────────────────────────────────────────┤
│ **P@5**     │ Precision at Rank 5       │ Out of the 5 schemes shown to the citizen, how many   │
│             │                           │ are genuinely relevant?                               │
├─────────────┼───────────────────────────┼───────────────────────────────────────────────────────┤
│ **R@5**     │ Recall at Rank 5          │ Out of all relevant schemes in the 20-candidate pool, │
│             │                           │ what fraction did our Top-5 list capture?             │
├─────────────┼───────────────────────────┼───────────────────────────────────────────────────────┤
│ **NDCG@5**  │ Position-Discounted Gain  │ Did the most relevant schemes appear at Ranks 1 & 2   │
│             │ (Multi-Grade)             │ rather than being buried at Ranks 4 & 5?              │
├─────────────┼───────────────────────────┼───────────────────────────────────────────────────────┤
│ **MRR**     │ Mean Reciprocal Rank      │ At what position (1st, 2nd, 3rd) does the VERY FIRST  │
│             │                           │ relevant scheme appear on screen?                     │
├─────────────┼───────────────────────────┼───────────────────────────────────────────────────────┤
│ **MAP**     │ Mean Average Precision    │ What is the area under the precision-recall curve     │
│             │                           │ across all candidate ranks?                           │
└─────────────┴───────────────────────────┴───────────────────────────────────────────────────────┘
```

---

### 3.1 Mathematical Definitions

#### 1. Precision at Rank $K$ ($P@K$)
$$\text{Precision@}K = \frac{1}{K} \sum_{i=1}^K \mathbb{I}\big(r_i \ge \tau\big)$$
where $\tau = 1$ for binary inclusion or $\tau = 2$ for high-relevance inclusion.

#### 2. Recall at Rank $K$ ($R@K$)
$$\text{Recall@}K = \frac{\sum_{i=1}^K \mathbb{I}\big(r_i \ge \tau\big)}{\sum_{j=1}^{M} \mathbb{I}\big(r_j \ge \tau\big)}$$
where $M$ is the candidate pool size ($M = 20$). The denominator is strictly the total number of relevant items in the query's pool.

#### 3. Normalized Discounted Cumulative Gain at Rank $K$ ($\text{NDCG@}K$)
$$\text{DCG@}K = \sum_{i=1}^K \frac{2^{r_i} - 1}{\log_2(i + 1)}, \quad \text{NDCG@}K = \frac{\text{DCG@}K}{\text{IDCG@}K}$$

#### 4. Mean Reciprocal Rank (MRR)
$$\text{RR}(q) = \frac{1}{\min \{i \mid r_i \ge \tau\}}, \quad \text{MRR} = \frac{1}{Q} \sum_{q=1}^Q \text{RR}(q)$$
*Evaluates speed to first relevant result. If the first relevant scheme appears at Rank 1, $\text{RR} = 1.0$. If at Rank 2, $\text{RR} = 0.5$. If none in Top-5, $\text{RR} = 0.0$.*

#### 5. Mean Average Precision (MAP)
$$\text{AP}(q) = \frac{1}{\text{Total Relevant}} \sum_{k=1}^M \Big( \text{Precision@}k \times \mathbb{I}(r_k \ge \tau) \Big), \quad \text{MAP} = \frac{1}{Q} \sum_{q=1}^Q \text{AP}(q)$$

---

## 4. Stratified Reporting Framework

Evaluation metrics must be reported at three distinct levels of aggregation:

### Level 1: Per-Query Diagnostics (All $Q$ Test Queries)
Tabulates individual query performance, displaying actual label distributions in the candidate pool, predicted scores, and per-query $P@5$, $R@5$, and $\text{NDCG@5}$.

### Level 2: Macro Averages
Calculates the unweighted arithmetic mean across all queries:
$$\text{MacroMetric} = \frac{1}{Q} \sum_{q=1}^Q \text{Metric}(q)$$
Ensures that no single high-volume scenario dominates aggregate performance.

### Level 3: Stratified Performance by Sector & Scenario Family
Evaluates performance separately across the 5 welfare domains:
1. **Education & Higher Studies**
2. **Agriculture & Farmer Welfare**
3. **Women & Child Development**
4. **Social Welfare & Housing**
5. **Employment, Skills & Micro-Enterprise**

*Identifies specific policy sectors where the recommendation engine performs strongly versus domains requiring additional training data.*

---

## 5. The Two-Track Independent Evaluation Firewall

Evaluation is permanently quarantined into two independent evaluation tracks:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                              TWO-TRACK EVALUATION FIREWALL                                      │
├───────────────────────────────────────────────┬─────────────────────────────────────────────────┤
│ TRACK A: RECOMMENDATION RELEVANCE             │ TRACK B: STATUTORY COMPLIANCE                   │
├───────────────────────────────────────────────┼─────────────────────────────────────────────────┤
│ • Objective: Citizen need & intent alignment. │ • Objective: Legal compliance with law/gazettes.│
│ • Evaluator: Machine Learning Ranker (GBDT).  │ • Evaluator: Deterministic Rule Engine (AIBERA).│
│ • Target Label: Human Gold Relevance (0 to 3).│ • Target Label: Legal Statutory Entitlement.    │
│ • Metrics: P@5, R@5, NDCG@5, MRR, MAP.        │ • Metrics: FAR (<=1.0%), FRR (<=2.0%), Accuracy.│
│ • Zero Penalties for Administrative Inelig.   │ • Zero Delegation to Probabilistic ML.          │
└───────────────────────────────────────────────┴─────────────────────────────────────────────────┘
```
