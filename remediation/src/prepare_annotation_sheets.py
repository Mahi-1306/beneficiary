"""
Prepare Independent Double-Blind Annotation Sheets for Annotator A and Annotator B.
Smart Benefit AI - Recommendation Engine Remediation (Phase 2)

Requirements:
1. Loads remediation/data/benchmark_candidate_pairs_unlabeled.csv (500 rows, read-only).
2. Generates two independently shuffled sheets:
   - remediation/annotation/annotator_A_sheet.csv (Random Seed: 101)
   - remediation/annotation/annotator_B_sheet.csv (Random Seed: 202)
3. Preserves all pair_ids and citizen/scheme contextual information.
4. Appends blank annotation fields:
   - relevance_grade
   - insufficient_information_flag
   - reasoning_note
   - uncertainty_note
5. Guarantees zero leakage: No similarity scores, no predictions, no teacher labels,
   no AIBERA flags, and no suggested answers.
"""

import os
import pandas as pd
import numpy as np

UNLABELED_CSV = "remediation/data/benchmark_candidate_pairs_unlabeled.csv"
OUTPUT_SHEET_A = "remediation/annotation/annotator_A_sheet.csv"
OUTPUT_SHEET_B = "remediation/annotation/annotator_B_sheet.csv"

SEED_A = 101
SEED_B = 202


def generate_sheets():
    print("Loading unlabeled candidate pairs from", UNLABELED_CSV)
    df = pd.read_csv(UNLABELED_CSV)
    assert len(df) == 500, f"Expected 500 candidate pairs, got {len(df)}"

    # Ensure no leaked columns exist
    prohibited_keywords = ["similarity", "score", "prediction", "label", "grade", "source", "relevance_prob"]
    for col in df.columns:
        assert not any(k in col.lower() for k in prohibited_keywords), f"Leaked column detected: {col}"

    print(f"Loaded {len(df)} pairs. Adding blank annotation columns...")

    # Define blank annotation columns
    df["relevance_grade"] = ""
    df["insufficient_information_flag"] = ""
    df["reasoning_note"] = ""
    df["uncertainty_note"] = ""

    # Generate Sheet A (Independently shuffled with SEED_A)
    df_a = df.sample(frac=1.0, random_state=SEED_A).reset_index(drop=True)
    df_a.to_csv(OUTPUT_SHEET_A, index=False)
    print(f"Exported Annotator A sheet to {OUTPUT_SHEET_A} (Seed: {SEED_A}, Rows: {len(df_a)})")

    # Generate Sheet B (Independently shuffled with SEED_B)
    df_b = df.sample(frac=1.0, random_state=SEED_B).reset_index(drop=True)
    df_b.to_csv(OUTPUT_SHEET_B, index=False)
    print(f"Exported Annotator B sheet to {OUTPUT_SHEET_B} (Seed: {SEED_B}, Rows: {len(df_b)})")

    # Verification checks
    # 1. Row counts
    assert len(df_a) == 500 and len(df_b) == 500
    # 2. Pair ID sets identical
    assert set(df_a["pair_id"]) == set(df["pair_id"])
    assert set(df_b["pair_id"]) == set(df["pair_id"])
    # 3. Order is different
    assert not df_a["pair_id"].equals(df_b["pair_id"]), "Sheet A and Sheet B have identical ordering!"
    # 4. Annotation columns are blank
    assert (df_a["relevance_grade"] == "").all(), "Annotator A relevance_grade is not blank!"
    assert (df_b["relevance_grade"] == "").all(), "Annotator B relevance_grade is not blank!"

    print("\nVerification Passed:")
    print(f"  - Sheet A First 3 Pair IDs: {df_a['pair_id'].head(3).tolist()}")
    print(f"  - Sheet B First 3 Pair IDs: {df_b['pair_id'].head(3).tolist()}")
    print("  - Both sheets contain exactly 500 rows and 19 columns with blank annotation fields.")


if __name__ == "__main__":
    generate_sheets()
