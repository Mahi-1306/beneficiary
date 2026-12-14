# Smart Benefit AI — Benchmark V2 Pilot Annotation Start Checklist

**Document:** `PILOT_ANNOTATION_START_CHECKLIST.md`  
**Date:** 2026-12-06  
**Benchmark Version:** `benchmark_v2.0.0` | **Schema Version:** `2.0.0`  
**Audit Scope:** Read-only pre-annotation readiness audit across [pilot_50_A_sheet.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/pilot_50_A_sheet.csv), [pilot_50_B_sheet.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/pilot_50_B_sheet.csv), [benchmark_v2_manifest.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/benchmark_v2_manifest.json), [HUMAN_ANNOTATION_GUIDELINES.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/HUMAN_ANNOTATION_GUIDELINES.md), and [BENCHMARK_V2_REMEDIATION_PLAN.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/BENCHMARK_V2_REMEDIATION_PLAN.md).

---

## 1. Pre-Annotation Audit Results (`10 / 10` Checks)

| # | Check | Status | Verified Evidence |
| :---: | :--- | :---: | :--- |
| 1 | Both pilot sheets contain exactly 50 identical pairs | **PASS** | Both `pilot_50_A_sheet.csv` and `pilot_50_B_sheet.csv` have `50` rows (`25` scenarios × `2`), cell-identical when sorted by `pair_id`, with independent scenario-block & within-block ordering (`SHA-256`: `8d22bb4a...` vs. `290f5519...`). |
| 2 | Both have the same five annotation target columns | **PASS** | Exact matching columns in both sheets: `relevance_grade`, `jurisdiction_status`, `insufficient_information_flag`, `reasoning_note`, `uncertainty_note`. |
| 3 | Neither contains prefilled annotation values | **PASS** | `0 / 50` non-empty cells across all `5` annotation target columns in both `pilot_50_A_sheet.csv` and `pilot_50_B_sheet.csv`. |
| 4 | Annotators cannot see coordinator-only provenance or model predictions | **PASS** | `0` prohibited columns (`candidate_source`, `retrieval_rank_in_pool`, `semantic_similarity`, `expected_jurisdiction_status`, `scheme_source_provenance`, `mysql_source`, `caste_criteria`, `gender_criteria`, `disability_required`, `bpl_required`, `predicted_grade`, `aibera_eligible`) in either pilot CSV. |
| 5 | Full scheme eligibility and benefit text is readable | **PASS** | Untruncated text ranges in pilot: `scheme_benefits` (`19–5,771` chars), `scheme_eligibility` (`42–2,967` chars), `documents_required` (`34–2,033` chars), `scheme_description` (`75–300` chars); `0` residual HTML tags or HTML entities; bulleted newlines (`- ...`) preserved. |
| 6 | Unknown jurisdiction is not automatically classified as out-of-state | **PASS** | `expected_jurisdiction()` in `build_benchmark_v2.py` maps blank/`UNKNOWN`/`null` `scheme_state` to `"UNKNOWN"`, never `"OUT_OF_STATE"` (`unknown_misclassified = 0`; pilot reference counts: `23` `CENTRAL_ALL_INDIA`, `14` `OUT_OF_STATE`, `13` `IN_STATE_MATCH`). *(Operational briefing note in Section 2 below: remind reviewers that `UNKNOWN` is a valid 4th `jurisdiction_status` entry alongside `IN_STATE_MATCH`, `CENTRAL_ALL_INDIA`, and `OUT_OF_STATE`.)* |
| 7 | Insufficient information is handled consistently | **PASS** | `HUMAN_ANNOTATION_GUIDELINES.md` and `BENCHMARK_V2_REMEDIATION_PLAN.md` both require `relevance_grade = INSUFFICIENT_INFORMATION` + `insufficient_information_flag = 1` + `reasoning_note`, kept separate from ordinal `Grade 0` and evaluated separately via binary $\kappa$. *(Note: V2 eliminates V1's 400-char truncation referenced in `HUMAN_ANNOTATION_GUIDELINES.md`.)* |
| 8 | Annotation instructions distinguish relevance from eligibility | **PASS** | Both docs clearly separate topical relevance (`0–3`), geographic applicability (`jurisdiction_status`), and deterministic statutory verification (**AIBERA** in `EligibilityRankingService.java`). *(Doc-sync advisory in Section 2: provide V2 Schema `2.0.0` column mapping since `HUMAN_ANNOTATION_GUIDELINES.md` pre-dates adding `jurisdiction_status` and untruncated `documents_required`.)* |
| 9 | All source-record notices are documented | **PASS** | All `8` source-record notices are recorded in `benchmark_v2_manifest.json` (`warnings`), including the `2` schemes present in the 50-pair pilot (`scheme_id=2828`, `scheme_id=3218`) whose MySQL `beneficiary_type` is NULL (`"Not specified in source record"`). |
| 10 | Two annotators have separate files and cannot accidentally overwrite each other's work | **PASS** | Distinct input paths (`remediation/v2/pilot_50_A_sheet.csv` vs. `remediation/v2/pilot_50_B_sheet.csv`) and distinct submission paths prevent accidental overwrites. |

---

## 2. Important Pre-Launch Reviewer Briefing Notes (No File Edits Needed to Start)

Because [HUMAN_ANNOTATION_GUIDELINES.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/HUMAN_ANNOTATION_GUIDELINES.md) was authored prior to implementing Schema `v2.0.0`, brief both reviewers with these exact V2 clarifications before distributing the pilot CSVs:

1. **Five Target Columns in V2 Pilot Sheets (Replacing V1's 4-Column Table):**
   - `relevance_grade`: Enter `0`, `1`, `2`, `3`, or `INSUFFICIENT_INFORMATION`.
   - `jurisdiction_status`: Enter `IN_STATE_MATCH`, `CENTRAL_ALL_INDIA`, `OUT_OF_STATE`, or `UNKNOWN` (use `UNKNOWN` only if `scheme_state` is missing/unclear; never assume `OUT_OF_STATE`).
   - `insufficient_information_flag`: Enter `1` if `relevance_grade = INSUFFICIENT_INFORMATION`, else `0`.
   - `reasoning_note`: Required 1–2 sentence justification.
   - `uncertainty_note`: Optional tags (`BORDERLINE_0_VS_1`, `BORDERLINE_1_VS_2`, `BORDERLINE_2_VS_3`, `DEMOGRAPHIC_RESTRICTION_UNVERIFIED`, `INSTITUTIONAL_VS_INDIVIDUAL`).
2. **Full Untruncated Text Available:** Unlike V1, `pilot_50_A_sheet.csv` and `pilot_50_B_sheet.csv` contain complete `scheme_benefits`, `scheme_eligibility`, and `documents_required` text (only `scheme_description` remains source-capped at `300` chars from upstream `Schemes.csv`). Only use `INSUFFICIENT_INFORMATION` when the full text itself lacks sufficient detail to assign a grade.
3. **Source-Record Notices Relevant to Pilot (`scheme_id=2828` & `3218`):** Two pilot schemes carry `scheme_beneficiary_role = "Not specified in source record"` because MySQL `beneficiary_type` is NULL:
   - `scheme_id=2828`: *National Handloom Development Programme: Concessional Credit/Weaver MUDRA Scheme*
   - `scheme_id=3218`: *Prabhuddha Overseas Scholarship*
   Do **not** mark these `INSUFFICIENT_INFORMATION` solely for that label—judge beneficiary scope from their full `scheme_description`, `scheme_benefits`, and `scheme_eligibility` columns.
   *(Full 8-notice catalog list also includes `709`, `4693`, `4699` [NULL `beneficiary_type`], `4693` [NULL `level`], and `3236`, `3276` [NULL `documents_required`], documented in `benchmark_v2_manifest.json`.)*

---

## 3. Pilot Start Checklist (Coordinator, Annotator A, Annotator B)

### Coordinator Pre-Flight
- [x] Verify `validate_benchmark_v2.py` exits `0` (`11/11` passed).
- [ ] Confirm Annotator A receives **only** [pilot_50_A_sheet.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/pilot_50_A_sheet.csv) (`SHA-256: 8d22bb4a...`) + Section 2 briefing notes + [HUMAN_ANNOTATION_GUIDELINES.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/HUMAN_ANNOTATION_GUIDELINES.md).
- [ ] Confirm Annotator B receives **only** [pilot_50_B_sheet.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/pilot_50_B_sheet.csv) (`SHA-256: 290f5519...`) + Section 2 briefing notes + [HUMAN_ANNOTATION_GUIDELINES.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/HUMAN_ANNOTATION_GUIDELINES.md).
- [ ] Confirm neither reviewer receives `benchmark_v2_provenance.csv`, similarity scores, model outputs, or the other reviewer's file.

### Reviewer Execution Rules (Both Annotator A & Annotator B)
- [ ] Keep original files intact; save completed pilot work as:
  - Annotator A → `remediation/v2/pilot_50_A_submission.csv`
  - Annotator B → `remediation/v2/pilot_50_B_submission.csv`
- [ ] Work completely independently (`0` cross-reviewer discussion until both submissions are collected).
- [ ] Evaluate all `50` rows (`25` scenario blocks × `2` candidates); ensure `relevance_grade`, `jurisdiction_status`, `insufficient_information_flag`, and `reasoning_note` are non-empty on every row.
- [ ] Do **not** alter any read-only context columns (`pair_id` through `documents_required`).

### Pilot Exit Gate (Before Launching Remaining `450` Pairs)
- [ ] Compute **Quadratic Weighted Cohen's Kappa ($\kappa_w$)** strictly on ordinal `{0, 1, 2, 3}` pairs (target **$\kappa_w \ge 0.75$**; calibration session if $0.60$–$0.75$; halt if $< 0.60$).
- [ ] Compute **`insufficient_information_flag` agreement ($\kappa_{\text{binary}}$)** separately and confirm rate **$\le 10\%$**.
- [ ] Confirm `jurisdiction_status` agreement **$\ge 98\%$** against coordinator reference (`benchmark_v2_provenance.csv`).
- [ ] Resolve any edge disagreements in a documented adjudication log before distributing full `500`-pair `annotator_A_sheet.csv` and `annotator_B_sheet.csv`.
