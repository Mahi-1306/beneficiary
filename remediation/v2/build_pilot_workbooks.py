"""
Generate beginner-friendly Excel pilot annotation workbooks and isolated
annotator distribution packages for Benchmark V2 (Schema 2.0.0).

Outputs:
  remediation/v2/human_annotation/
    annotator_A/
      Pilot_Annotator_A.xlsx
      HUMAN_ANNOTATION_GUIDELINES.md
    annotator_B/
      Pilot_Annotator_B.xlsx
      HUMAN_ANNOTATION_GUIDELINES.md
    coordinator/
      COORDINATOR_README.md
"""

from __future__ import annotations

import hashlib
import math
import shutil
from pathlib import Path
from typing import Dict, List

import openpyxl
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter
from openpyxl.worksheet.datavalidation import DataValidation
import pandas as pd

V2_DIR = Path(__file__).resolve().parent
REPO_ROOT = V2_DIR.parents[1]

PILOT_A_CSV = V2_DIR / "pilot_50_A_sheet.csv"
PILOT_B_CSV = V2_DIR / "pilot_50_B_sheet.csv"
GUIDELINES_SRC = REPO_ROOT / "HUMAN_ANNOTATION_GUIDELINES.md"

DIST_ROOT = V2_DIR / "human_annotation"
ANNOTATOR_A_DIR = DIST_ROOT / "annotator_A"
ANNOTATOR_B_DIR = DIST_ROOT / "annotator_B"
COORDINATOR_DIR = DIST_ROOT / "coordinator"

XLSX_A_PATH = ANNOTATOR_A_DIR / "Pilot_Annotator_A.xlsx"
XLSX_B_PATH = ANNOTATOR_B_DIR / "Pilot_Annotator_B.xlsx"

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

COLUMN_WIDTHS: Dict[str, int] = {
    "pair_id": 22,
    "scenario_id": 13,
    "query_text": 42,
    "citizen_state": 16,
    "citizen_age": 12,
    "citizen_income": 22,
    "citizen_persona": 20,
    "citizen_held_docs": 32,
    "scheme_id": 11,
    "scheme_name": 38,
    "scheme_category": 28,
    "scheme_state": 18,
    "scheme_level": 18,
    "scheme_beneficiary_role": 24,
    "scheme_description": 48,
    "scheme_benefits": 64,
    "scheme_eligibility": 64,
    "documents_required": 46,
    "relevance_grade": 26,
    "jurisdiction_status": 24,
    "insufficient_information_flag": 26,
    "reasoning_note": 48,
    "uncertainty_note": 36,
}

THIN_SIDE = Side(style="thin", color="CBD5E1")
CELL_BORDER = Border(left=THIN_SIDE, right=THIN_SIDE, top=THIN_SIDE, bottom=THIN_SIDE)
HEADER_BORDER = Border(
    left=Side(style="thin", color="1E293B"),
    right=Side(style="thin", color="1E293B"),
    top=Side(style="medium", color="1E293B"),
    bottom=Side(style="medium", color="1E293B"),
)


def _estimate_row_height(row_values: List[str], widths: List[int]) -> float:
    max_lines = 3
    for val, width in zip(row_values, widths):
        text = str(val or "")
        if not text:
            continue
        effective_width = max(width - 3, 10)
        total_lines = 0
        for line in text.split("\n"):
            total_lines += max(1, math.ceil(len(line) / effective_width))
        if total_lines > max_lines:
            max_lines = total_lines
    # Cap at 409 pt (Excel maximum row height is 409.5 pt); wrapped text still holds full content safely
    return float(min(409, max(48, max_lines * 14 + 10)))


def _build_instructions_sheet(wb: openpyxl.Workbook, reviewer_label: str) -> None:
    ws = wb.active
    ws.title = "Instructions"
    ws.views.sheetView[0].showGridLines = True

    ws.column_dimensions["A"].width = 28
    ws.column_dimensions["B"].width = 42
    ws.column_dimensions["C"].width = 65

    title_fill = PatternFill("solid", fgColor="1E3A5F")
    section_fill = PatternFill("solid", fgColor="E2E8F0")
    soft_blue_fill = PatternFill("solid", fgColor="EFF6FF")
    soft_yellow_fill = PatternFill("solid", fgColor="FEF9C3")

    ws.merge_cells("A1:C1")
    ws["A1"] = f"Smart Benefit AI — Benchmark V2 Pilot Annotation Guide ({reviewer_label} | Schema v2.0.0)"
    ws["A1"].font = Font(name="Calibri", size=14, bold=True, color="FFFFFF")
    ws["A1"].fill = title_fill
    ws["A1"].alignment = Alignment(horizontal="left", vertical="center", indent=1)
    ws.row_dimensions[1].height = 32

    intro_rows = [
        ("How to Use This Workbook", "Open the 'Pilot_Annotations' tab at the bottom. Work top-to-bottom through all 50 pairs.", "Do NOT edit columns A–R (Read-Only Context). Fill only columns S–W."),
        ("Strict Independence", "Rate every pair completely on your own without discussing with the other reviewer.", "The completion counter in Row 2 tracks your progress toward 50 / 50."),
        ("Three Separate Concepts", "1. Topical Relevance (relevance_grade)\n2. Geographic Availability (jurisdiction_status)\n3. Statutory Eligibility (handled by AIBERA downstream)", "Out-of-state schemes can still be Grade 3 topically relevant! Missing optional citizen income or docs does NOT make a pair INSUFFICIENT_INFORMATION."),
    ]
    row_idx = 3
    for label, col_b, col_c in intro_rows:
        ws.cell(row=row_idx, column=1, value=label).font = Font(bold=True, size=11)
        ws.cell(row=row_idx, column=2, value=col_b)
        ws.cell(row=row_idx, column=3, value=col_c)
        for c in range(1, 4):
            cell = ws.cell(row=row_idx, column=c)
            cell.fill = soft_blue_fill if c == 1 else PatternFill("solid", fgColor="FFFFFF")
            cell.alignment = Alignment(wrap_text=True, vertical="top")
            cell.border = CELL_BORDER
        ws.row_dimensions[row_idx].height = 54
        row_idx += 1

    row_idx += 1
    ws.merge_cells(start_row=row_idx, start_column=1, end_row=row_idx, end_column=3)
    sec1 = ws.cell(row=row_idx, column=1, value="1. relevance_grade Dropdown Values (Column S)")
    sec1.font = Font(bold=True, size=12, color="0F172A")
    sec1.fill = section_fill
    ws.row_dimensions[row_idx].height = 24
    row_idx += 1

    grade_defs = [
        ("0", "Irrelevant scheme", "Unrelated welfare domain, wrong beneficiary type (e.g., institutional/factory grant for an individual), or incompatible life-stage."),
        ("1", "Weakly relevant scheme", "Shares broad sector/theme, but offers only weak, peripheral, or indirect utility that does not solve the core need."),
        ("2", "Substantially relevant scheme", "Right sector and beneficiary role with meaningful practical help, but addresses a secondary/complementary need or has an unverified demographic condition."),
        ("3", "Directly relevant scheme", "Directly targets and solves the citizen's primary stated need and fits their beneficiary role/life stage."),
        ("INSUFFICIENT_INFORMATION", "Cannot judge reliably", "Available scheme text is too vague or incomplete to judge relevance. Use sparingly; also set Column U = 1 and explain in Column W."),
    ]
    for code, name, desc in grade_defs:
        ws.cell(row=row_idx, column=1, value=code).font = Font(bold=True)
        ws.cell(row=row_idx, column=2, value=name).font = Font(bold=True)
        ws.cell(row=row_idx, column=3, value=desc)
        for c in range(1, 4):
            cell = ws.cell(row=row_idx, column=c)
            cell.alignment = Alignment(wrap_text=True, vertical="top")
            cell.border = CELL_BORDER
        ws.row_dimensions[row_idx].height = 38
        row_idx += 1

    row_idx += 1
    ws.merge_cells(start_row=row_idx, start_column=1, end_row=row_idx, end_column=3)
    sec2 = ws.cell(row=row_idx, column=1, value="2. jurisdiction_status Dropdown Values (Column T)")
    sec2.font = Font(bold=True, size=12, color="0F172A")
    sec2.fill = section_fill
    ws.row_dimensions[row_idx].height = 24
    row_idx += 1

    jur_defs = [
        ("IN_STATE_MATCH", "State Match", "scheme_state matches citizen_state."),
        ("CENTRAL_ALL_INDIA", "Central / All India", "scheme_state is 'All India' / 'Central' or scheme_level is 'Central'."),
        ("OUT_OF_STATE", "Out of State", "scheme_state is a specific Indian state/UT that differs from citizen_state."),
        ("UNKNOWN", "Unknown Jurisdiction", "scheme_state is missing, unknown, or unspecified. Never mark UNKNOWN as OUT_OF_STATE."),
    ]
    for code, name, desc in jur_defs:
        ws.cell(row=row_idx, column=1, value=code).font = Font(bold=True)
        ws.cell(row=row_idx, column=2, value=name).font = Font(bold=True)
        ws.cell(row=row_idx, column=3, value=desc)
        for c in range(1, 4):
            cell = ws.cell(row=row_idx, column=c)
            cell.alignment = Alignment(wrap_text=True, vertical="top")
            cell.border = CELL_BORDER
        ws.row_dimensions[row_idx].height = 28
        row_idx += 1

    row_idx += 1
    ws.merge_cells(start_row=row_idx, start_column=1, end_row=row_idx, end_column=3)
    sec3 = ws.cell(row=row_idx, column=1, value="3. Remaining Target Columns (Columns U, V, W)")
    sec3.font = Font(bold=True, size=12, color="0F172A")
    sec3.fill = section_fill
    ws.row_dimensions[row_idx].height = 24
    row_idx += 1

    extra_defs = [
        ("insufficient_information_flag (Col U)", "Dropdown: 0 or 1 (Required)", "Must be 1 ONLY when relevance_grade = INSUFFICIENT_INFORMATION, and 0 whenever relevance_grade is 0, 1, 2, or 3."),
        ("reasoning_note (Col V)", "Free text (Required on EVERY row)", "Write 1–2 clear sentences justifying relevance_grade (and noting any demographic restriction or missing citizen income context)."),
        ("uncertainty_note (Col W)", "Free text (Required if Col U = 1; optional otherwise)", "Use tags such as BORDERLINE_0_VS_1, BORDERLINE_1_VS_2, BORDERLINE_2_VS_3, DEMOGRAPHIC_RESTRICTION_UNVERIFIED, INSTITUTIONAL_VS_INDIVIDUAL, or INSUFFICIENT_SCHEME_DETAILS."),
        ("Color Legend", "Slate Header (Cols A–R) = Read-Only", "Gold/Green Header (Cols S–W) = Editable Annotation Columns."),
    ]
    for col_name, req, desc in extra_defs:
        ws.cell(row=row_idx, column=1, value=col_name).font = Font(bold=True)
        ws.cell(row=row_idx, column=2, value=req).font = Font(bold=True)
        ws.cell(row=row_idx, column=3, value=desc)
        for c in range(1, 4):
            cell = ws.cell(row=row_idx, column=c)
            if "Color Legend" in col_name and c == 3:
                cell.fill = soft_yellow_fill
            cell.alignment = Alignment(wrap_text=True, vertical="top")
            cell.border = CELL_BORDER
        ws.row_dimensions[row_idx].height = 40
        row_idx += 1


def _build_annotations_sheet(wb: openpyxl.Workbook, df: pd.DataFrame, reviewer_label: str) -> None:
    ws = wb.create_sheet(title="Pilot_Annotations")
    ws.views.sheetView[0].showGridLines = True

    all_columns = CONTEXT_COLUMNS + TARGET_COLUMNS
    assert list(df.columns) == all_columns, f"Unexpected columns: {list(df.columns)}"

    # Row 1: Title banner
    ws.merge_cells("A1:R1")
    ws["A1"] = f"READ-ONLY CITIZEN & SCHEME CONTEXT ({reviewer_label} | 50 Pairs) — DO NOT MODIFY COLUMNS A–R"
    ws["A1"].font = Font(name="Calibri", size=12, bold=True, color="FFFFFF")
    ws["A1"].fill = PatternFill("solid", fgColor="1E3A5F")
    ws["A1"].alignment = Alignment(horizontal="left", vertical="center", indent=1)

    ws.merge_cells("S1:W1")
    ws["S1"] = "EDITABLE ANNOTATOR ENTRIES (FILL S–W)"
    ws["S1"].font = Font(name="Calibri", size=12, bold=True, color="0F172A")
    ws["S1"].fill = PatternFill("solid", fgColor="86EFAC")
    ws["S1"].alignment = Alignment(horizontal="center", vertical="center")
    ws.row_dimensions[1].height = 26

    # Row 2 & 3: Live Completion Counter using standard Excel COUNTIFS / COUNTIF
    ws.merge_cells("A2:D2")
    ws["A2"] = "Live Annotation Completion Counter:"
    ws["A2"].font = Font(bold=True, size=11)
    ws["A2"].alignment = Alignment(horizontal="right", vertical="center")

    ws.merge_cells("E2:H2")
    ws["E2"] = '="Completed Rows: " & COUNTIFS(S5:S54,"<>",T5:T54,"<>",U5:U54,"<>",V5:V54,"<>") & " / 50 (" & TEXT(COUNTIFS(S5:S54,"<>",T5:T54,"<>",U5:U54,"<>",V5:V54,"<>")/50,"0%") & ")"'
    ws["E2"].font = Font(bold=True, size=11, color="0F172A")
    ws["E2"].fill = PatternFill("solid", fgColor="DBEAFE")
    ws["E2"].alignment = Alignment(horizontal="center", vertical="center")
    ws["E2"].border = CELL_BORDER

    ws.merge_cells("I2:W2")
    ws["I2"] = "A row counts as Complete once relevance_grade (S), jurisdiction_status (T), insufficient_information_flag (U), and reasoning_note (V) are all filled. uncertainty_note (W) is required whenever insufficient_information_flag = 1."
    ws["I2"].font = Font(italic=True, size=10, color="334155")
    ws["I2"].alignment = Alignment(horizontal="left", vertical="center", indent=1)
    ws.row_dimensions[2].height = 24

    ws.merge_cells("A3:R3")
    ws["A3"] = "Remaining Incomplete Count Per Mandatory Column →"
    ws["A3"].font = Font(bold=True, size=10, color="475569")
    ws["A3"].alignment = Alignment(horizontal="right", vertical="center")
    for col_idx, col_letter in [(19, "S"), (20, "T"), (21, "U"), (22, "V")]:
        c = ws.cell(row=3, column=col_idx, value=f'="Missing: " & (50-COUNTIF({col_letter}5:{col_letter}54,"<>"))')
        c.font = Font(bold=True, size=10, color="991B1B")
        c.fill = PatternFill("solid", fgColor="FEE2E2")
        c.alignment = Alignment(horizontal="center", vertical="center")
        c.border = CELL_BORDER
    w3 = ws.cell(row=3, column=23, value='="Tagged Notes: " & COUNTIF(W5:W54,"<>")')
    w3.font = Font(bold=True, size=10, color="334155")
    w3.fill = PatternFill("solid", fgColor="F1F5F9")
    w3.alignment = Alignment(horizontal="center", vertical="center")
    w3.border = CELL_BORDER
    ws.row_dimensions[3].height = 22

    # Row 4: Column headers
    ctx_hdr_fill = PatternFill("solid", fgColor="334155")
    tgt_hdr_fill = PatternFill("solid", fgColor="166534")
    for col_idx, col_name in enumerate(all_columns, start=1):
        cell = ws.cell(row=4, column=col_idx, value=col_name)
        cell.font = Font(name="Calibri", size=11, bold=True, color="FFFFFF")
        cell.fill = ctx_hdr_fill if col_idx <= len(CONTEXT_COLUMNS) else tgt_hdr_fill
        cell.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
        cell.border = HEADER_BORDER
        ws.column_dimensions[get_column_letter(col_idx)].width = COLUMN_WIDTHS[col_name]
    ws.row_dimensions[4].height = 30

    # Freeze rows 1-4 and columns A-B (pair_id, scenario_id)
    ws.freeze_panes = "C5"

    # Data rows 5..54
    ctx_fill_even = PatternFill("solid", fgColor="F8FAFC")
    ctx_fill_odd = PatternFill("solid", fgColor="EFF6FF")
    tgt_fill = PatternFill("solid", fgColor="FFFBEB")

    widths = [COLUMN_WIDTHS[c] for c in all_columns]
    scenario_block_idx = -1
    prev_scenario = None

    for row_offset, (_, row) in enumerate(df.iterrows()):
        excel_row = 5 + row_offset
        scen = str(row["scenario_id"])
        if scen != prev_scenario:
            scenario_block_idx += 1
            prev_scenario = scen
        ctx_fill = ctx_fill_even if scenario_block_idx % 2 == 0 else ctx_fill_odd

        row_str_values: List[str] = []
        for col_idx, col_name in enumerate(all_columns, start=1):
            raw_val = row[col_name]
            if col_name in TARGET_COLUMNS:
                # Never prefill any annotation column
                val_to_write = None
                row_str_values.append("")
            elif col_name in ("citizen_age", "scheme_id"):
                val_to_write = int(raw_val)
                row_str_values.append(str(val_to_write))
            else:
                val_to_write = str(raw_val)
                row_str_values.append(val_to_write)

            cell = ws.cell(row=excel_row, column=col_idx)
            if val_to_write is None:
                cell.value = None
            elif isinstance(val_to_write, int):
                cell.value = val_to_write
            else:
                cell.value = val_to_write
                # Prevent Excel interpreting leading '=' as formula while preserving exact string
                if val_to_write.startswith("="):
                    cell.data_type = "s"

            cell.font = Font(name="Calibri", size=10, bold=(col_name in ("pair_id", "scenario_id", "scheme_name")))
            cell.fill = ctx_fill if col_idx <= len(CONTEXT_COLUMNS) else tgt_fill
            cell.alignment = Alignment(wrap_text=True, vertical="top")
            cell.border = CELL_BORDER

        ws.row_dimensions[excel_row].height = _estimate_row_height(row_str_values, widths)

    # Dropdown validations for Columns S, T, U (Rows 5..54)
    dv_grade = DataValidation(
        type="list",
        formula1='"0,1,2,3,INSUFFICIENT_INFORMATION"',
        allow_blank=True,
    )
    dv_grade.promptTitle = "Relevance Grade"
    dv_grade.prompt = "Select 0, 1, 2, 3, or INSUFFICIENT_INFORMATION."
    dv_grade.errorTitle = "Invalid Relevance Grade"
    dv_grade.error = "Choose one of: 0, 1, 2, 3, INSUFFICIENT_INFORMATION."
    dv_grade.errorStyle = "stop"
    ws.add_data_validation(dv_grade)
    dv_grade.add("S5:S54")

    dv_jur = DataValidation(
        type="list",
        formula1='"IN_STATE_MATCH,CENTRAL_ALL_INDIA,OUT_OF_STATE,UNKNOWN"',
        allow_blank=True,
    )
    dv_jur.promptTitle = "Jurisdiction Status"
    dv_jur.prompt = "Select IN_STATE_MATCH, CENTRAL_ALL_INDIA, OUT_OF_STATE, or UNKNOWN."
    dv_jur.errorTitle = "Invalid Jurisdiction Status"
    dv_jur.error = "Choose one of: IN_STATE_MATCH, CENTRAL_ALL_INDIA, OUT_OF_STATE, UNKNOWN."
    dv_jur.errorStyle = "stop"
    ws.add_data_validation(dv_jur)
    dv_jur.add("T5:T54")

    dv_flag = DataValidation(
        type="list",
        formula1='"0,1"',
        allow_blank=True,
    )
    dv_flag.promptTitle = "Insufficient Information Flag"
    dv_flag.prompt = "Select 1 if relevance_grade is INSUFFICIENT_INFORMATION, else 0."
    dv_flag.errorTitle = "Invalid Flag"
    dv_flag.error = "Choose 0 or 1."
    dv_flag.errorStyle = "stop"
    ws.add_data_validation(dv_flag)
    dv_flag.add("U5:U54")


def build_workbook(source_csv: Path, output_xlsx: Path, reviewer_label: str) -> None:
    df = pd.read_csv(source_csv, dtype=str, keep_default_na=False)
    if len(df) != 50:
        raise ValueError(f"Expected 50 pilot rows in {source_csv}, found {len(df)}")

    wb = openpyxl.Workbook()
    _build_instructions_sheet(wb, reviewer_label)
    _build_annotations_sheet(wb, df, reviewer_label)

    output_xlsx.parent.mkdir(parents=True, exist_ok=True)
    wb.save(output_xlsx)


def _write_coordinator_readme() -> None:
    COORDINATOR_DIR.mkdir(parents=True, exist_ok=True)
    readme = """# Coordinator Intake & Validation Guide (Pilot 50)

Place completed annotator workbooks here upon collection:
- `Pilot_Annotator_A.xlsx`
- `Pilot_Annotator_B.xlsx`

Run the pilot submission validator from the repository root:

```powershell
python remediation/v2/validate_pilot_submissions.py --a remediation/v2/human_annotation/coordinator/Pilot_Annotator_A.xlsx --b remediation/v2/human_annotation/coordinator/Pilot_Annotator_B.xlsx --export-dir remediation/v2/human_annotation/coordinator/validated
```

Remember:
- Keep `annotator_A/` and `annotator_B/` strictly isolated.
- Never place provenance files, expected jurisdiction tables, or the other annotator's file inside `annotator_A/` or `annotator_B/`.
- Do not compute inter-annotator agreement scores until two genuine completed human submissions exist.
"""
    (COORDINATOR_DIR / "COORDINATOR_README.md").write_text(readme, encoding="utf-8")


def main() -> None:
    if not PILOT_A_CSV.exists() or not PILOT_B_CSV.exists():
        raise FileNotFoundError("Pilot CSV files missing under remediation/v2/")
    if not GUIDELINES_SRC.exists():
        raise FileNotFoundError(f"Updated guidelines not found: {GUIDELINES_SRC}")

    ANNOTATOR_A_DIR.mkdir(parents=True, exist_ok=True)
    ANNOTATOR_B_DIR.mkdir(parents=True, exist_ok=True)
    COORDINATOR_DIR.mkdir(parents=True, exist_ok=True)

    build_workbook(PILOT_A_CSV, XLSX_A_PATH, "Annotator A")
    build_workbook(PILOT_B_CSV, XLSX_B_PATH, "Annotator B")

    shutil.copy2(GUIDELINES_SRC, ANNOTATOR_A_DIR / "HUMAN_ANNOTATION_GUIDELINES.md")
    shutil.copy2(GUIDELINES_SRC, ANNOTATOR_B_DIR / "HUMAN_ANNOTATION_GUIDELINES.md")
    _write_coordinator_readme()

    print("Created distribution packages successfully:")
    for p in (
        XLSX_A_PATH,
        ANNOTATOR_A_DIR / "HUMAN_ANNOTATION_GUIDELINES.md",
        XLSX_B_PATH,
        ANNOTATOR_B_DIR / "HUMAN_ANNOTATION_GUIDELINES.md",
        COORDINATOR_DIR / "COORDINATOR_README.md",
    ):
        digest = hashlib.sha256(p.read_bytes()).hexdigest()[:16]
        print(f"  - {p} ({p.stat().st_size:,} bytes, sha256={digest}...)")


if __name__ == "__main__":
    main()
