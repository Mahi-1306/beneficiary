# Feature Engineering Review: Three-State Semantics & Missingness Isolation
# Smart Benefit AI – Recommendation Engine Remediation
**Document:** `remediation/FEATURE_ENGINEERING_REVIEW.md`  
**Date:** November 2026  
**Status:** Completed Investigation — Specification for Remediation  
**Workspace:** `remediation/` (Isolated Experimental Workspace)  

---

## 1. Executive Summary & Defect Statement

The independent technical audit identified a critical semantic defect in the baseline feature engineering pipeline:
> **The Conflation Defect:** In `src/feature_builder.py`, `age_in_bounds_flag = 0` was assigned when a citizen was genuinely outside a scheme's verified age limits **AND** when the scheme's statutory age limits were simply unparsed in the database (`age_min_status == 'UNKNOWN'`).

A single binary indicator conflated **Verified Statutory Ineligibility** with **Database Incompleteness / Unknown Criteria**.

This document designs the remediation for:
1. **Three-State Age Compliance Feature (`age_compliance_state`).**
2. **Disambiguated Income Margin Semantics (`income_margin_normalized`).**
3. **Document Readiness Missingness Semantics (`doc_readiness_state`).**
4. **Architectural Guard: Preventing False Ineligibility Assumptions.**

---

## 2. Remediation of Age Bounds: The Three-State Compliance Feature

### 2.1 The Baseline Defect
In the baseline implementation (`src/feature_builder.py`, lines 63–76):
```python
# Baseline Defective Logic
def calculate_age_in_bounds(citizen_age, scheme_age_min, scheme_age_max, age_min_status, age_max_status):
    min_ok = True
    if age_min_status == "RESTRICTED":
        min_ok = (citizen_age >= scheme_age_min)
    elif age_min_status == "UNKNOWN":
        min_ok = False  # <--- DEFECT: Treats UNKNOWN as False!

    max_ok = True
    if age_max_status == "RESTRICTED":
        max_ok = (citizen_age <= scheme_age_max)
    elif age_max_status == "UNKNOWN":
        max_ok = False  # <--- DEFECT: Treats UNKNOWN as False!

    return 1 if (min_ok and max_ok) else 0
```

#### Consequences of the Baseline Logic:
* If a scheme is for higher education and has an unparsed age limit (`UNKNOWN`), an eligible 20-year-old receives `age_in_bounds_flag = 0`.
* A 90-year-old applying for a children's scholarship also receives `age_in_bounds_flag = 0`.
* The model's decision tree cannot distinguish between an illegal applicant and an unparsed database record.

---

### 2.2 The Proposed Three-State Feature (`age_compliance_state`)

To resolve this conflation cleanly, we replace the binary flag with a ternary ordinal indicator:

$$\text{age\_compliance\_state} \in \{-1, 0, 1\}$$

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               THREE-STATE AGE COMPLIANCE LOGIC                                  │
├─────────┬─────────────────────────────┬─────────────────────────────────────────────────────────┤
│ Value   │ Semantic Meaning            │ Exact Mathematical & Operational Condition              │
├─────────┼─────────────────────────────┼─────────────────────────────────────────────────────────┤
│ **+1**  │ **Verified Bounds           │ (age_min_status in {RESTRICTED, UNRESTRICTED}) AND      │
│         │   Satisfied**               │ (age_max_status in {RESTRICTED, UNRESTRICTED}) AND      │
│         │                             │ (citizen_age >= scheme_age_min) AND                     │
│         │                             │ (citizen_age <= scheme_age_max)                         │
├─────────┼─────────────────────────────┼─────────────────────────────────────────────────────────┤
│ **0**   │ **Verified Bounds           │ Verified bounds exist (RESTRICTED), and citizen_age     │
│         │   Violated**                │ strictly violates either min or max limit.              │
├─────────┼─────────────────────────────┼─────────────────────────────────────────────────────────┤
│ **-1**  │ **Unknown Statutory Bounds**│ Either age_min_status == 'UNKNOWN' or                   │
│         │                             │ age_max_status == 'UNKNOWN'. Criterion cannot be        │
│         │                             │ established from catalog data.                          │
└─────────┴─────────────────────────────┴─────────────────────────────────────────────────────────┘
```

#### Remediation Python Implementation:
```python
def calculate_age_compliance_state(
    citizen_age: int,
    scheme_age_min: int,
    scheme_age_max: int,
    age_min_status: str,
    age_max_status: str,
) -> int:
    """
    Returns:
       1: Verified bounds satisfied
       0: Verified bounds violated
      -1: Unknown bounds (criterion cannot be established)
    """
    # 1. If either bound is unknown, state is unknown
    if age_min_status == "UNKNOWN" or age_max_status == "UNKNOWN":
        return -1

    # 2. Check lower bound
    if age_min_status == "RESTRICTED" and citizen_age < scheme_age_min:
        return 0

    # 3. Check upper bound
    if age_max_status == "RESTRICTED" and citizen_age > scheme_age_max:
        return 0

    # 4. Verified satisfied
    return 1
```

### 2.3 How Tree-Based Models Split on Ternary Sentinels
In Gradient Boosted Decision Trees (LightGBM):
* LightGBM splits numeric features by finding thresholds $x < c$ versus $x \ge c$.
* With values $\{-1, 0, 1\}$:
  * A split at $c = 0.5$ separates satisfied ($1$) from all others ($0, -1$).
  * A split at $c = -0.5$ separates unknown ($-1$) from verified evaluated ($0, 1$).
* This allows the decision trees to cleanly learn distinct ranking penalties for verified violations ($0$) versus neutral exploration for unparsed records ($-1$).

---

## 3. Disambiguating Income Margin and Missingness Semantics

### 3.1 The Ambiguity in Income Margin `0.0`
In Revision 3.0, `income_margin_normalized` returned `0.0` in four completely different scenarios:
1. Citizen income exactly matches the cap ($\text{margin} = 0.0$).
2. Scheme has a zero-income cap and citizen has zero income ($\text{margin} = 0.0$).
3. Scheme income cap is `UNRESTRICTED` or `UNKNOWN`.
4. Citizen annual income was not declared / missing.

### 3.2 The Remediation: Explicit Indicator Masks
To preserve the continuous numeric margin for valid restricted schemes while eliminating ambiguity, the model is provided three complementary features:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                 INCOME FEATURE TRIPLET                                          │
├──────────────────────────────┬──────────────┬───────────────────────────────────────────────────┤
│ Feature Name                 │ Data Type    │ Definition & Role                                 │
├──────────────────────────────┼──────────────┼───────────────────────────────────────────────────┤
│ `income_margin_normalized`   │ `float`      │ Continuous margin in [-2.0, 1.0] calculated ONLY  │
│                              │              │ when cap is verified and citizen income declared. │
│                              │              │ Sentinel -9.0 when unknown / unconstrained.       │
├──────────────────────────────┼──────────────┼───────────────────────────────────────────────────┤
│ `income_compliance_state`    │ `int (-1,0,1)`│ +1 = Verified Within Cap                         │
│                              │              │  0 = Verified Exceeds Cap                         │
│                              │              │ -1 = Unknown Cap or Missing Citizen Income        │
├──────────────────────────────┼──────────────┼───────────────────────────────────────────────────┤
│ `citizen_income_missing_flag`│ `int (0, 1)` │ 1 if citizen income not extracted from docs       │
└──────────────────────────────┴──────────────┴───────────────────────────────────────────────────┘
```

#### Piecewise Formula:
$$\text{income\_margin\_normalized} = \begin{cases}
-9.0 & \text{if income\_cap\_status is UNKNOWN or citizen\_income is missing} \\
+1.0 & \text{if income\_cap\_status is UNRESTRICTED (infinite headroom)} \\
0.0 & \text{if cap} = 0 \text{ and citizen\_income} = 0 \\
-1.0 & \text{if cap} = 0 \text{ and citizen\_income} > 0 \quad (\text{zero-income violation}) \\
\text{clip}\left(\frac{\text{cap} - \text{income}}{\text{cap}}, -2.0, 1.0\right) & \text{if cap} > 0 \text{ and status is RESTRICTED}
\end{cases}$$

---

## 4. Document Readiness Representation

### 4.1 The Baseline Limitation
In the baseline, when `docs_status == "UNKNOWN"`, `doc_readiness_ratio` returned `0.0`.
* A citizen holding 5 verified documents who applies to a scheme with unparsed document text received `doc_readiness_ratio = 0.0`—identical to a citizen holding zero documents applying to a strictly documented scheme!

### 4.2 The Remediation: Ternary Readiness Architecture
1. `doc_readiness_ratio` (float): Bounded in $[0.0, 1.0]$. Evaluated only when required documents are listed. Sentinel `-1.0` when document requirements are unparsed in the catalog.
2. `doc_requirements_state` (categorical):
   * `RESTRICTED`: Specific documents are explicitly required by the scheme.
   * `NO_DOCS_REQUIRED`: Confirmed zero document barrier.
   * `UNKNOWN`: Unparsed requirements in catalog.

---

## 5. Architectural Guard: Preserving Statutory Authority

> [!IMPORTANT]
> **Non-Negotiable Policy Guard:**  
> 1. **Unknown criteria must NEVER be interpreted as verified ineligibility.**  
> 2. When statutory limits are unknown, the ML ranker is permitted to evaluate contextual topic relevance, but AIBERA **strictly flags `INSUFFICIENT_INFORMATION` or `UNKNOWN_CRITERIA`**.  
> 3. No citizen application is ever automatically rejected based on missing database columns. Official portal links and guidance are surfaced to allow manual verification.
