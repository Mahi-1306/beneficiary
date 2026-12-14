# Smart Benefit AI — Benchmark V2 Remediation Plan

**Document:** `BENCHMARK_V2_REMEDIATION_PLAN.md`  
**Date:** 2026-12-06  
**Benchmark Target Version:** `benchmark_v2.0.0` (Schema `v2.0.0`)  
**Status:** Proposed Remediation & Implementation Plan (No Existing Files Modified Yet)

---

## Executive Summary

The read-only audit of Benchmark V1 (`remediation/data/benchmark_candidate_pairs_unlabeled.csv`, `annotator_A_sheet.csv`, `annotator_B_sheet.csv`) established that `381 / 500` pairs (`76.2%`) suffer artificial 400-character truncation (`scheme_benefits` / `scheme_eligibility`), `101–114` cells retain raw HTML tags, `Rule 1` contradicts Model 2's `state_match_level` and Spring Boot's jurisdiction filter across `135` out-of-state pairs, demographic attributes leak inconsistently across `9` scenarios, and full cross-scenario row shuffling impairs relative calibration.

**Benchmark V2** preserves all `25` scenarios × `20` candidates (`500` pairs, `409` unique schemes) and all zero-PII/AIBERA boundaries while correcting text completeness, annotation schema separation, jurisdiction evaluation, scenario-grouped ordering, pilot validation, and reproducible manifest tracking before human annotation begins.

---

## TASK 1 — Full Scheme Information Recovery & Sanitization

### 1.1 Empirical Source Audit (Verified Read-Only)
All `409` unique `scheme_id` values in the `500` benchmark pairs map `1:1` (`409 / 409`) to both [schemes_cache.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/data/schemes_cache.csv) and MySQL `beneficiary_system_v2.government_schemes`:

| Field | `schemes_cache.csv` & MySQL Lengths (409 schemes) | Benchmark V1 Sheet Lengths | Root Cause of V1 Truncation |
| :--- | :--- | :--- | :--- |
| `description` | min `72`, median `255`, max `300` | max `300` | Already capped at `300` chars in source [Schemes.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/Schemes.csv) |
| `benefits` | min `19`, median `474`, max `7,370` | max `403` (`297/500` truncated) | Sliced at `[:400]` in `generate_benchmark_pools.py:505` |
| `eligibility` | min `40`, median `501`, max `5,593` | max `403` (`301/500` truncated) | Sliced at `[:400]` in `generate_benchmark_pools.py:506` |

### 1.2 V2 Retrieval & Text Cleaning Specification
1. **Complete Retrieval:** Load full untruncated `description`, `benefits`, `eligibility`, `documents_required`, `scheme_level`, and `scheme_beneficiary_role` directly from pinned `ml-engine/data/schemes_cache.csv` (cross-checked against MySQL `government_schemes` for checksum parity). **Zero `[:400]` or `[:600]` slicing allowed.**
2. **HTML Removal Without Content Loss:**
   - Replace block/break tags (`<br>`, `<br/>`, `</p>`, `</li>`, `</div>`) with structured newlines or ` • ` list separators (`<li>` → `\n- `).
   - Strip remaining residual HTML tags (`<[^>]+>`) and unescape HTML entities (`html.unescape()` — e.g., `&amp;`, `&nbsp;`, `&#8377;`).
   - Normalize repeated whitespace while preserving numeric thresholds, percentages, rupee amounts (`₹`), age bounds, and negative exclusion clauses (`"except"`, `"only for"`, `"not eligible"`).
3. **Spreadsheet Cell Safety Guard:** Excel/CSV cell capacity is `32,767` characters; max scheme text (`7,370` chars) fits well below that limit, guaranteeing **zero truncation** across all `500` rows.

---

## TASK 2 — Benchmark V2 Annotation Schema (`v2.0.0`)

### 2.1 Proposed Column Contract
Separate immutable **context columns** (displayed to annotators; zero model predictions or similarity scores) from **annotation columns** (filled independently by Reviewer A and Reviewer B):

**Context Columns (Read-Only, 16 Columns):**
`pair_id`, `scenario_id`, `query_text`, `citizen_state`, `citizen_age`, `citizen_income`, `citizen_persona`, `citizen_held_docs`, `scheme_id`, `scheme_name`, `scheme_category`, `scheme_state`, `scheme_level`, `scheme_beneficiary_role`, `scheme_description`, `scheme_benefits`, `scheme_eligibility`, `scheme_documents_required` *(18 context columns total, ensuring full non-truncated context without leaking `caste_criteria`, `gender_criteria`, or `disability_required` structured ML columns—annotators read official natural text only)*.

**Annotation Target Columns (Reviewer Entry, 6 Columns, Required):**

| Column Name | Type / Allowed Values | Purpose & Separation Guarantee |
| :--- | :--- | :--- |
| `pair_id` | `string` (immutable PK) | `BENCH_QXX_SCH_YYYY` join key |
| `scenario_id` | `string` (immutable FK) | `BENCH_Q01`–`BENCH_Q25` query group key |
| `scheme_id` | `int` (immutable FK) | `government_schemes.id` |
| `relevance_grade` | `0`, `1`, `2`, `3`, or `INSUFFICIENT_INFORMATION` | Pure **topical & beneficiary-need match** independent of state jurisdiction and statutory cap verification |
| `jurisdiction_status` | `IN_STATE_MATCH`, `CENTRAL_ALL_INDIA`, `OUT_OF_STATE` | Explicit geographic applicability judgment (`citizen_state` vs. `scheme_state`/`scheme_level`) |
| `insufficient_information_flag` | `0` or `1` | `1` iff scheme text remains genuinely undecidable even with full untruncated text; `0` otherwise |
| `reasoning_note` | non-empty `string` | 1–2 sentence justification citing topical benefit alignment and any missing/conditional caveats |
| `uncertainty_note` | optional `string` / tag list | Standardized ambiguity tags (`BORDERLINE_0_VS_1`, `BORDERLINE_1_VS_2`, `BORDERLINE_2_VS_3`, `DEMOGRAPHIC_RESTRICTION_UNVERIFIED`, `INSTITUTIONAL_VS_INDIVIDUAL`) |

> **Separation Principle:** `relevance_grade` captures *topical utility*; `jurisdiction_status` captures *geographic reachability*; **AIBERA** (`EligibilityRankingService.java`) retains sole authority over *statutory eligibility*.

---

## TASK 3 — Jurisdiction Policy & Dual Evaluation Protocol

### 3.1 Resolving the V1 Contradiction
In V1, [ANNOTATION_GUIDELINES.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/annotation/ANNOTATION_GUIDELINES.md#L70-L75) instructed annotators to assign `Grade 3` to out-of-state topical matches (`TN scheme` for `MP citizen`), whereas `benchmark_candidate_pairs_provenance.csv` injected `135` out-of-state pairs (`75` `CONTROLLED_OUT_OF_STATE` + `60` incidental), Model 2 uses `state_match_level` (`2`/`1`/`0`), and Spring Boot enforces `matchesRequestedState()`.

### 3.2 Benchmark V2 Resolution Rules
1. **Decoupled Annotation Rule:** Annotators rate `relevance_grade (0–3)` **purely on topical & beneficiary-role utility** (an exact Tamil Nadu UG tuition freeship for an MP student remains `relevance_grade = 3`), **AND** record `jurisdiction_status = OUT_OF_STATE` (or `IN_STATE_MATCH` / `CENTRAL_ALL_INDIA`).
2. **Pre-computed Validation Check:** Automated post-submission audit checks `jurisdiction_status` against `(citizen_state, scheme_state, scheme_level)` so human errors on state lookup are flagged before evaluation.
3. **Dual Evaluation Metrics Derived From One Annotation Set:**
   - **Metric Track A — Unconstrained Topical Retrieval (`NDCG@3`, `NDCG@5`, `MRR`):** Evaluates raw `relevance_grade (0–3)` across all candidates. Measures whether semantic retrieval / rankers understand beneficiary need regardless of state filter.
   - **Metric Track B — Jurisdiction-Filtered Effective Accessibility (`Accessible_NDCG@5`, `Accessible_P@3`, `OutOfState_Leakage_Rate@5`):** Defines effective end-user utility as:
     $$y_{\text{accessible}} = \begin{cases} y_{\text{topical}} & \text{if } \text{jurisdiction\_status} \in \{\text{IN\_STATE\_MATCH}, \text{CENTRAL\_ALL\_INDIA}\} \\ 0 & \text{if } \text{jurisdiction\_status} = \text{OUT\_OF\_STATE} \end{cases}$$
     This directly aligns benchmark scoring with Spring Boot's `matchesRequestedState()` and Model 2's `state_match_level` without discarding topical cross-state matches.

---

## TASK 4 — Protected Attributes, Leakage Audit & Feature Safety

### 4.1 Empirical Protected-Attribute Inventory (Verified Read-Only)
- **Across the `409` unique benchmark schemes (`schemes_cache.csv`):**
  - `43` schemes have `gender_criteria = 'female'` (`364` `'all'`, `2` null)
  - `60` schemes have `caste_status = 'RESTRICTED'`
  - `29` schemes have `disability_required = 1.0`
  - `11` schemes have `bpl_required = 1.0`
- **Across the `25` scenarios (`benchmark_scenarios.csv`):**
  - `6` gender-cued queries (`BENCH_Q03` `girl`, `Q11` `mother`/`pregnant`, `Q12` `women`, `Q13` `widow`, `Q14` `daughter`, `Q15` `women`)
  - `1` caste-document cue (`BENCH_Q04` `CASTE_CERTIFICATE` in `citizen_held_docs` without specifying SC/ST/OBC)
  - `1` disability-cued query/doc (`BENCH_Q19` `handicapped`/`divyang`/`disability` + `DISABILITY_CERTIFICATE`)
  - `1` senior-age query (`BENCH_Q18` `senior`, `age=68`)

### 4.2 Strict Separation: Annotation Context vs. ML Features vs. AIBERA
1. **Annotation Context Rules:**
   - Human annotators receive natural-language `query_text`, `citizen_held_docs`, `scheme_eligibility`, `scheme_benefits`, and `scheme_description` so they can judge whether a scheme matches the citizen's need—but **structured database protected flags (`caste_criteria`, `gender_criteria`, `disability_required`, `bpl_required`) are NOT added as separate benchmark columns**.
   - **Rule for Unstated Demographic Restrictions:** When a scheme's `scheme_eligibility` restricts benefits to a specific protected cohort (e.g., `Scheduled Caste` or `BPL`) that is neither stated in `query_text` nor implied by `citizen_held_docs`, annotators rate topical alignment conservatively (max `Grade 2` if directly matching the need otherwise) and add `DEMOGRAPHIC_RESTRICTION_UNVERIFIED` to `uncertainty_note`. Where `query_text` explicitly states the user's situation (`girl student`, `widow`, `divyang`), evaluate relevance normally against that stated need.
2. **ML Training Feature Boundary (Model 2 & Future Rankers):**
   - Strictly enforce [model2_data_prep.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/src/model2_data_prep.py#L30-L50): **only** the `8` fairness-compliant features (`semantic_similarity`, `state_match_level`, `sector_match_flag`, `adjacent_sector_flag`, `persona_match_flag`, `is_central_scheme`, `scheme_verified_prior`, `log_scheme_recommendations`) may enter tabular ML models. Zero caste, gender, disability, BPL, income, age, PII, or `jurisdiction_status`-derived post-hoc leaks.
   - Note: `semantic_similarity` uses user-supplied `need` text only (also enforced by FastAPI `RetrieveRequest` with `extra="forbid"`).
3. **AIBERA Statutory Authority:** `EligibilityRankingService.java` continues to evaluate all statutory gender, caste, disability, BPL, income, age, residence, and document requirements deterministically with zero ML influence.

---

## TASK 5 — Scenario-Grouped Ordering & Double-Blind Shuffling

Replace V1's flat 500-row global shuffle (`SEED_A=101`, `SEED_B=202`) with a **Two-Level Scenario-Grouped Blind Shuffle**:
1. Partition the `500` pairs into `25` fixed scenario blocks (`20` candidates per `scenario_id`).
2. **Level 1 (Block Order):** Independently permute the `25` scenario blocks using `BENCHMARK_V2_SHUFFLE_SEED_A = 1101` (Annotator A) and `BENCHMARK_V2_SHUFFLE_SEED_B = 2202` (Annotator B).
3. **Level 2 (Within-Scenario Order):** Within each scenario block, independently permute its `20` candidate schemes using deterministic per-scenario derived seeds (`seed + i`), hiding `retrieval_rank_in_pool` and provenance strata.
4. **Verification:** Assert `len == 500`, `set(pair_id_A) == set(pair_id_B)`, exact block contiguity (`25` contiguous chunks of `20` rows), different scenario ordering (`block_order_A != block_order_B`), and different within-block ordering for every scenario.

---

## TASK 6 — Stratified 50-Pair Pilot Protocol (`v2_pilot_50`)

1. **Stratified Sampling (`25 scenarios × 2 pairs = 50 pairs`):**
   Select `2` candidates from every single one of the `25` scenarios (`BENCH_Q01`–`BENCH_Q25`) with deterministic seed `BENCHMARK_V2_PILOT_SEED = 303`, constrained so the `50`-pair subset matches the 500-pair provenance proportions:
   - `15` `IN_STATE_OR_CENTRAL_SEMANTIC`
   - `10` `SAME_STATE_CATEGORY_CORE`
   - `10` `ADJACENT_DOMAIN`
   - `8` `HARD_DISJOINT_NEGATIVE`
   - `7` `CONTROLLED_OUT_OF_STATE`
   - Guarantees coverage of `BENCH_Q15` missing income (`2` pairs), demographic-cued queries (`Q03, Q04, Q11–15, Q18, Q19`), previously truncated pairs (`~38` pairs now untruncated), and multi-state scenarios (`10` states).
2. **Independent Pilot Execution & Separate Agreement Metrics:**
   - Both annotators label the exact same `50` pairs in shuffled block/candidate order without communication.
   - **Metric 1 — Ordinal Relevance Agreement (computed ONLY on pairs where both rated `{0, 1, 2, 3}`):**
     - **Quadratic Weighted Cohen's Kappa ($\kappa_w$):** Target **$\kappa_w \ge 0.75$** (calibration workshop required if $0.60 \le \kappa_w < 0.75$; redesign/halt if $\kappa_w < 0.60$).
     - Report **Exact Agreement %** (target $\ge 75\%$) and **Within-1 Agreement %** (target $\ge 95\%$).
   - **Metric 2 — `INSUFFICIENT_INFORMATION` Agreement (measured separately, never collapsed to Grade 0):**
     - **Binary Flag Agreement:** Unweighted Cohen's Kappa ($\kappa_{\text{binary}}$) and percent agreement on `insufficient_information_flag in {0, 1}`.
     - **Rate Ceiling:** With full untruncated scheme text restored, `INSUFFICIENT_INFORMATION` rate should be **$\le 10\%$** (halt and inspect upstream scheme text quality if $> 15\%$).
   - **Metric 3 — `jurisdiction_status` Consistency:** Verify $\ge 98\%$ agreement against deterministic `(citizen_state, scheme_state, scheme_level)` ground truth before launching the remaining `450` pairs.

---

## TASK 7 — Versioning, Checksums, Generation & Validation Design

### 7.1 Baseline (V1) Immutable Input SHA-256 Checksums
Recorded prior to any V2 work:
- `Schemes.csv`: `31605736a693fb638cbb722d8a36f95ee46ddd13ce7ecc970a401ee4c3fd739e` (`16,756,246` B)
- `ml-engine/data/schemes_cache.csv`: `a74b23f5f12c0a472f288a4b0d1b341c976a385e32361a960e87313b2b755f75` (`15,143,878` B)
- `ml-engine/data/scheme_embeddings.npy`: `0699e9301d0fd8ece5a56fb935a0347b3174184349b3a2157b84ee1c45bf6f48` (`7,223,936` B)
- `remediation/data/benchmark_scenarios.csv`: `56229247800bca817418040ffbb1b490a62ef71116f3711c0b56e3d7827643e4` (`6,537` B)
- `remediation/data/benchmark_candidate_pairs_unlabeled.csv`: `050b0697dccb494a5671a8c0e2f3a750f9f882aee6201119ea0b7ab2163ba1eb` (`605,577` B)
- `remediation/data/benchmark_candidate_pairs_provenance.csv`: `19b59502f066556e45cc7f97f9027a550a7faeab9493fa20dabd3147458b595b` (`90,579` B)
- `remediation/annotation/annotator_A_sheet.csv`: `8313ab14dce7234411d2455dcf4d98fc1e2d0a6914aa4eb0fd955d0766ec7759` (`607,655` B)
- `remediation/annotation/annotator_B_sheet.csv`: `7dc906efdcbabe3115a6e1b3d885ab4426d9fc28439bb921f06a6f74874c6686` (`607,655` B)

### 7.2 Benchmark V2 Versioning & Reproducibility Manifest
- **Dataset Version:** `benchmark_v2.0.0` | **Annotation Schema Version:** `2.0.0`
- **Artifacts Directory (Non-Destructive New V2 Paths — keep V1 untouched):**
  - `remediation/v2/benchmark_v2_pairs_unlabeled.csv`
  - `remediation/v2/benchmark_v2_provenance.csv` (links back to V1 `pair_id`s + `jurisdiction_expected`)
  - `remediation/v2/pilot_50_A_sheet.csv` & `remediation/v2/pilot_50_B_sheet.csv`
  - `remediation/v2/annotator_A_sheet_v2.csv` & `remediation/v2/annotator_B_sheet_v2.csv`
  - `remediation/v2/benchmark_v2_manifest.json` (input/output SHA-256 hashes, seeds, row/column counts, HTML/truncation check summary)
- **Fixed Seeds:**
  - Candidate pool reuse: preserve exact V1 `500` `(scenario_id, scheme_id)` pairs (`SEED = 42`) so retrieval provenance stays 100% comparable.
  - `BENCHMARK_V2_PILOT_SEED = 303`
  - `BENCHMARK_V2_SHUFFLE_SEED_A = 1101`
  - `BENCHMARK_V2_SHUFFLE_SEED_B = 2202`

### 7.3 Automated Pre-Release Validation Checks
A dedicated validation script (`remediation/v2/validate_benchmark_v2.py`) must pass `100%` before issuing sheets:
1. Exact `500` rows (`25 × 20`), `0` duplicate `pair_id`s, `set(pair_id_v2) == set(pair_id_v1)`.
2. Zero `'...'` artificial `400`-char truncations relative to `schemes_cache.csv` full strings.
3. Zero residual HTML tags matching `<[^>]+>` across `scheme_description`, `scheme_benefits`, `scheme_eligibility`.
4. Zero protected/ML-leakage columns (`similarity`, `caste_criteria`, `gender_criteria`, `disability_required`, `predicted_*`) in annotator CSVs.
5. Exact block contiguity (`25` contiguous blocks of `20` rows) in both `annotator_A_sheet_v2.csv` and `annotator_B_sheet_v2.csv` with distinct block & intra-block orderings.
6. Pilot 50 CSVs contain exact `2` rows per scenario across all `25` scenarios and match exact provenance stratum quotas (`15/10/10/8/7`).
7. All `6` annotation entry columns are blank (`0` pre-filled ratings); manifest SHA-256 sums match generated files.

---

## Implementation Sequence & Acceptance Criteria

| Phase | Action (Upon Approval) | Concrete Acceptance Criteria |
| :---: | :--- | :--- |
| **Step 1** | Implement V2 builder + HTML sanitizer script (`remediation/v2/build_benchmark_v2.py`) reading `schemes_cache.csv` + V1 pairs | Script runs deterministically; V1 files & MySQL remain untouched (`SHA-256` unchanged). |
| **Step 2** | Generate `benchmark_v2_pairs_unlabeled.csv`, grouped double-blind A/B sheets, `pilot_50` sheets, and `benchmark_v2_manifest.json` | All `7` automated checks in `validate_benchmark_v2.py` pass (`0` HTML tags, `0` `400`-char truncations, exact block contiguity). |
| **Step 3** | Update V2 annotator quick-reference guide matching Schema `v2.0.0` (`jurisdiction_status`, `INSUFFICIENT_INFORMATION`, demographic rules) | Both annotators acknowledge rules prior to pilot without seeing similarity scores or provenance tags. |
| **Step 4** | Execute **50-pair blind pilot** independently by Annotator A and Annotator B; run agreement validator | Ordinal $\kappa_w \ge 0.75$, `insufficient_information_flag` rate $\le 10\%$, `jurisdiction_status` match $\ge 98\%$. |
| **Step 5** | Resolve any pilot edge disagreements, freeze rubric, and complete remaining **450 pairs** (`500` total) | Dual-annotated `500` pairs complete with adjudication log; final human gold dataset signed off for **offline ML evaluation & calibration** (`Unconstrained Topical` + `Jurisdiction-Filtered` tracks). |

