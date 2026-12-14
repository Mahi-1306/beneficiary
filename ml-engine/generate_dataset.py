"""
Main Dataset Generation Script.
Generates reproducible pairwise dataset (Beneficiary Scenario × Government Scheme)
according to DATASET_DESIGN.md Revision 3.0.
"""

import os
import json
import logging
from typing import List, Dict, Any
import numpy as np
import pandas as pd
from sentence_transformers import SentenceTransformer

from src.db import fetch_all_schemes
from src.synthetic_scenarios import generate_scenarios, sample_candidates_for_query, CitizenScenario
from src.waterfall_labeler import (
    evaluate_category_overlap,
    evaluate_persona_alignment,
    assign_relevance_grade,
)
from src.feature_builder import build_pair_record, PROHIBITED_SENSITIVE_COLUMNS

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

OUTPUT_CSV = "data/beneficiary_scheme_training_set.csv"
OUTPUT_METADATA = "data/dataset_metadata.json"
OUTPUT_REPORT = "reports/dataset_generation_report.md"
EMBEDDINGS_CACHE = "data/scheme_embeddings.npy"


def get_or_create_scheme_embeddings(schemes_df: pd.DataFrame, model_name: str = "all-MiniLM-L6-v2") -> np.ndarray:
    """
    Compute and cache normalized dense embeddings for all schemes.
    """
    if os.path.exists(EMBEDDINGS_CACHE):
        logger.info(f"Loading cached scheme embeddings from {EMBEDDINGS_CACHE}...")
        embeddings = np.load(EMBEDDINGS_CACHE)
        if len(embeddings) == len(schemes_df):
            return embeddings
        logger.warning("Cached embeddings length mismatch. Recomputing...")

    logger.info(f"Computing embeddings for {len(schemes_df)} schemes using {model_name}...")
    model = SentenceTransformer(model_name)
    texts = schemes_df["combined_text"].tolist()
    embeddings = model.encode(texts, batch_size=64, show_progress_bar=True, convert_to_numpy=True)

    # Normalize vectors for fast cosine similarity via dot product
    norms = np.linalg.norm(embeddings, axis=1, keepdims=True)
    norms[norms == 0] = 1e-10
    normalized_embeddings = embeddings / norms

    os.makedirs(os.path.dirname(EMBEDDINGS_CACHE), exist_ok=True)
    np.save(EMBEDDINGS_CACHE, normalized_embeddings)
    logger.info(f"Saved normalized scheme embeddings to {EMBEDDINGS_CACHE}")
    return normalized_embeddings


def main():
    logger.info("=== STEP 1: LOAD GOVERNMENT SCHEMES ===")
    schemes_df = fetch_all_schemes(use_cache=True)
    total_schemes = len(schemes_df)
    logger.info(f"Loaded {total_schemes} schemes.")

    # Create mapping from scheme_id to row index
    scheme_id_to_idx = {row["scheme_id"]: i for i, row in schemes_df.iterrows()}

    logger.info("=== STEP 2: LOAD / COMPUTE SCHEME EMBEDDINGS ===")
    scheme_embeddings = get_or_create_scheme_embeddings(schemes_df)

    logger.info("=== STEP 3: GENERATE REPRODUCIBLE SCENARIOS ===")
    scenarios = generate_scenarios(seed=42)
    logger.info(f"Generated {len(scenarios)} citizen scenarios across {len(set(s.scenario_family_id for s in scenarios))} families.")

    logger.info("=== STEP 4: EMBED QUERIES & SAMPLE CANDIDATES ===")
    encoder_model = SentenceTransformer("all-MiniLM-L6-v2")
    query_texts = [s.query_text for s in scenarios]
    query_embeddings = encoder_model.encode(query_texts, batch_size=32, show_progress_bar=False, convert_to_numpy=True)
    q_norms = np.linalg.norm(query_embeddings, axis=1, keepdims=True)
    q_norms[q_norms == 0] = 1e-10
    query_embeddings = query_embeddings / q_norms

    all_records: List[Dict[str, Any]] = []
    group_sizes: Dict[int, int] = {}

    for i, scenario in enumerate(scenarios):
        q_vec = query_embeddings[i]
        scenario_dict = scenario.__dict__

        # Sample exactly 20 candidates
        candidate_df = sample_candidates_for_query(scenario, schemes_df, k_candidates=20, seed=42)
        group_sizes[scenario.workflow_id] = len(candidate_df)

        for _, scheme_row in candidate_df.iterrows():
            scheme_id = scheme_row["scheme_id"]
            scheme_idx = scheme_id_to_idx[scheme_id]
            s_vec = scheme_embeddings[scheme_idx]

            # Cosine similarity is dot product of normalized vectors
            sim = float(np.dot(q_vec, s_vec))
            sim = max(0.0, min(1.0, sim))  # Clamp to [0, 1]

            # Category & persona evaluations
            cat_overlap = evaluate_category_overlap(scenario.intent_category, scheme_row["scheme_category"])
            persona_align = evaluate_persona_alignment(scenario.intent_persona, scheme_row["scheme_beneficiary_role"])

            # Priority waterfall relevance grade
            grade = assign_relevance_grade(sim, cat_overlap, persona_align)

            # Build pair record
            record = build_pair_record(
                scenario_dict=scenario_dict,
                scheme_row=scheme_row,
                semantic_sim=sim,
                category_overlap=cat_overlap,
                persona_alignment=persona_align,
                relevance_grade=grade,
            )
            all_records.append(record)

    df_dataset = pd.DataFrame(all_records)
    logger.info(f"Generated dataset with {len(df_dataset)} total pairwise records.")

    logger.info("=== STEP 5: VERIFY INTEGRITY & SENSITIVE ATTRIBUTE EXCLUSION ===")
    # Safety Check: Assert no sensitive column exists in dataset columns
    detected_prohibited = [c for c in df_dataset.columns if c in PROHIBITED_SENSITIVE_COLUMNS]
    if detected_prohibited:
        raise ValueError(f"CRITICAL SAFETY VIOLATION: Prohibited sensitive columns detected in dataset: {detected_prohibited}")
    logger.info("PASSED: Zero prohibited sensitive attributes detected in ranking feature matrix.")

    # Group size check: exactly 20 candidates per workflow_id
    assert all(size == 20 for size in group_sizes.values()), "Group size error: Every query must have exactly 20 candidates!"
    logger.info(f"PASSED: All {len(group_sizes)} query groups contain exactly 20 candidate schemes.")

    logger.info("=== STEP 6: SAVE DATASET & METADATA ===")
    os.makedirs(os.path.dirname(OUTPUT_CSV), exist_ok=True)
    df_dataset.to_csv(OUTPUT_CSV, index=False)
    logger.info(f"Saved dataset to {OUTPUT_CSV}")

    label_counts = df_dataset["relevance_grade"].value_counts().to_dict()
    logger.info(f"Label distribution: {label_counts}")

    metadata = {
        "dataset_name": "SmartBenefit_Phase2_Training_Set",
        "total_records": len(df_dataset),
        "total_queries": len(group_sizes),
        "candidates_per_query": 20,
        "total_scenario_families": len(set(df_dataset["scenario_family_id"])),
        "label_distribution": {str(k): int(v) for k, v in sorted(label_counts.items())},
        "columns": list(df_dataset.columns),
        "prohibited_columns_excluded": list(PROHIBITED_SENSITIVE_COLUMNS),
        "embedding_model": "all-MiniLM-L6-v2",
        "random_seed": 42,
    }

    with open(OUTPUT_METADATA, "w") as f:
        json.dump(metadata, f, indent=2)
    logger.info(f"Saved metadata to {OUTPUT_METADATA}")

    # Generate Markdown Report
    os.makedirs(os.path.dirname(OUTPUT_REPORT), exist_ok=True)
    with open(OUTPUT_REPORT, "w") as f:
        f.write("# Dataset Generation Report\n\n")
        f.write("**Document:** `reports/dataset_generation_report.md`  \n")
        f.write("**Status:** Successfully Generated & Verified  \n\n")
        f.write("## 1. Dataset Summary\n\n")
        f.write(f"- **Total Candidate Pairs:** {len(df_dataset):,}\n")
        f.write(f"- **Total Citizen Query Workflows:** {len(group_sizes)}\n")
        f.write(f"- **Candidates Per Query (Group Size):** 20\n")
        f.write(f"- **Distinct Scenario Families:** {len(set(df_dataset['scenario_family_id']))}\n")
        f.write(f"- **Catalog Schemes Utilized:** 4,703\n")
        f.write(f"- **Embedding Model Used:** `all-MiniLM-L6-v2` (384-dimensional dense vectors)\n\n")

        f.write("## 2. Pseudo-Label Distribution\n\n")
        f.write("| Relevance Grade | Meaning | Count | Percentage |\n")
        f.write("| :---: | :--- | :---: | :---: |\n")
        for g in range(4):
            cnt = label_counts.get(g, 0)
            pct = (cnt / len(df_dataset)) * 100
            meaning = ["0 (Irrelevant)", "1 (Marginally Relevant)", "2 (Moderately Relevant)", "3 (Highly Relevant)"][g]
            f.write(f"| **Grade {g}** | {meaning} | {cnt:,} | {pct:.2f}% |\n")

        f.write("\n## 3. Features Included in Dataset\n\n")
        f.write("```\n")
        for col in df_dataset.columns:
            f.write(f"- {col} ({df_dataset[col].dtype})\n")
        f.write("```\n\n")

        f.write("## 4. Prohibited Sensitive Attributes (Verified Excluded)\n\n")
        f.write("The following attributes were verified programmatically to have **zero presence** in the ranking dataset:\n\n")
        for p in sorted(PROHIBITED_SENSITIVE_COLUMNS):
            f.write(f"- `{p}`\n")

        f.write("\n\n> [!NOTE]\n")
        f.write("> **Weak Supervision Disclosure:** All labels in this dataset are pseudo-labels generated by the priority waterfall rule teacher. They represent a distillation baseline, not human ground truth.\n")

    logger.info(f"Generated report at {OUTPUT_REPORT}")
    logger.info("=== DATASET GENERATION COMPLETE ===")


if __name__ == "__main__":
    main()
