"""
Model 3: Document Anomaly Detection - Data Preparation & Configuration Module
Smart Benefit AI

Responsibilities:
1. Define a standardized, consistent 14-feature extraction contract.
2. Guarantee ZERO raw PII is stored or fed into the ML model (only structural, density, and validity metrics).
3. Query and inspect all 93 MySQL document records.
4. Partition records into:
   - Verified Normal Training Candidates: Operational non-test records with clean extractions and valid patterns.
   - Curated Test Suite Benchmark (TC1-TC7): Strictly held out for independent validation and edge-case testing (NEVER used for model fitting).
   - Operational Anomaly Candidates: 5-byte dummy files, OCR failures, and unclassified uploads.
5. Document missing OCR confidence information (persisted as rawText only; word-level confidence is absent).
6. Define Isolation Forest hyperparameters and threshold calibration strategy.
"""

import json
import logging
import os
import re
from typing import Dict, Any, List, Tuple, Optional, Set
import numpy as np
import pandas as pd

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

RANDOM_SEED = 42

# 14-Feature Extraction Contract (Zero PII, purely structural and statistical)
MODEL3_FEATURE_NAMES = [
    "ocr_char_count",              # Total characters in raw OCR text
    "ocr_word_count",              # Total whitespace-separated words
    "alphanumeric_char_ratio",     # Ratio of [a-zA-Z0-9] to total characters
    "ocr_line_count",              # Total non-empty text lines
    "avg_word_length",             # Mean character length per word
    "file_size_bytes",             # Raw file size in bytes
    "file_size_to_char_ratio",     # Ratio of file size to character count (detects junk/scenery images)
    "missing_expected_field_count",# Count of missing core fields expected for document type
    "aadhaar_pattern_valid",       # 1 if 12-digit Aadhaar pattern valid (or N/A), 0 if invalid
    "pan_pattern_valid",           # 1 if [A-Z]{5}[0-9]{4}[A-Z] valid (or N/A), 0 if invalid
    "ifsc_pattern_valid",          # 1 if IFSC code valid (or N/A), 0 if invalid
    "income_numerical_plausible",  # 1 if 0 <= income <= 10,000,000, 0 if negative or absurd
    "age_numerical_plausible",     # 1 if 0 <= age <= 115, 0 if negative or absurd
    "is_unclassified_doc"          # 1 if classification is UNKNOWN, 0 otherwise
]

EXPECTED_FIELDS_BY_DOC = {
    "AADHAAR": ["fullName", "aadhaarNumber", "dateOfBirth", "gender"],
    "INCOME_CERTIFICATE": ["annualIncome"],
    "CASTE_CERTIFICATE": ["category"],
    "STUDENT_CERTIFICATE": ["student"],
    "MARKSHEET_12TH": ["student"],
    "PREVIOUS_YEAR_MARKSHEET": ["student"],
    "PAN": ["panNumber"],
    "BANK_PASSBOOK": ["accountNumber", "ifscCode"],
    "RESIDENCE_CERTIFICATE": ["state"],
    "FARMER_LAND_RECORD": ["farmer"]
}

AADHAAR_REGEX = re.compile(r"(?<!\d)((?:\d{4}[\s-]?){2}\d{4})(?!\d)")
PAN_REGEX = re.compile(r"\b([A-Z]{5}\d{4}[A-Z])\b")
IFSC_REGEX = re.compile(r"\b([A-Z]{4}0[A-Z0-9]{6})\b")


def get_curated_test_suite_filenames() -> Set[str]:
    """Dynamically scan test-documents/ directory to collect all curated test filenames."""
    test_files = set()
    test_dir = "test-documents"
    if os.path.exists(test_dir):
        for root, _, files in os.walk(test_dir):
            for f in files:
                if not f.endswith(".md"):
                    test_files.add(f.strip())
    # Add known explicit test document basenames for safety
    test_files.update([
        "supermarket_receipt_invalid.pdf",
        "1_aadhaar_mahitha.pdf",
        "2_student_cert_ananya.pdf",
        "3_caste_cert_GENERAL_FAIL.pdf",
        "3_caste_cert_SC_PASS.pdf",
        "1_aadhaar.pdf",
        "2_income_certificate.pdf",
        "3_student_certificate.pdf",
        "1_farmer_aadhaar.pdf",
        "2_land_record_patta.pdf",
        "3_bank_passbook.pdf",
        "2_high_income_certificate.pdf",
        "1_aadhaar_only.pdf",
        "4_bank_passbook.pdf",
        "Tamil Nadu Family Income Certificate.png",
        "Tamil Nadu Higher Secondary Mark Sheet.png"
    ])
    return test_files


def extract_document_anomaly_features(
    file_size: int,
    raw_text: Optional[str],
    classification: Optional[str],
    beneficiary_data: Optional[Dict[str, Any]],
    conflicts: Optional[List[Dict[str, Any]]] = None
) -> Dict[str, float]:
    """
    Extract the standardized 14-feature vector from document metadata and extractions.
    Guarantees that NO names, addresses, or identification numbers are returned.
    """
    text = raw_text or ""
    cls = (classification or "UNKNOWN").upper().strip()
    ben = beneficiary_data or {}
    
    char_count = len(text)
    words = text.split()
    word_count = len(words)
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    line_count = len(lines)
    
    alphanumeric_chars = sum(1 for c in text if c.isalnum())
    alphanumeric_ratio = (alphanumeric_chars / max(char_count, 1)) if char_count > 0 else 0.0
    
    word_chars = sum(len(w) for w in words)
    avg_word_length = (word_chars / max(word_count, 1)) if word_count > 0 else 0.0
    
    file_size_safe = max(int(file_size or 0), 0)
    file_size_to_char_ratio = file_size_safe / max(char_count, 1)
    
    # Missing expected fields check
    expected = EXPECTED_FIELDS_BY_DOC.get(cls, [])
    missing_count = sum(1 for f in expected if ben.get(f) is None or str(ben.get(f)).strip() == "")
    
    # Pattern validations
    aadhaar_valid = 1
    if cls == "AADHAAR":
        val = ben.get("aadhaarNumber")
        aadhaar_valid = 1 if (val and AADHAAR_REGEX.search(str(val))) else 0
        
    pan_valid = 1
    if cls == "PAN":
        val = ben.get("panNumber")
        pan_valid = 1 if (val and PAN_REGEX.search(str(val))) else 0
        
    ifsc_valid = 1
    if cls == "BANK_PASSBOOK":
        val = ben.get("ifscCode")
        ifsc_valid = 1 if (val and IFSC_REGEX.search(str(val))) else 0
        
    # Numerical plausibility
    income_plausible = 1
    income_val = ben.get("annualIncome")
    if income_val is not None:
        try:
            inc = float(income_val)
            if inc < 0 or inc > 10000000.0:
                income_plausible = 0
        except (ValueError, TypeError):
            income_plausible = 0
            
    age_plausible = 1
    dob_val = ben.get("dateOfBirth")
    if dob_val is not None:
        year_match = re.search(r"\b(19\d{2}|20\d{2})\b", str(dob_val))
        if year_match:
            birth_year = int(year_match.group(1))
            current_year = 2026
            age = current_year - birth_year
            if age < 0 or age > 115:
                age_plausible = 0
                
    is_unclassified = 1 if cls in ("UNKNOWN", "", "NONE") else 0

    return {
        "ocr_char_count": float(char_count),
        "ocr_word_count": float(word_count),
        "alphanumeric_char_ratio": round(float(alphanumeric_ratio), 4),
        "ocr_line_count": float(line_count),
        "avg_word_length": round(float(avg_word_length), 2),
        "file_size_bytes": float(file_size_safe),
        "file_size_to_char_ratio": round(float(file_size_to_char_ratio), 2),
        "missing_expected_field_count": float(missing_count),
        "aadhaar_pattern_valid": float(aadhaar_valid),
        "pan_pattern_valid": float(pan_valid),
        "ifsc_pattern_valid": float(ifsc_valid),
        "income_numerical_plausible": float(income_plausible),
        "age_numerical_plausible": float(age_plausible),
        "is_unclassified_doc": float(is_unclassified)
    }


def load_all_mysql_document_records() -> pd.DataFrame:
    """Load all 93 document records from MySQL and construct the feature dataset."""
    import sys
    sys.path.append("ml-engine")
    from src.db import get_db_connection

    test_filenames = get_curated_test_suite_filenames()

    conn = get_db_connection()
    cursor = conn.cursor()
    cursor.execute("""
        SELECT id, workflow_id, file_name, file_size, file_type, status, 
               processed_documents_json, beneficiary_json, upload_time
        FROM documents
        ORDER BY id ASC
    """)
    rows = cursor.fetchall()
    conn.close()

    records = []
    for r in rows:
        doc_id, w_id, fname, fsize, ftype, status, proc_json, ben_json, utime = r
        proc = json.loads(proc_json) if proc_json else {}
        ben = json.loads(ben_json) if ben_json else {}
        raw_text = proc.get("rawText", "")
        
        # Determine classification
        cls = ben.get("availableDocuments")
        if not cls or cls == "UNKNOWN":
            fn_lower = fname.lower()
            if "aadhaar" in fn_lower: cls = "AADHAAR"
            elif "income" in fn_lower: cls = "INCOME_CERTIFICATE"
            elif "student" in fn_lower or "bonafide" in fn_lower: cls = "STUDENT_CERTIFICATE"
            elif "caste" in fn_lower: cls = "CASTE_CERTIFICATE"
            elif "passbook" in fn_lower: cls = "BANK_PASSBOOK"
            elif "pan" in fn_lower: cls = "PAN"
            elif "patta" in fn_lower or "land" in fn_lower: cls = "FARMER_LAND_RECORD"
            elif "receipt" in fn_lower or "random" in fn_lower: cls = "UNKNOWN"
            else: cls = "UNKNOWN"

        features = extract_document_anomaly_features(
            file_size=fsize,
            raw_text=raw_text,
            classification=cls,
            beneficiary_data=ben
        )
        
        is_test_file = fname in test_filenames or fname.startswith("TC")
        
        record = {
            "document_id": doc_id,
            "workflow_id": w_id,
            "file_name": fname,
            "status": status,
            "classification": cls,
            "is_test_suite_document": int(is_test_file),
            **features
        }
        records.append(record)

    df = pd.DataFrame(records)
    logger.info(f"Loaded and extracted features for {len(df)} MySQL document records ({df['is_test_suite_document'].sum()} identified as test-suite files).")
    return df


def partition_document_data(df: pd.DataFrame) -> Tuple[pd.DataFrame, pd.DataFrame, pd.DataFrame]:
    """
    Partition records strictly into three pools:
    1. Verified Normal Training Candidates: Operational non-test records with clean extractions.
    2. Curated Test Suite Benchmark (TC1-TC7): Strictly held out for validation/testing (NEVER fitted).
    3. Operational Anomaly Candidates: 5-byte dummy files, OCR failures, and unclassified operational uploads.
    """
    test_suite_df = df[df["is_test_suite_document"] == 1].copy()
    operational_df = df[df["is_test_suite_document"] == 0].copy()
    
    # Strict normal criteria for operational records:
    is_normal = (
        (operational_df["status"] == "CLASSIFIED_AND_EXTRACTED")
        & (operational_df["ocr_char_count"] >= 40)
        & (operational_df["alphanumeric_char_ratio"] >= 0.50)
        & (operational_df["is_unclassified_doc"] == 0)
        & (operational_df["income_numerical_plausible"] == 1)
        & (operational_df["age_numerical_plausible"] == 1)
        & (operational_df["aadhaar_pattern_valid"] == 1)
        & (operational_df["file_size_bytes"] > 100) # Excludes 5-byte corrupted dummy files
    )
    
    normal_training_df = operational_df[is_normal].copy()
    operational_anomaly_df = operational_df[~is_normal].copy()
    
    logger.info(
        f"Partitioned document records:\n"
        f"  - Verified Normal Training Candidates (Operational): {len(normal_training_df)}\n"
        f"  - Operational Anomaly Candidates:                    {len(operational_anomaly_df)}\n"
        f"  - Curated Test Suite Benchmark (Held Out):          {len(test_suite_df)}"
    )
    return normal_training_df, operational_anomaly_df, test_suite_df


def get_isolation_forest_config() -> Dict[str, Any]:
    """
    Isolation Forest training and calibration specification.
    """
    return {
        "algorithm": "IsolationForest",
        "hyperparameters": {
            "n_estimators": 100,
            "max_samples": "auto",
            "contamination": 0.08,
            "random_state": RANDOM_SEED,
            "n_jobs": -1
        },
        "features": MODEL3_FEATURE_NAMES,
        "calibration_strategy": {
            "decision_metric": "decision_function",
            "default_threshold": 0.0,
            "anomaly_risk_levels": {
                "LOW_RISK": "decision_function_score > 0.05 (Clear normal document)",
                "MEDIUM_RISK": "-0.05 <= decision_function_score <= 0.05 (Borderline, optional spot check)",
                "HIGH_RISK": "decision_function_score < -0.05 (Flag for manual verification)"
            },
            "operational_routing": "Flags trigger MANUAL_REVIEW in BeneficiaryWorkflow; never automated fraud accusation."
        }
    }


if __name__ == "__main__":
    logger.info("Initializing Model 3 Document Anomaly Data Preparation...")
    df_docs = load_all_mysql_document_records()
    norm_df, anom_df, test_df = partition_document_data(df_docs)
    cfg = get_isolation_forest_config()
    
    print("\n--- Model 3 14-Feature Extraction Contract ---")
    for f in MODEL3_FEATURE_NAMES:
        print(f"  ✓ {f}")
        
    print(f"\nDocument Partitioning Results (Total {len(df_docs)} records):")
    print(f"  Verified Normal Training Candidates: {len(norm_df)}")
    print(f"  Operational Anomaly Candidates:      {len(anom_df)}")
    print(f"  Curated Test Suite Benchmark (Held): {len(test_df)}")
    print(f"\nIsolation Forest Strategy configured with contamination={cfg['hyperparameters']['contamination']}.")
