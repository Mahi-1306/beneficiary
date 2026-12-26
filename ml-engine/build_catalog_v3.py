"""
Build Smart Benefit AI Catalog V3 (ml-engine/data/v3/) safely without modifying Benchmark V2 artifacts.

Rules:
- Never modifies ml-engine/data/schemes_cache.csv or ml-engine/data/scheme_embeddings.npy (V2 checksums preserved).
- Preserves exact V2 normalized embeddings for matching existing IDs 1..4703.
- Encodes new V3 scheme rows offline using locally cached all-MiniLM-L6-v2 and L2-normalizes cleanly.
- Verifies 1-to-1 scheme_id alignment, shape (N, 384), finite unit norms, and generates catalog_v3_manifest.json.
"""

from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import sys

os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
os.environ["USE_TF"] = "0"
os.environ["TRANSFORMERS_NO_TF"] = "1"

import mysql.connector
import numpy as np
import pandas as pd
from sentence_transformers import SentenceTransformer

ML_ENGINE_DIR = Path(__file__).resolve().parent
DATA_DIR = ML_ENGINE_DIR / "data"
V2_CACHE_PATH = DATA_DIR / "schemes_cache.csv"
V2_EMB_PATH = DATA_DIR / "scheme_embeddings.npy"
V3_DIR = DATA_DIR / "v3"
V3_CACHE_PATH = V3_DIR / "schemes_cache_v3.csv"
V3_EMB_PATH = V3_DIR / "scheme_embeddings_v3.npy"
V3_MANIFEST_PATH = V3_DIR / "catalog_v3_manifest.json"

DB_CONFIG = {
    "host": "localhost",
    "user": "root",
    "password": "root",
    "database": "beneficiary_system_v2",
    "port": 3306,
}


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def parse_caste(val) -> tuple[str, str]:
    if not val or str(val).strip() in ("", "[]", "null", "None"):
        return "UNKNOWN", "[]"
    try:
        parsed = json.loads(val)
        if isinstance(parsed, list) and parsed:
            return "RESTRICTED", json.dumps([str(x).strip().upper() for x in parsed])
        return "UNKNOWN", "[]"
    except Exception:
        cleaned = [x.strip().upper() for x in str(val).split(",") if x.strip()]
        return ("RESTRICTED", json.dumps(cleaned)) if cleaned else ("UNKNOWN", "[]")


def build_combined_text(r: pd.Series) -> str:
    parts = [
        f"Scheme Name: {r['scheme_name']}",
        f"Category: {r['scheme_category']}",
        f"State: {r['scheme_state']} ({r['scheme_level']})",
        f"Role: {r['scheme_beneficiary_role']}",
        f"Description: {r['description']}",
        f"Benefits: {r['benefits']}",
        f"Eligibility: {r['eligibility']}",
        f"Keywords: {r['keywords']}",
    ]
    return "\n".join(parts)


def main() -> None:
    V3_DIR.mkdir(parents=True, exist_ok=True)
    v2_df = pd.read_csv(V2_CACHE_PATH)
    v2_emb = np.load(V2_EMB_PATH).astype(np.float32)
    v2_idx_by_id = {int(sid): idx for idx, sid in enumerate(v2_df["scheme_id"].tolist())}

    conn = mysql.connector.connect(**DB_CONFIG)
    try:
        query = """
        SELECT
            id AS scheme_id,
            scheme_name,
            category AS scheme_category,
            state AS scheme_state,
            level AS scheme_level,
            beneficiary_type AS scheme_beneficiary_role,
            income_max AS scheme_income_cap,
            age_min AS scheme_age_min,
            age_max AS scheme_age_max,
            caste_criteria,
            gender_criteria,
            bpl_required,
            disability_required,
            documents_required,
            description,
            benefits,
            eligibility,
            keywords,
            active,
            verified,
            status,
            availability_status,
            verification_date,
            verification_source
        FROM government_schemes
        ORDER BY id ASC
        """
        df = pd.read_sql(query, conn)
    finally:
        conn.close()

    df["scheme_name"] = df["scheme_name"].fillna("").astype(str).str.strip()
    df["scheme_category"] = df["scheme_category"].fillna("General Welfare").astype(str).str.strip()
    df["scheme_state"] = df["scheme_state"].fillna("All India").astype(str).str.strip()
    df["scheme_level"] = df["scheme_level"].fillna("State").astype(str).str.strip()
    df["scheme_beneficiary_role"] = df["scheme_beneficiary_role"].fillna("Individual").astype(str).str.strip()
    df["income_cap_status"] = df["scheme_income_cap"].apply(lambda x: "RESTRICTED" if pd.notnull(x) and float(x) >= 0 else "UNKNOWN")
    df["scheme_income_cap"] = df["scheme_income_cap"].fillna(-1.0).astype(float)
    df["age_min_status"] = df["scheme_age_min"].apply(lambda x: "RESTRICTED" if pd.notnull(x) and float(x) >= 0 else "UNKNOWN")
    df["scheme_age_min"] = df["scheme_age_min"].fillna(-1.0).astype(float)
    df["age_max_status"] = df["scheme_age_max"].apply(lambda x: "RESTRICTED" if pd.notnull(x) and float(x) >= 0 else "UNKNOWN")
    df["scheme_age_max"] = df["scheme_age_max"].fillna(-1.0).astype(float)
    caste_parsed = df["caste_criteria"].apply(parse_caste)
    df["caste_status"] = [c[0] for c in caste_parsed]
    df["parsed_caste_list"] = [c[1] for c in caste_parsed]
    df["docs_status"] = df["documents_required"].apply(lambda x: "SPECIFIED" if pd.notnull(x) and str(x).strip() else "UNKNOWN")
    for txt_col in ("description", "benefits", "eligibility", "keywords", "documents_required", "status", "availability_status", "verification_source"):
        df[txt_col] = df[txt_col].fillna("").astype(str)
    df["verification_date"] = df["verification_date"].fillna("").astype(str)
    df["active"] = df["active"].apply(lambda x: bool(int.from_bytes(x, "big") if isinstance(x, (bytes, bytearray)) else x))
    df["verified"] = df["verified"].apply(lambda x: bool(int.from_bytes(x, "big") if isinstance(x, (bytes, bytearray)) else x))
    df["combined_text"] = df.apply(build_combined_text, axis=1)

    new_ids: list[int] = []
    vectors = np.zeros((len(df), 384), dtype=np.float32)
    rows_to_encode: list[tuple[int, str]] = []
    for i, row in df.iterrows():
        sid = int(row["scheme_id"])
        if sid in v2_idx_by_id:
            vectors[i] = v2_emb[v2_idx_by_id[sid]]
        else:
            new_ids.append(sid)
            rows_to_encode.append((i, row["combined_text"]))

    if rows_to_encode:
        model = SentenceTransformer("all-MiniLM-L6-v2", device="cpu", local_files_only=True)
        texts = [t for _, t in rows_to_encode]
        encoded = model.encode(texts, batch_size=16, convert_to_numpy=True).astype(np.float32)
        norms = np.linalg.norm(encoded, axis=1, keepdims=True)
        norms[norms == 0] = 1e-10
        encoded = encoded / norms
        for idx_in_batch, (row_idx, _) in enumerate(rows_to_encode):
            vectors[row_idx] = encoded[idx_in_batch]

    # Alignment and vector integrity checks
    assert len(df) == vectors.shape[0], "Row count vs embedding row mismatch"
    assert vectors.shape[1] == 384, "Unexpected embedding dimension"
    assert df["scheme_id"].is_unique, "Duplicate scheme_id in V3 catalog"
    assert np.isfinite(vectors).all(), "Non-finite embedding values"
    row_norms = np.linalg.norm(vectors, axis=1)
    assert np.all((row_norms > 0.99) & (row_norms < 1.01)), "Embedding unit-norm check failed"

    df.to_csv(V3_CACHE_PATH, index=False, encoding="utf-8")
    np.save(V3_EMB_PATH, vectors)

    manifest = {
        "catalog_version": "catalog_v3.0.0",
        "baseline_v2_preserved": True,
        "generated_at_utc": datetime.now(timezone.utc).isoformat(),
        "total_records": int(len(df)),
        "active_records": int(df["active"].sum()),
        "discontinued_records": int((df["status"].str.upper() == "DISCONTINUED").sum()),
        "verified_records": int(df["verified"].sum()),
        "new_scheme_ids_encoded": new_ids,
        "embedding_shape": list(vectors.shape),
        "v2_checksums_untouched": {
            "schemes_cache.csv": sha256_file(V2_CACHE_PATH),
            "scheme_embeddings.npy": sha256_file(V2_EMB_PATH),
        },
        "v3_checksums": {
            "schemes_cache_v3.csv": sha256_file(V3_CACHE_PATH),
            "scheme_embeddings_v3.npy": sha256_file(V3_EMB_PATH),
        },
        "rollback_instructions": "Set CATALOG_VERSION=v2 (or unset/run rollback_v3_to_v2.sql) to revert cleanly without affecting Benchmark V2.",
    }
    V3_MANIFEST_PATH.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(json.dumps(manifest, indent=2))


if __name__ == "__main__":
    main()
