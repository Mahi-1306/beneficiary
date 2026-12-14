# Phase 2 Remediation Plan & Execution Roadmap
# Smart Benefit AI – Recommendation Engine Remediation
**Document:** `remediation/PHASE2_REMEDIATION_PLAN.md`  
**Date:** November 2026  
**Status:** Proposal Specification — Pending User Review & Approval  
**Workspace:** `remediation/` (Isolated Experimental Workspace)  

---

## 1. Executive Summary & Remediation Objectives

The independent technical audit confirmed that while the Phase 2 baseline successfully demonstrated decoupled architecture, sub-15ms inference latency, and strict feature privacy, its evaluation and training dynamics suffered from:
1. **Severe Label Degeneracy:** Zero Grade 3 records and $<1\%$ Grade 2 records due to unreachable theoretical thresholds on length-diluted document embeddings.
2. **Circular Feature Dependency:** Decision trees trivially learning the teacher's exact threshold boundary, producing an artificial $\text{NDCG@5} = 1.0000$.
3. **Sub-Optimal Candidate Sampling:** Uniform random sampling within broad categories rather than dense vector retrieval.
4. **Feature Conflation:** A binary `age_in_bounds_flag` that conflated statutory age violations with unparsed database records.

### Remediation Objectives
This roadmap provides a controlled, 6-stage remediation plan to build a **scientifically valid, multi-grade ranking engine** evaluated on an **independent human gold benchmark**, while preserving 100% of Phase 1 functionality.

---

## 2. Six-Stage Remediation Roadmap

```mermaid
flowchart TD
    subgraph S1["Stage 1: Experimental Workspace & Baseline Freezing"]
        S1_1["Preserve ml-engine/ baseline intact"]
        S1_2["Establish remediation/ workspace"]
    end

    subgraph S2["Stage 2: Dense Retrieval & Threshold Calibration"]
        S2_1["Deploy Dense Dot-Product Retrieval (np.dot)"]
        S2_2["Calibrate thresholds for document embeddings"]
    end

    subgraph S3["Stage 3: Feature Engineering Remediation"]
        S3_1["Implement Three-State Age Compliance (-1, 0, 1)"]
        S3_2["Disambiguate Income Margins & Zero-Cap Handling"]
        S3_3["Ternary Document Readiness States"]
    end

    subgraph S4["Stage 4: Human Gold Benchmark Execution"]
        S4_1["Sample 25 Queries x 20 Candidates (500 Pairs)"]
        S4_2["Execute Double-Blind Annotation (2 Reviewers)"]
        S4_3["Compute Cohen's Kappa & Adjudicate Discrepancies"]
    end

    subgraph S5["Stage 5: Multi-Variant Model Training & Evaluation"]
        S5_1["Train Variant A (Calibrated Hybrid)"]
        S5_2["Train Variant B (Residual Tabular Ablation)"]
        S5_3["Evaluate P@5, R@5, NDCG@5, MRR, MAP on Human Gold Benchmark"]
    end

    subgraph S6["Stage 6: FastAPI Production Readiness Gate"]
        S6_1["Audit Distillation vs Human Generalization"]
        S6_2["Deploy FastAPI (:8000) Microservice with Resilience4j Fallback"]
    end

    S1 --> S2 --> S3 --> S4 --> S5 --> S6
```

---

## 3. Detailed Stage Breakdown & Deliverables

### Stage 1: Experimental Workspace Isolation & Baseline Freezing
* **Action:** The existing `ml-engine/` code, datasets (`beneficiary_scheme_training_set.csv`), models, and reports are permanently frozen to preserve baseline reproducibility. All remediation code will operate inside `remediation/`.
* **Deliverable:** Frozen baseline manifest; isolated development environment.

---

### Stage 2: Dense Candidate Retrieval & Semantic Threshold Calibration
* **Action:**
  1. Replace random category sampling with **Dense Vector Retrieval**: For each query vector $\mathbf{q}$, compute $\mathbf{S} = \mathbf{E}_{\text{catalog}} \cdot \mathbf{q}$ over all 4,703 schemes in `scheme_embeddings.npy` to retrieve top semantic candidates ($s \in [0.55, 0.75]$).
  2. Implement the **Calibrated Dual-Granularity Thresholds** documented in `remediation/LABEL_CALIBRATION_ANALYSIS.md`:
     * Grade 0: $s < 0.2800$ OR Category Disjoint OR Persona Disjoint
     * Grade 1: $0.2800 \le s < 0.4500$ with valid category and persona
     * Grade 2: $0.4500 \le s < 0.5800$ with related/exact category
     * Grade 3: $s \ge 0.5800$ with exact category and exact persona
* **Outcome:** Populates Grade 3 (~5%) and Grade 2 (~15%), restoring true multi-grade ranking optimization.

---

### Stage 3: Feature Engineering Remediation
* **Action:**
  1. Replace binary `age_in_bounds_flag` with **`age_compliance_state`** ($\{-1, 0, 1\}$), eliminating the conflation of unknown database limits with verified age violations.
  2. Implement the **Income Feature Triplet**: continuous `income_margin_normalized` (sentinel $-9.0$ on unknown, clipped to $[-2.0, 1.0]$ with zero-cap handling) + `income_compliance_state` ($\{-1, 0, 1\}$) + `citizen_income_missing_flag`.
  3. Implement **Ternary Document Readiness**: `doc_readiness_ratio` with sentinel `-1.0` on unknown requirements.
* **Outcome:** Zero false ineligibility assumptions; clean tree splits for GBDT rankers.

---

### Stage 4: Independent Human Gold Benchmark Execution
* **Action:**
  1. Sample 25 diverse citizen query scenarios across the 5 welfare sectors.
  2. Retrieve 20 candidate schemes per query using the calibrated Stage 1 dense retriever ($25 \times 20 = 500$ pairs).
  3. Conduct double-blind human annotation following `remediation/HUMAN_GOLD_BENCHMARK_DESIGN.md`.
  4. Compute Cohen’s Weighted Kappa ($\kappa_w$). If $\kappa_w \ge 0.70$, senior adjudicator resolves discrepant scores to finalize `human_gold_benchmark.csv`.
* **Outcome:** First authentic, independent ground-truth evaluation set for Indian welfare scheme recommendation.

---

### Stage 5: Multi-Variant Training & Comprehensive Benchmarking
* **Action:**
  1. Train **Variant A (Calibrated Hybrid)**: LightGBM LambdaRank trained on the calibrated multi-grade dataset with query grouping.
  2. Train **Variant B (Residual Tabular)**: Ablation model trained without raw cosine similarity to measure pure contextual ranking capability.
  3. Evaluate both models alongside the Heuristic Teacher Baseline against the **Human Gold Benchmark**.
  4. Compute **P@5, R@5, NDCG@5, MRR, and MAP** with per-query, macro, and sector-stratified breakdowns.
* **Outcome:** Scientifically verified model performance comparing student distillation versus human ground truth.

---

### Stage 6: FastAPI Microservice Integration Gate
* **Gate Requirements:**
  - [ ] Inter-annotator agreement $\kappa_w \ge 0.70$ on Gold Benchmark.
  - [ ] Multi-grade label distribution confirmed (Grade 3 $\ge 3\%$, Grade 2 $\ge 10\%$).
  - [ ] Human Gold Benchmark $\text{NDCG@5} \ge 0.75$ on held-out test queries.
  - [ ] PII and sensitive attribute audit passed with 0 violations.
  - [ ] Inference latency $\le 20\text{ms}$ on CPU.
* **Action upon Passing Gate:** Build FastAPI microservice (`smartbenefit-ml-engine` on port `8000`) and connect Spring Boot with Resilience4j circuit-breaker fallback.

---

## 4. Governance Commitment & Status

> [!IMPORTANT]
> **Strict Governance Commitment:**  
> This remediation plan and its associated documentation are **design deliverables only**.  
> In compliance with your instructions:
> - No models have been retrained.
> - No application code has been modified.
> - No datasets have been overwritten.
> 
> **Awaiting your review and explicit approval of this remediation plan before any execution begins.**
