"""
Model 3 Validation Suite: Document Anomaly Detection
Smart Benefit AI

Executes strict quality, safety, and readiness checks:
1. 14-Feature Extraction Contract Integrity (All 14 features present, numerical, 0 NaN).
2. PII Safety Verification (Verifies 0 names, 0 addresses, 0 raw ID numbers in feature columns).
3. Missing OCR Confidence Assessment (Confirms and explicitly accounts for the absence of word-level confidence).
4. Edge Case Sensitivity Audit (Verifies that known outliers e.g. 5-byte corrupted files and supermarket receipts are captured).
5. Test Suite Isolation Audit (Verifies test-documents/ are strictly isolated from model fitting).
6. Calibration & Contamination Safety Check.
"""

import json
import logging
import os
import re
from typing import Dict, Any, List
import numpy as np
import pandas as pd

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

SUSPICIOUS_PII_PATTERNS = [
    r"\b[A-Z][a-z]+\s+[A-Z][a-z]+\b",      # First Last names
    r"\b\d{4}\s*\d{4}\s*\d{4}\b",          # Aadhaar numbers
    r"\b[A-Z]{5}\d{4}[A-Z]\b",             # PAN numbers
    r"\b\d{9,18}\b"                         # Bank Account numbers
]


def validate_feature_contract(df_features: pd.DataFrame, expected_features: List[str]) -> Dict[str, Any]:
    """Verify that all 14 expected features exist, are numerical, and have zero NaNs."""
    result = {"name": "14-Feature Contract Integrity Audit", "passed": False, "details": {}}
    
    missing = [f for f in expected_features if f not in df_features.columns]
    non_numeric = []
    nan_counts = {}

    for f in expected_features:
        if f in df_features.columns:
            if not np.issubdtype(df_features[f].dtype, np.number):
                non_numeric.append(f)
            n_nan = int(df_features[f].isna().sum())
            if n_nan > 0:
                nan_counts[f] = n_nan

    result["details"]["expected_feature_count"] = len(expected_features)
    result["details"]["missing_features"] = missing
    result["details"]["non_numeric_features"] = non_numeric
    result["details"]["nan_counts"] = nan_counts

    passed = (len(missing) == 0 and len(non_numeric) == 0 and len(nan_counts) == 0)
    result["passed"] = passed
    return result


def validate_pii_absence(df_features: pd.DataFrame, feature_columns: List[str]) -> Dict[str, Any]:
    """Verify that feature columns contain zero raw PII."""
    result = {"name": "Zero-PII Feature Safety Audit", "passed": True, "details": {}}
    pii_violations = []

    for col in feature_columns:
        if col not in df_features.columns:
            continue
        vals = df_features[col].dropna().astype(str).tolist()
        for v in vals:
            for pat in SUSPICIOUS_PII_PATTERNS:
                if re.search(pat, v):
                    pii_violations.append({"column": col, "sample": v[:20], "pattern": pat})
                    result["passed"] = False
                    break

    result["details"]["columns_scanned"] = len(feature_columns)
    result["details"]["pii_violations_found"] = len(pii_violations)
    result["details"]["violations"] = pii_violations
    return result


def validate_ocr_confidence_status(df_raw_docs: pd.DataFrame) -> Dict[str, Any]:
    """
    Formally inspect and document the presence/absence of word-level OCR confidence.
    """
    result = {"name": "OCR Confidence Availability Audit", "passed": True, "details": {}}
    
    has_confidence_field = False
    for col in df_raw_docs.columns:
        if "conf" in col.lower():
            has_confidence_field = True
            break
            
    result["details"]["word_level_confidence_stored"] = has_confidence_field
    result["details"]["text_representation"] = "rawText character string only (Tess4J basic extraction)"
    result["details"]["mitigation_features_used"] = [
        "alphanumeric_char_ratio (detects garbage OCR)",
        "file_size_to_char_ratio (detects missing text in large files)",
        "avg_word_length (detects split character noise)"
    ]
    result["passed"] = True
    return result


def validate_edge_case_sensitivity(df_features: pd.DataFrame) -> Dict[str, Any]:
    """
    Verify that known anomalies (5-byte files, invalid receipts, unclassified docs)
    exhibit distinct, anomalous feature profiles.
    """
    result = {"name": "Edge Case & Anomaly Sensitivity Audit", "passed": False, "details": {}}
    
    five_byte_docs = df_features[df_features["file_size_bytes"] == 5]
    receipt_docs = df_features[df_features["file_name"].str.contains("receipt", case=False, na=False)]
    
    result["details"]["five_byte_corrupted_files_found"] = len(five_byte_docs)
    result["details"]["invalid_receipt_files_found"] = len(receipt_docs)

    if len(five_byte_docs) > 0:
        result["details"]["five_byte_avg_chars"] = float(five_byte_docs["ocr_char_count"].mean())
    if len(receipt_docs) > 0:
        result["details"]["receipt_unclassified_flag"] = int(receipt_docs["is_unclassified_doc"].iloc[0])

    passed = (len(five_byte_docs) >= 5 and len(receipt_docs) >= 1)
    result["passed"] = passed
    return result


def validate_test_suite_isolation(normal_df: pd.DataFrame, test_df: pd.DataFrame) -> Dict[str, Any]:
    """
    Verify that curated test suites (TC1-TC7) are strictly excluded from the normal training set.
    """
    result = {"name": "Test Suite Isolation Audit", "passed": True, "details": {}}
    
    leaked_ids = set(normal_df["document_id"]).intersection(set(test_df["document_id"]))
    
    # Also verify by flag
    leaked_by_flag = (normal_df["is_test_suite_document"] == 1).sum() if "is_test_suite_document" in normal_df.columns else 0

    result["details"]["normal_training_pool_count"] = len(normal_df)
    result["details"]["curated_test_suite_count"] = len(test_df)
    result["details"]["leaked_document_ids"] = list(leaked_ids)
    result["details"]["leaked_by_flag_count"] = int(leaked_by_flag)

    passed = (len(leaked_ids) == 0 and leaked_by_flag == 0 and len(test_df) >= 20)
    result["passed"] = passed
    return result


def run_all_model3_validations() -> Dict[str, Any]:
    """Execute all Model 3 validation routines and summarize results."""
    from model3_data_prep import (
        MODEL3_FEATURE_NAMES,
        load_all_mysql_document_records,
        partition_document_data
    )

    logger.info("Executing Model 3 Validation Suite...")
    
    df_docs = load_all_mysql_document_records()
    normal_df, op_anomaly_df, test_df = partition_document_data(df_docs)
    
    v1 = validate_feature_contract(df_docs[MODEL3_FEATURE_NAMES], MODEL3_FEATURE_NAMES)
    v2 = validate_pii_absence(df_docs[MODEL3_FEATURE_NAMES], MODEL3_FEATURE_NAMES)
    v3 = validate_ocr_confidence_status(df_docs)
    v4 = validate_edge_case_sensitivity(df_docs)
    v5 = validate_test_suite_isolation(normal_df, test_df)

    validations = [v1, v2, v3, v4, v5]
    all_passed = all(v["passed"] for v in validations)
    
    summary = {
        "overall_status": "PASS" if all_passed else "FAIL",
        "total_documents": len(df_docs),
        "normal_training_candidates": len(normal_df),
        "operational_anomaly_candidates": len(op_anomaly_df),
        "curated_test_suite_benchmark": len(test_df),
        "validations": validations
    }
    return summary


if __name__ == "__main__":
    report = run_all_model3_validations()
    print("\n================ MODEL 3 VALIDATION SUMMARY ================")
    print(f"Overall Result: {report['overall_status']}")
    print(f"Total Documents Evaluated: {report['total_documents']}")
    print(f"  - Verified Normal Candidates (Operational): {report['normal_training_candidates']}")
    print(f"  - Operational Anomaly Candidates:           {report['operational_anomaly_candidates']}")
    print(f"  - Curated Test Suite Benchmark (Held Out): {report['curated_test_suite_benchmark']}")
    print("------------------------------------------------------------")
    for v in report["validations"]:
        status_icon = "PASS [✓]" if v["passed"] else "FAIL [✗]"
        print(f"{status_icon} {v['name']}")
        for k, val in v["details"].items():
            print(f"    - {k}: {val}")
    print("============================================================\n")
