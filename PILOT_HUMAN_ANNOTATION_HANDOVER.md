# Smart Benefit AI — Benchmark V2 Pilot Human Annotation Handover

**Document:** `PILOT_HUMAN_ANNOTATION_HANDOVER.md`  
**Date:** 2026-12-10  
**Benchmark Version:** `benchmark_v2.0.0` | **Schema Version:** `2.0.0`  
**Status:** Ready for Genuine Independent Human Annotation (Stop Gate Before Pilot Scoring)

---

## 1. Files Created and Modified (Exact Absolute Paths)

### Modified
- `c:\Users\kmahi\OneDrive\Desktop\new project\HUMAN_ANNOTATION_GUIDELINES.md` — Updated cleanly to Benchmark V2 Schema `2.0.0` (`relevance_grade` `0–3` + `INSUFFICIENT_INFORMATION`, 4 `jurisdiction_status` values, `insufficient_information_flag`, required `reasoning_note`, conditional `uncertainty_note`, separated topical relevance vs. jurisdiction vs. AIBERA eligibility, non-pilot hypothetical examples).

### Created
- **Workbook Generator Script:**
  - `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\build_pilot_workbooks.py`
- **Submission Validator & CSV Exporter:**
  - `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\validate_pilot_submissions.py`
- **Isolated Distribution Packages (`remediation\v2\human_annotation\`):**
  - `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\annotator_A\Pilot_Annotator_A.xlsx`
  - `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\annotator_A\HUMAN_ANNOTATION_GUIDELINES.md`
  - `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\annotator_B\Pilot_Annotator_B.xlsx`
  - `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\annotator_B\HUMAN_ANNOTATION_GUIDELINES.md`
  - `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\coordinator\COORDINATOR_README.md`
- **Handover Report:**
  - `c:\Users\kmahi\OneDrive\Desktop\new project\PILOT_HUMAN_ANNOTATION_HANDOVER.md`

### Preserved Unchanged
- All V1 files (`remediation/data/*`, `remediation/annotation/*`), V2 CSVs and manifest (`remediation/v2/pilot_50_A_sheet.csv`, `pilot_50_B_sheet.csv`, `benchmark_v2_pairs_unlabeled.csv`, `benchmark_v2_manifest.json`), MySQL `beneficiary_system_v2`, ML model `.joblib`/`.npy` artifacts, and Spring Boot / React source files.

---

## 2. Verification & Validation Results

1. **Benchmark V2 Suite (`python remediation/v2/validate_benchmark_v2.py`):** **PASS (`11 / 11` checks)**
   - Exact `500` pairs, `409` verified complete schemes, identical V2 schema across A/B, independent scenario-grouped ordering, `0` prefilled answers, `0` missing context fields, `0` silent text truncations, `0` residual HTML tags/entities, exact global/pilot provenance quotas, `50` pilot pairs (`25 × 2`), and exact SHA-256 manifest match.
2. **Pre-Annotation Blank Workbook Verification (`python remediation/v2/validate_pilot_submissions.py --verify-blank`):** **PASS**
   - **Annotator A (`Pilot_Annotator_A.xlsx`):** `passed=True`, `rows=50`, `completed=0/50`, `prefilled=0`.
   - **Annotator B (`Pilot_Annotator_B.xlsx`):** `passed=True`, `rows=50`, `completed=0/50`, `prefilled=0`.
3. **Excel Workbook Feature & Isolation Verification:** **PASS**
   - Both workbooks contain two worksheets (`Instructions`, `Pilot_Annotations`), frozen header/key panes (`C5`), wrapped text, dynamic row heights up to `409` pt, live Excel `COUNTIFS`/`COUNTIF` completion counters (`E2` & Row 3), and strict dropdown lists on `S5:S54` (`0,1,2,3,INSUFFICIENT_INFORMATION`), `T5:T54` (`IN_STATE_MATCH,CENTRAL_ALL_INDIA,OUT_OF_STATE,UNKNOWN`), and `U5:U54` (`0,1`).
   - Exact text parity against source CSVs verified (`max scheme_benefits = 5,771` chars preserved without truncation).
   - Folder isolation verified: `annotator_A/` and `annotator_B/` contain strictly their own workbook and an identical `HUMAN_ANNOTATION_GUIDELINES.md` (`sha256=884bd840125cc5a4...`), with zero provenance, predictions, or cross-reviewer files.
4. **Submission Validator Self-Tests:** **PASS** — Verified in temporary test copies that blank sheets fail completed check, fully populated `.xlsx` submissions pass & export cleanly to 23-column CSVs, and inconsistent `grade`/`flag` pairs are rejected cleanly. No agreement scores were computed.

---

## 3. Instructions for Annotator A

1. Open **only** `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\annotator_A\Pilot_Annotator_A.xlsx` and read `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\annotator_A\HUMAN_ANNOTATION_GUIDELINES.md`.
2. Review the `Instructions` worksheet first, then switch to `Pilot_Annotations`.
3. Do **not** modify any read-only context column (`A`–`R`: `pair_id` through `documents_required`) and do **not** sort or reorder rows.
4. For each of the `50` rows (`5`–`54`), fill columns `S`–`W`:
   - **`S` (`relevance_grade`):** Dropdown `0`, `1`, `2`, `3`, or `INSUFFICIENT_INFORMATION`.
   - **`T` (`jurisdiction_status`):** Dropdown `IN_STATE_MATCH`, `CENTRAL_ALL_INDIA`, `OUT_OF_STATE`, or `UNKNOWN`.
   - **`U` (`insufficient_information_flag`):** Dropdown `1` (only if `S = INSUFFICIENT_INFORMATION`), else `0`.
   - **`V` (`reasoning_note`):** Required 1–2 sentence explanation on every row.
   - **`W` (`uncertainty_note`):** Required when `S = INSUFFICIENT_INFORMATION` / `U = 1`; optional standardized tags on borderline rows.
5. Work completely independently without consulting Annotator B. Confirm cell `E2` reads **`Completed Rows: 50 / 50 (100%)`**, save the workbook, and submit it to the coordinator folder.

---

## 4. Instructions for Annotator B

1. Open **only** `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\annotator_B\Pilot_Annotator_B.xlsx` and read `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\annotator_B\HUMAN_ANNOTATION_GUIDELINES.md`.
2. Notice your `50` pairs are in an independent scenario-block and candidate order (`BENCH_Q06`, `BENCH_Q08`, ...); do **not** reorder rows or discuss ratings with Annotator A.
3. Follow the exact same Schema `2.0.0` column rules (`A`–`R` read-only; fill `S`–`W`), verify `E2` shows **`Completed Rows: 50 / 50 (100%)`**, save the workbook, and submit it to the coordinator folder.

---

## 5. Instructions for Submitting & Validating Completed Workbooks

1. Once both reviewers finish independently, copy the completed workbooks into `c:\Users\kmahi\OneDrive\Desktop\new project\remediation\v2\human_annotation\coordinator\`:
   - `Pilot_Annotator_A.xlsx`
   - `Pilot_Annotator_B.xlsx`
2. Run validation and CSV export from the repository root:

```powershell
python remediation/v2/validate_pilot_submissions.py --a remediation/v2/human_annotation/coordinator/Pilot_Annotator_A.xlsx --b remediation/v2/human_annotation/coordinator/Pilot_Annotator_B.xlsx --export-dir remediation/v2/human_annotation/coordinator/validated
```

3. Only after `validate_pilot_submissions.py` outputs **`PASS`** for both completed submissions should inter-annotator agreement (Quadratic Weighted Cohen's Kappa $\kappa_w$ + separate binary `insufficient_information_flag` agreement) be computed.

---

## 6. Unresolved Issues & Notices

- **Awaiting Genuine Human Annotations:** Both pilot workbooks remain intentionally unannotated (`0 / 50` filled); agreement metrics cannot be computed until both genuine human submissions are returned.
- **Upstream Source Metadata Notices:** Two schemes in the 50-pair pilot (`scheme_id=2828` and `scheme_id=3218`) carry `"Not specified in source record"` in `scheme_beneficiary_role` because MySQL `beneficiary_type` is NULL, and `scheme_description` across schemes is capped at `300` chars from upstream `Schemes.csv` (complete `scheme_benefits` and `scheme_eligibility` are present and untruncated).
