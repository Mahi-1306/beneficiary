# Smart Benefit AI — Pilot AI Annotation Validation Report

**Document:** `PILOT_AI_ANNOTATION_VALIDATION_REPORT.md`  
**Date:** 2026-12-10  
**Source Workbook:** [Pilot_AI_Annotated.xlsx](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/human_annotation/coordinator/Pilot_AI_Annotated.xlsx)  
**Exported CSV:** [pilot_ai_annotations.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/human_annotation/coordinator/pilot_ai_annotations.csv)  
**Provenance Metadata:** [pilot_ai_annotations_metadata.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/human_annotation/coordinator/pilot_ai_annotations_metadata.json)  

> [!IMPORTANT]
> **Provenance Notice (`AI_GENERATED`):** All `50` relevance judgments in `Pilot_AI_Annotated.xlsx` are **AI-generated** labels, **NOT** independent human annotations and **NOT** human gold-standard ground truth. Inter-human agreement metrics ($\kappa_w$) were intentionally **not** computed.

---

## 1. Validation Summary (`PASS`)

| Validation Check | Status | Actual Measured Result |
| :--- | :---: | :--- |
| Expected 50 unique `pair_id`s matching Benchmark V2 pilot | **PASS** | `50 / 50` unique `pair_id`s; `0` missing; `0` extra; `0` duplicates. |
| Exact match with V2 pilot source context (`18` cols A–R & order) | **PASS** | Row order matches `pilot_50_A_sheet.csv` `100%`; `0` context column modifications across all `18` columns. |
| Valid `relevance_grade` (`0, 1, 2, 3, INSUFFICIENT_INFORMATION`) | **PASS** | `0` invalid grades (`0: 15`, `1: 14`, `2: 12`, `3: 9`; `INSUFFICIENT_INFORMATION: 0`). |
| Valid `jurisdiction_status` (`IN_STATE_MATCH`, `CENTRAL_ALL_INDIA`, `OUT_OF_STATE`, `UNKNOWN`) | **PASS** | `0` invalid values; **`0 / 50` mismatches** vs. deterministic `expected_jurisdiction_status` (`CENTRAL_ALL_INDIA: 23`, `OUT_OF_STATE: 14`, `IN_STATE_MATCH: 13`). |
| Consistent `insufficient_information_flag` (`{0, 1}`) | **PASS** | All `50` rows have `insufficient_information_flag = 0`, matching `0` `INSUFFICIENT_INFORMATION` grades. |
| Complete `reasoning_note` | **PASS** | `50 / 50` non-empty concise explanations. |
| `uncertainty_note` compliance | **PASS** | `0 / 50` required (`0` `INSUFFICIENT_INFORMATION` rows); **note:** `0 / 50` rows carried optional borderline tags. |
| Benchmark V2 schema preservation | **PASS** | Exported CSV preserves exact `23`-column Schema `v2.0.0`; `AI_GENERATED` provenance stored separately in JSON metadata. |

---

## 2. Exported Artifacts & Checksums

- **Source Workbook SHA-256:** `114ed728f6ebc2066ed1918d07201ca2805deb745211f9ed0c867e7f57b0ba40`
- **Exported CSV (`50 × 23`) SHA-256:** `4f7ceec5c5633d7ee88480cb912292acb71f472944a5d12ede48fe2bda8e635d`
- **Metadata File:** `pilot_ai_annotations_metadata.json` (`annotation_provenance = "AI_GENERATED"`, `is_independent_human_gold = false`).

---

## 3. Label & Jurisdiction Distributions (`N = 50`)

- **By `relevance_grade`:** `0`: `15` (`30%`) | `1`: `14` (`28%`) | `2`: `12` (`24%`) | `3`: `9` (`18%`).
- **By `jurisdiction_status`:** `CENTRAL_ALL_INDIA`: `23` (`46%`) | `OUT_OF_STATE`: `14` (`28%`) | `IN_STATE_MATCH`: `13` (`26%`).
- **Scenario accessibility notes:** `24 / 25` scenarios have at least one `grade >= 1` candidate topically (`BENCH_Q09` has both candidates graded `0`), and `23 / 25` scenarios have at least one state-accessible candidate (`IN_STATE_MATCH` or `CENTRAL_ALL_INDIA`) with `grade >= 1` (`BENCH_Q08` and `BENCH_Q09` have `0` accessible relevant utility across their `2` pilot candidates).
