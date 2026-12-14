"""
Database connection and government scheme extraction module.
Connects to MySQL beneficiary_system_v2 and parses the 3-state criterion model.
"""

import json
import logging
from typing import Optional
import mysql.connector
import pandas as pd

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

DB_CONFIG = {
    "host": "localhost",
    "user": "root",
    "password": "root",
    "database": "beneficiary_system_v2",
    "port": 3306,
}


def get_db_connection():
    """Create and return a MySQL connection."""
    return mysql.connector.connect(**DB_CONFIG)


def parse_caste_criteria(caste_str: Optional[str]) -> tuple[str, list[str]]:
    """
    Parse caste_criteria column into (caste_status, parsed_list).
    Returns RESTRICTED if non-empty list, else UNKNOWN.
    """
    if not caste_str or caste_str.strip() in ("", "[]", "null", "None"):
        return "UNKNOWN", []
    try:
        parsed = json.loads(caste_str)
        if isinstance(parsed, list) and len(parsed) > 0:
            return "RESTRICTED", [str(x).strip().upper() for x in parsed]
        return "UNKNOWN", []
    except Exception:
        # If it's a plain string like "SC" or "OBC"
        cleaned = [x.strip().upper() for x in caste_str.split(",") if x.strip()]
        return ("RESTRICTED", cleaned) if cleaned else ("UNKNOWN", [])


def fetch_all_schemes(use_cache: bool = True, cache_path: str = "data/schemes_cache.csv") -> pd.DataFrame:
    """
    Fetch all schemes from MySQL government_schemes table.
    Classifies 3-state missingness for income, age_min, age_max, and caste.
    """
    import os
    if use_cache and os.path.exists(cache_path):
        logger.info(f"Loading cached schemes from {cache_path}")
        return pd.read_csv(cache_path)

    logger.info("Connecting to MySQL to fetch government_schemes...")
    conn = get_db_connection()
    query = """
    SELECT 
        id as scheme_id,
        scheme_name,
        category as scheme_category,
        state as scheme_state,
        level as scheme_level,
        beneficiary_type as scheme_beneficiary_role,
        income_max as scheme_income_cap,
        age_min as scheme_age_min,
        age_max as scheme_age_max,
        caste_criteria,
        gender_criteria,
        bpl_required,
        disability_required,
        documents_required,
        description,
        benefits,
        eligibility,
        keywords
    FROM government_schemes;
    """
    df = pd.read_sql(query, conn)
    conn.close()
    logger.info(f"Fetched {len(df)} schemes from MySQL.")

    # 1. Clean strings
    df["scheme_name"] = df["scheme_name"].fillna("").astype(str).str.strip()
    df["scheme_category"] = df["scheme_category"].fillna("General Welfare").astype(str).str.strip()
    df["scheme_state"] = df["scheme_state"].fillna("All India").astype(str).str.strip()
    df["scheme_level"] = df["scheme_level"].fillna("State").astype(str).str.strip()
    df["scheme_beneficiary_role"] = df["scheme_beneficiary_role"].fillna("Individual").astype(str).str.strip()

    # 2. Three-state Income Cap Status
    # RESTRICTED if income_max IS NOT NULL; UNKNOWN if NULL (unparsed in text)
    df["income_cap_status"] = df["scheme_income_cap"].apply(
        lambda x: "RESTRICTED" if pd.notnull(x) and x >= 0 else "UNKNOWN"
    )
    df["scheme_income_cap"] = df["scheme_income_cap"].fillna(-1.0).astype(float)

    # 3. Three-state Age Min and Age Max Status (Decoupled)
    df["age_min_status"] = df["scheme_age_min"].apply(
        lambda x: "RESTRICTED" if pd.notnull(x) and x >= 0 else "UNKNOWN"
    )
    df["scheme_age_min"] = df["scheme_age_min"].fillna(-1).astype(int)

    df["age_max_status"] = df["scheme_age_max"].apply(
        lambda x: "RESTRICTED" if pd.notnull(x) and x >= 0 else "UNKNOWN"
    )
    df["scheme_age_max"] = df["scheme_age_max"].fillna(-1).astype(int)

    # 4. Caste Status (for statutory audit, not ranking feature)
    caste_parsed = df["caste_criteria"].apply(parse_caste_criteria)
    df["caste_status"] = caste_parsed.apply(lambda x: x[0])
    df["parsed_caste_list"] = caste_parsed.apply(lambda x: ",".join(x[1]))

    # 5. Documents Required Status
    df["documents_required"] = df["documents_required"].fillna("").astype(str)
    df["docs_status"] = df["documents_required"].apply(
        lambda x: "RESTRICTED" if len(x.strip()) > 5 else "UNKNOWN"
    )

    # Combine text for semantic embedding
    df["combined_text"] = (
        df["scheme_name"] + " " +
        df["scheme_category"] + " " +
        df["description"].fillna("").astype(str) + " " +
        df["benefits"].fillna("").astype(str) + " " +
        df["keywords"].fillna("").astype(str)
    ).str.replace(r"\s+", " ", regex=True).str.strip()

    if use_cache:
        os.makedirs(os.path.dirname(cache_path), exist_ok=True)
        df.to_csv(cache_path, index=False)
        logger.info(f"Cached {len(df)} schemes to {cache_path}")

    return df


if __name__ == "__main__":
    schemes = fetch_all_schemes(use_cache=False)
    print("Scheme catalog sample:")
    print(schemes[["scheme_id", "scheme_name", "scheme_state", "income_cap_status", "age_min_status", "age_max_status"]].head(10))
