"""Configuration and offline runtime enforcement for the semantic retrieval service."""

import os
from pathlib import Path

# Enforce strict offline mode, PyTorch-only Transformers, and low-commit CPU thread limits before imports
os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
os.environ["USE_TF"] = "0"
os.environ["TRANSFORMERS_NO_TF"] = "1"
os.environ.setdefault("OMP_NUM_THREADS", "1")
os.environ.setdefault("MKL_NUM_THREADS", "1")

SERVICE_DIR = Path(__file__).resolve().parent
ML_ENGINE_DIR = SERVICE_DIR.parent
DATA_DIR = ML_ENGINE_DIR / "data"
V2_SCHEMES_CACHE_PATH = DATA_DIR / "schemes_cache.csv"
V2_SCHEME_EMBEDDINGS_PATH = DATA_DIR / "scheme_embeddings.npy"
V3_SCHEMES_CACHE_PATH = DATA_DIR / "v3" / "schemes_cache_v3.csv"
V3_SCHEME_EMBEDDINGS_PATH = DATA_DIR / "v3" / "scheme_embeddings_v3.npy"

CATALOG_VERSION = os.environ.get("CATALOG_VERSION", "auto").strip().lower()
_USE_V3 = (
    CATALOG_VERSION != "v2"
    and V3_SCHEMES_CACHE_PATH.exists()
    and V3_SCHEME_EMBEDDINGS_PATH.exists()
)

ACTIVE_CATALOG_VERSION = "v3" if _USE_V3 else "v2"
SCHEMES_CACHE_PATH = Path(
    os.environ.get(
        "SCHEMES_CACHE_PATH",
        str(V3_SCHEMES_CACHE_PATH if _USE_V3 else V2_SCHEMES_CACHE_PATH),
    )
)
SCHEME_EMBEDDINGS_PATH = Path(
    os.environ.get(
        "SCHEME_EMBEDDINGS_PATH",
        str(V3_SCHEME_EMBEDDINGS_PATH if _USE_V3 else V2_SCHEME_EMBEDDINGS_PATH),
    )
)

EMBEDDING_MODEL_NAME = "all-MiniLM-L6-v2"
EXPECTED_EMBEDDING_DIM = 384
TOP_K_MIN = 1
TOP_K_MAX = 100
DEFAULT_TOP_K = 30
MAX_NEED_LENGTH = 2000

# Speech recognition settings (faster-whisper local CPU int8)
WHISPER_MODEL_SIZE = os.environ.get("SPEECH_MODEL_SIZE", "small")
WHISPER_FALLBACK_MODEL_SIZE = os.environ.get("SPEECH_FALLBACK_MODEL_SIZE", "base")
WHISPER_COMPUTE_TYPE = os.environ.get("SPEECH_COMPUTE_TYPE", "int8")
WHISPER_CPU_THREADS = int(os.environ.get("SPEECH_CPU_THREADS", "2"))
SPEECH_BEAM_SIZE = int(os.environ.get("SPEECH_BEAM_SIZE", "3"))
SPEECH_ENABLE_HOTWORDS = os.environ.get("SPEECH_ENABLE_HOTWORDS", "false").lower() in ("1", "true", "yes")
SPEECH_AUDIO_PREPROCESS = os.environ.get("SPEECH_AUDIO_PREPROCESS", "true").lower() not in ("0", "false", "no")
SPEECH_MAX_UPLOAD_BYTES = int(os.environ.get("SPEECH_MAX_UPLOAD_BYTES", str(10 * 1024 * 1024)))
SPEECH_MIN_DURATION_SEC = float(os.environ.get("SPEECH_MIN_DURATION_SEC", "0.4"))
SPEECH_MAX_DURATION_SEC = float(os.environ.get("SPEECH_MAX_DURATION_SEC", "45.0"))
SPEECH_TIMEOUT_SEC = float(os.environ.get("SPEECH_TIMEOUT_SEC", "60.0"))
SPEECH_LOCAL_FILES_ONLY = os.environ.get("SPEECH_LOCAL_FILES_ONLY", "true").lower() not in ("0", "false", "no")

SUPPORTED_SPEECH_LANGUAGES = {"auto", "en", "ta", "hi", "ta-en"}
ALLOWED_AUDIO_EXTENSIONS = {".webm", ".wav", ".mp3", ".ogg", ".oga", ".m4a", ".mp4", ".flac"}
ALLOWED_AUDIO_MIME_PREFIXES = (
    "audio/webm",
    "video/webm",
    "audio/wav",
    "audio/x-wav",
    "audio/wave",
    "audio/mpeg",
    "audio/mp3",
    "audio/ogg",
    "audio/mp4",
    "audio/m4a",
    "audio/x-m4a",
    "audio/aac",
    "audio/flac",
    "application/ogg",
)
