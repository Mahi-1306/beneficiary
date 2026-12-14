"""Configuration and offline runtime enforcement for the semantic retrieval service."""

import os
from pathlib import Path

# Enforce strict offline mode before any HuggingFace / Transformers import
os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"

SERVICE_DIR = Path(__file__).resolve().parent
ML_ENGINE_DIR = SERVICE_DIR.parent
DATA_DIR = ML_ENGINE_DIR / "data"

SCHEMES_CACHE_PATH = DATA_DIR / "schemes_cache.csv"
SCHEME_EMBEDDINGS_PATH = DATA_DIR / "scheme_embeddings.npy"

EMBEDDING_MODEL_NAME = "all-MiniLM-L6-v2"
EXPECTED_EMBEDDING_DIM = 384
TOP_K_MIN = 1
TOP_K_MAX = 100
DEFAULT_TOP_K = 30
MAX_NEED_LENGTH = 2000
