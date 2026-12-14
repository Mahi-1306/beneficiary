"""
Pilot Human Annotation Submission Validator & Exporter (Benchmark V2, Schema 2.0.0).

Validates completed Annotator A and Annotator B Excel workbooks (.xlsx) or CSV files:
  1. Exactly 50 expected unique pair_ids per submission.
  2. Matching pair coverage across both submissions.
  3. Valid relevance_grade values {0, 1, 2, 3, INSUFFICIENT_INFORMATION}.
  4. Valid jurisdiction_status values {IN_STATE_MATCH, CENTRAL_ALL_INDIA, OUT_OF_STATE, UNKNOWN}.
  5. Consistent insufficient_information_flag {0, 1}.
  6. Missing annotations detection.
  7. Duplicate pair_id / (scenario_id, scheme_id) detection.
  8. Unmodified source context (18 columns A-R + original row order verified against source CSV).
  9. Required reasoning_note on all rows and required uncertainty_note on INSUFFICIENT_INFORMATION rows.
  10. Export of validated completed annotations to existing V2 CSV schema (23 columns).

Does NOT calculate agreement scores unless two genuine completed human submissions pass validation.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import openpyxl
import pandas as pd

V2_DIR = Path(__file__).resolve().parent
PILOT_A_SOURCE_CSV = V2_DIR / "pilot_50_A_sheet.csv"
PILOT_B_SOURCE_CSV = V2_DIR / "pilot_50_B_sheet.csv"

CONTEXT_COLUMNS = [
    "pair_id",
    "scenario_id",
    "query_text",
    "citizen_state",
    "citizen_age",
    "citizen_income",
    "citizen_persona",
    "citizen_held_docs",
    "scheme_id",
    "scheme_name",
    "scheme_category",
    "scheme_state",
    "scheme_level",
    "scheme_beneficiary_role",
    "scheme_description",
    "scheme_benefits",
    "scheme_eligibility",
    "documents_required",
]

TARGET_COLUMNS = [
    "relevance_grade",
    "jurisdiction_status",
    "insufficient_information_flag",
    "reasoning_note",
    "uncertainty_note",
]

FULL_SCHEMA_COLUMNS = CONTEXT_COLUMNS + TARGET_COLUMNS
VALID_RELEVANCE_GRADES = {"0", "1", "2", "3", "INSUFFICIENT_INFORMATION"}
VALID_JURISDICTION_STATUSES = {"IN_STATE_MATCH", "CENTRAL_ALL_INDIA", "OUT_OF_STATE", "UNKNOWN"}
VALID_FLAGS = {"0", "1"}


def _normalize_cell_value(val: Any, col_name: str) -> str:
    """Normalize Excel/CSV cell values cleanly (e.g., 2 or 2.0 -> '2', None -> '')."""
    if val is None:
        return ""
    if isinstance(val, float):
        if pd.isna(val):
            return ""
        if col_name in ("citizen_age", "scheme_id", "relevance_grade", "insufficient_information_flag") and val.is_integer():
            return str(int(val))
    if isinstance(val, int) and not isinstance(val, bool):
        return str(val)
    text = str(val).replace("\r\n", "\n").replace("\r", "\n").strip()
    if col_name in ("relevance_grade", "insufficient_information_flag") and text.endswith(".0"):
        prefix = text[:-2]
        if prefix.isdigit():
            return prefix
    return text


def load_submission_dataframe(path: Path) -> pd.DataFrame:
    """Load submission from Excel (.xlsx 'Pilot_Annotations' sheet) or CSV."""
    if not path.exists():
        raise FileNotFoundError(f"Submission file not found: {path}")

    suffix = path.suffix.lower()
    if suffix == ".csv":
        df = pd.read_csv(path, dtype=str, keep_default_na=False)
        for col in df.columns:
            df[col] = df[col].apply(lambda v: _normalize_cell_value(v, col))
        return df

    if suffix in (".xlsx", ".xlsm"):
        wb = openpyxl.load_workbook(path, data_only=True, read_only=True)
        try:
            sheet_name = "Pilot_Annotations" if "Pilot_Annotations" in wb.sheetnames else wb.sheetnames[-1]
            ws = wb[sheet_name]
            rows = list(ws.iter_rows(values_only=True))
        finally:
            wb.close()

        # Find the header row (row starting with 'pair_id')
        header_idx: Optional[int] = None
        for idx, row in enumerate(rows):
            if row and len(row) > 0 and str(row[0] or "").strip() == "pair_id":
                header_idx = idx
                break
        if header_idx is None:
            raise ValueError(f"Could not locate header row starting with 'pair_id' in {path}")

        headers = [str(c or "").strip() for c in rows[header_idx][: len(FULL_SCHEMA_COLUMNS)]]
        data_rows: List[Dict[str, str]] = []
        for raw_row in rows[header_idx + 1 :]:
            trimmed = list(raw_row[: len(headers)])
            if all(v is None or str(v).strip() == "" for v in trimmed):
                continue
            record = {
                col: _normalize_cell_value(trimmed[i] if i < len(trimmed) else "", col)
                for i, col in enumerate(headers)
            }
            data_rows.append(record)
        return pd.DataFrame(data_rows, columns=headers)

    raise ValueError(f"Unsupported submission file format: {path.suffix}")


def validate_single_submission(
    submission_path: Path,
    reference_csv_path: Path,
    reviewer_label: str,
    expect_blank: bool = False,
) -> Tuple[Dict[str, Any], pd.DataFrame]:
    """Validate a single annotator's submission against its immutable source CSV."""
    ref_df = pd.read_csv(reference_csv_path, dtype=str, keep_default_na=False)
    for col in CONTEXT_COLUMNS:
        ref_df[col] = ref_df[col].apply(lambda v: _normalize_cell_value(v, col))

    sub_df = load_submission_dataframe(submission_path)
    errors: List[str] = []

    if list(sub_df.columns) != FULL_SCHEMA_COLUMNS:
        errors.append(f"{reviewer_label}: Column mismatch. Expected {FULL_SCHEMA_COLUMNS}, got {list(sub_df.columns)}")
        return {"reviewer": reviewer_label, "passed": False, "errors": errors, "completed_rows": 0}, sub_df

    # Row count & duplicates
    if len(sub_df) != 50:
        errors.append(f"{reviewer_label}: Expected exactly 50 rows, found {len(sub_df)}.")
    dup_pair_ids = int(sub_df["pair_id"].duplicated().sum())
    if dup_pair_ids > 0:
        errors.append(f"{reviewer_label}: Found {dup_pair_ids} duplicate pair_id rows.")
    dup_combo = int(sub_df.duplicated(subset=["scenario_id", "scheme_id"]).sum())
    if dup_combo > 0:
        errors.append(f"{reviewer_label}: Found {dup_combo} duplicate (scenario_id, scheme_id) rows.")

    # Exact pair coverage & order matching reference CSV
    if set(sub_df["pair_id"]) != set(ref_df["pair_id"]):
        missing_ids = sorted(set(ref_df["pair_id"]) - set(sub_df["pair_id"]))
        extra_ids = sorted(set(sub_df["pair_id"]) - set(ref_df["pair_id"]))
        errors.append(f"{reviewer_label}: Pair coverage mismatch (missing={missing_ids[:5]}, extra={extra_ids[:5]}).")
    elif not sub_df["pair_id"].equals(ref_df["pair_id"]):
        errors.append(f"{reviewer_label}: Row order was modified relative to original {reference_csv_path.name}.")

    # Verify unmodified source context columns (A-R)
    if len(sub_df) == len(ref_df) and sub_df["pair_id"].equals(ref_df["pair_id"]):
        for col in CONTEXT_COLUMNS:
            if not sub_df[col].equals(ref_df[col]):
                diff_mask = sub_df[col] != ref_df[col]
                sample_pairs = sub_df.loc[diff_mask, "pair_id"].head(3).tolist()
                errors.append(f"{reviewer_label}: Source context column '{col}' was modified (pair_ids={sample_pairs}).")

    # Annotation completeness and rule consistency
    completed_count = 0
    prefilled_count = 0
    missing_counts = {c: 0 for c in ("relevance_grade", "jurisdiction_status", "insufficient_information_flag", "reasoning_note")}
    invalid_grade_rows: List[str] = []
    invalid_jur_rows: List[str] = []
    invalid_flag_rows: List[str] = []
    inconsistent_flag_rows: List[str] = []
    missing_uncertainty_on_insuf_rows: List[str] = []

    for _, row in sub_df.iterrows():
        pid = row["pair_id"]
        grade = row["relevance_grade"]
        jur = row["jurisdiction_status"]
        flag = row["insufficient_information_flag"]
        reason = row["reasoning_note"]
        uncert = row["uncertainty_note"]

        if any(x != "" for x in (grade, jur, flag, reason, uncert)):
            prefilled_count += 1

        if expect_blank:
            continue

        row_complete = True
        for req_col, val in (
            ("relevance_grade", grade),
            ("jurisdiction_status", jur),
            ("insufficient_information_flag", flag),
            ("reasoning_note", reason),
        ):
            if val == "":
                missing_counts[req_col] += 1
                row_complete = False

        if grade != "" and grade not in VALID_RELEVANCE_GRADES:
            invalid_grade_rows.append(f"{pid}='{grade}'")
        if jur != "" and jur not in VALID_JURISDICTION_STATUSES:
            invalid_jur_rows.append(f"{pid}='{jur}'")
        if flag != "" and flag not in VALID_FLAGS:
            invalid_flag_rows.append(f"{pid}='{flag}'")

        if grade != "" and flag != "":
            expected_flag = "1" if grade == "INSUFFICIENT_INFORMATION" else "0"
            if flag != expected_flag:
                inconsistent_flag_rows.append(f"{pid}(grade={grade},flag={flag})")

        if (grade == "INSUFFICIENT_INFORMATION" or flag == "1") and uncert == "":
            missing_uncertainty_on_insuf_rows.append(pid)
            row_complete = False

        if row_complete and grade in VALID_RELEVANCE_GRADES and jur in VALID_JURISDICTION_STATUSES and flag in VALID_FLAGS:
            completed_count += 1

    if expect_blank:
        if prefilled_count > 0:
            errors.append(f"{reviewer_label}: Expected blank workbook, but found {prefilled_count} rows with non-empty target cells.")
    else:
        for req_col, cnt in missing_counts.items():
            if cnt > 0:
                errors.append(f"{reviewer_label}: Missing required '{req_col}' in {cnt}/50 rows.")
        if invalid_grade_rows:
            errors.append(f"{reviewer_label}: Invalid relevance_grade values: {invalid_grade_rows[:5]}")
        if invalid_jur_rows:
            errors.append(f"{reviewer_label}: Invalid jurisdiction_status values: {invalid_jur_rows[:5]}")
        if invalid_flag_rows:
            errors.append(f"{reviewer_label}: Invalid insufficient_information_flag values: {invalid_flag_rows[:5]}")
        if inconsistent_flag_rows:
            errors.append(f"{reviewer_label}: Inconsistent grade/flag combinations: {inconsistent_flag_rows[:5]}")
        if missing_uncertainty_on_insuf_rows:
            errors.append(
                f"{reviewer_label}: Missing required uncertainty_note for INSUFFICIENT_INFORMATION rows: "
                f"{missing_uncertainty_on_insuf_rows[:5]}"
            )

    report = {
        "reviewer": reviewer_label,
        "file": str(submission_path),
        "passed": len(errors) == 0,
        "row_count": len(sub_df),
        "completed_rows": completed_count,
        "prefilled_rows": prefilled_count,
        "errors": errors,
    }
    return report, sub_df


def validate_pair_of_submissions(
    path_a: Path,
    path_b: Path,
    expect_blank: bool = False,
    export_dir: Optional[Path] = None,
) -> Dict[str, Any]:
    """Validate both submissions and export clean CSVs only if all checks pass and data is completed."""
    rep_a, df_a = validate_single_submission(path_a, PILOT_A_SOURCE_CSV, "Annotator A", expect_blank=expect_blank)
    rep_b, df_b = validate_single_submission(path_b, PILOT_B_SOURCE_CSV, "Annotator B", expect_blank=expect_blank)

    cross_errors: List[str] = []
    if set(df_a["pair_id"]) != set(df_b["pair_id"]):
        cross_errors.append("Pair ID coverage does not match between Annotator A and Annotator B submissions.")
    if df_a["pair_id"].equals(df_b["pair_id"]):
        cross_errors.append("Submission row orders are identical between Annotator A and Annotator B (expected independent order).")

    overall_passed = rep_a["passed"] and rep_b["passed"] and len(cross_errors) == 0

    exported_files: List[str] = []
    if overall_passed and not expect_blank and export_dir is not None:
        export_dir.mkdir(parents=True, exist_ok=True)
        out_a = export_dir / "pilot_50_A_submission_validated.csv"
        out_b = export_dir / "pilot_50_B_submission_validated.csv"
        df_a[FULL_SCHEMA_COLUMNS].to_csv(out_a, index=False, encoding="utf-8")
        df_b[FULL_SCHEMA_COLUMNS].to_csv(out_b, index=False, encoding="utf-8")
        exported_files = [str(out_a), str(out_b)]

    return {
        "overall_status": "PASS" if overall_passed else "FAIL",
        "mode": "PRE_ANNOTATION_BLANK_VERIFY" if expect_blank else "COMPLETED_SUBMISSION_VERIFY",
        "annotator_A": rep_a,
        "annotator_B": rep_b,
        "cross_submission_errors": cross_errors,
        "exported_csvs": exported_files,
        "agreement_note": "Agreement metrics intentionally omitted until genuine completed human submissions pass validation.",
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Validate Pilot 50 Excel/CSV submissions for Benchmark V2.")
    parser.add_argument("--a", type=Path, default=V2_DIR / "human_annotation" / "annotator_A" / "Pilot_Annotator_A.xlsx")
    parser.add_argument("--b", type=Path, default=V2_DIR / "human_annotation" / "annotator_B" / "Pilot_Annotator_B.xlsx")
    parser.add_argument("--verify-blank", action="store_true", help="Verify unstarted blank workbooks against source CSVs.")
    parser.add_argument("--export-dir", type=Path, default=None, help="Directory to export validated CSVs once completed.")
    args = parser.parse_args()

    result = validate_pair_of_submissions(
        path_a=args.a,
        path_b=args.b,
        expect_blank=args.verify_blank,
        export_dir=args.export_dir,
    )
    print(f"Pilot Submission Validation ({result['mode']}): {result['overall_status']}")
    for key in ("annotator_A", "annotator_B"):
        rep = result[key]
        print(f"  {rep['reviewer']}: passed={rep['passed']} rows={rep['row_count']} completed={rep['completed_rows']}/50 prefilled={rep['prefilled_rows']}")
        for err in rep["errors"]:
            print(f"    [ERROR] {err}")
    for err in result["cross_submission_errors"]:
        print(f"  [CROSS ERROR] {err}")
    if result["exported_csvs"]:
        print(f"  Exported CSVs: {result['exported_csvs']}")

    if result["overall_status"] != "PASS":
        sys.exit(1)


if __name__ == "__main__":
    main()
