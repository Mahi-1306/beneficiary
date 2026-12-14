"""
Validation script for Phase 1 Candidate Retrieval.
Computes comprehensive statistical distributions, verifies assertions,
and outputs data for PHASE1_RETRIEVAL_VALIDATION.md.
"""

import os
import json
import pandas as pd
import numpy as np

UNLABELED_PATH = "remediation/data/benchmark_candidate_pairs_unlabeled.csv"
PROVENANCE_PATH = "remediation/data/benchmark_candidate_pairs_provenance.csv"
SCENARIOS_PATH = "remediation/data/benchmark_scenarios.csv"
SCHEMES_CACHE_PATH = "ml-engine/data/schemes_cache.csv"


def validate_all():
    print("=" * 80)
    print("PHASE 1 CANDIDATE RETRIEVAL INDEPENDENT VALIDATION AUDIT")
    print("=" * 80)

    # Load datasets
    unlabeled_df = pd.read_csv(UNLABELED_PATH)
    prov_df = pd.read_csv(PROVENANCE_PATH)
    scenarios_df = pd.read_csv(SCENARIOS_PATH)
    catalog_df = pd.read_csv(SCHEMES_CACHE_PATH)

    print(f"\n1. DATASET SHAPES & ROW INTEGRITY:")
    print(f"  - Scenarios: {len(scenarios_df)} rows (Expected: 25)")
    print(f"  - Unlabeled Pairs: {len(unlabeled_df)} rows (Expected: 500)")
    print(f"  - Provenance Records: {len(prov_df)} rows (Expected: 500)")
    print(f"  - Catalog Schemes: {len(catalog_df)} rows (Expected: 4703)")

    assert len(scenarios_df) == 25, "Scenarios count mismatch"
    assert len(unlabeled_df) == 500, "Unlabeled pairs count mismatch"
    assert len(prov_df) == 500, "Provenance count mismatch"

    # Per-scenario candidate completeness
    print(f"\n2. CANDIDATE POOL COMPLETENESS PER SCENARIO:")
    counts_per_scen = unlabeled_df.groupby("scenario_id").size()
    missing_slots = sum(20 - c for c in counts_per_scen)
    print(f"  - Min candidates per query: {counts_per_scen.min()}")
    print(f"  - Max candidates per query: {counts_per_scen.max()}")
    print(f"  - Total missing candidate slots across all 25 queries: {missing_slots}")
    assert missing_slots == 0, f"Found {missing_slots} missing candidate slots!"

    # Intra-query deduplication
    print(f"\n3. DEDUPLICATION AUDIT:")
    dup_counts = unlabeled_df.groupby("scenario_id")["scheme_id"].apply(lambda s: s.duplicated().sum()).sum()
    print(f"  - Intra-scenario duplicate schemes: {dup_counts}")
    assert dup_counts == 0, f"Found {dup_counts} duplicate schemes within scenarios!"

    # Catalog scheme_id integrity
    print(f"\n4. SCHEME ID INTEGRITY:")
    catalog_ids = set(catalog_df["scheme_id"].astype(int))
    sampled_ids = set(unlabeled_df["scheme_id"].astype(int))
    invalid_ids = sampled_ids - catalog_ids
    print(f"  - Total unique schemes sampled: {len(sampled_ids)}")
    print(f"  - Invalid / Hallucinated scheme IDs: {len(invalid_ids)}")
    assert len(invalid_ids) == 0, f"Found invalid scheme IDs: {invalid_ids}"

    # Strict Double-Blind Sanitization Audit on Unlabeled CSV
    print(f"\n5. DOUBLE-BLIND SANITIZATION AUDIT (UNLABELED EXPORT):")
    unlabeled_cols = unlabeled_df.columns.tolist()
    print(f"  - Unlabeled columns: {unlabeled_cols}")
    prohibited_keywords = ["similarity", "score", "label", "grade", "prediction", "relevance", "prob"]
    leaked_cols = [c for c in unlabeled_cols if any(k in c.lower() for k in prohibited_keywords)]
    print(f"  - Prohibited / Leaked columns in blind annotation export: {leaked_cols}")
    assert len(leaked_cols) == 0, f"Leaked columns detected: {leaked_cols}"

    # Candidate Source Breakdown
    print(f"\n6. CANDIDATE SOURCE DISTRIBUTION:")
    source_dist = prov_df["candidate_source"].value_counts()
    for src, count in source_dist.items():
        pct = (count / len(prov_df)) * 100
        print(f"  - {src:30s}: {count:3d} pairs ({pct:5.1f}%) [Avg per query: {count/25:.1f}]")

    # State & Central Government Breakdown
    print(f"\n7. JURISDICTION & GOVERNANCE DISTRIBUTION:")
    central_count = prov_df["is_central_scheme"].sum()
    state_count = len(prov_df) - central_count
    applicable_count = prov_df["is_state_applicable"].sum()
    out_of_state_count = len(prov_df) - applicable_count
    print(f"  - Central Government ('All India'): {central_count} ({central_count/5:.1f}%)")
    print(f"  - State-Specific Schemes: {state_count} ({state_count/5:.1f}%)")
    print(f"  - Legally Applicable (In-State or Central): {applicable_count} ({applicable_count/5:.1f}%)")
    print(f"  - Out-of-State Schemes (Jurisdiction Tests): {out_of_state_count} ({out_of_state_count/5:.1f}%)")

    # Welfare Sector Distribution across 25 Queries
    print(f"\n8. WELFARE SECTOR REPRESENTATION (SCENARIOS):")
    sec_dist = scenarios_df["sector"].value_counts()
    for sec, count in sec_dist.items():
        print(f"  - {sec:40s}: {count} queries ({count*20} candidate pairs)")

    # Geographic Coverage across 25 Queries
    print(f"\n9. GEOGRAPHIC REPRESENTATION (SCENARIOS):")
    state_dist = scenarios_df["citizen_state"].value_counts()
    print(f"  - Unique states represented: {len(state_dist)}")
    for st, count in state_dist.items():
        print(f"    * {st:20s}: {count} queries")

    # Semantic Similarity Distribution by Candidate Source
    print(f"\n10. SEMANTIC SIMILARITY DISTRIBUTION BY SOURCE:")
    sim_stats = prov_df.groupby("candidate_source")["semantic_similarity"].agg(
        ["count", "mean", "std", "min", "median", "max"]
    )
    print(sim_stats.to_string())

    print("\n" + "=" * 80)
    print("ALL INTEGRITY CHECKS PASSED PERFECTLY (100% COMPLIANT).")
    print("=" * 80)


if __name__ == "__main__":
    validate_all()
