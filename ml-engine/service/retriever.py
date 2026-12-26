"""Offline semantic retrieval engine over precomputed scheme embeddings."""

import logging
import os
from pathlib import Path
from typing import Dict, List, Optional, Sequence, Tuple

import numpy as np
import pandas as pd

# Ensure offline + PyTorch-only environment flags are set prior to importing SentenceTransformer
os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"
os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
os.environ["USE_TF"] = "0"
os.environ["TRANSFORMERS_NO_TF"] = "1"
os.environ.setdefault("OMP_NUM_THREADS", "1")
os.environ.setdefault("MKL_NUM_THREADS", "1")

from sentence_transformers import SentenceTransformer

from .config import (
    EMBEDDING_MODEL_NAME,
    EXPECTED_EMBEDDING_DIM,
    SCHEME_EMBEDDINGS_PATH,
    SCHEMES_CACHE_PATH,
)

logger = logging.getLogger(__name__)


class SemanticRetriever:
    """
    Stateless read-only cosine similarity retriever over existing scheme embeddings.

    Architectural Boundary:
    - Performs pure semantic similarity retrieval only.
    - Never performs statutory eligibility evaluation, demographic filtering, or PII inspection.
    - Never modifies or regenerates scheme_embeddings.npy or schemes_cache.csv.
    """

    def __init__(
        self,
        schemes_cache_path: Path = SCHEMES_CACHE_PATH,
        embeddings_path: Path = SCHEME_EMBEDDINGS_PATH,
        model_name: str = EMBEDDING_MODEL_NAME,
        expected_dim: int = EXPECTED_EMBEDDING_DIM,
        model_instance=None,
    ) -> None:
        self.schemes_cache_path = Path(schemes_cache_path)
        self.embeddings_path = Path(embeddings_path)
        self.model_name = model_name
        self.expected_dim = expected_dim

        self.scheme_ids: np.ndarray
        self.embeddings: np.ndarray
        self.embedding_count: int = 0
        self.embedding_dimension: int = 0
        self.offline_loaded: bool = False

        self._load_catalog_and_embeddings()
        self.model = model_instance if model_instance is not None else self._load_offline_model()
        self.offline_loaded = True

    def _load_catalog_and_embeddings(self) -> None:
        if not self.schemes_cache_path.exists():
            raise FileNotFoundError(f"Schemes cache CSV not found: {self.schemes_cache_path}")
        if not self.embeddings_path.exists():
            raise FileNotFoundError(f"Scheme embeddings NPY not found: {self.embeddings_path}")

        cache_df = pd.read_csv(self.schemes_cache_path, usecols=["scheme_id"])
        if cache_df["scheme_id"].isna().any():
            raise ValueError("schemes_cache.csv contains null scheme_id values.")

        scheme_ids = cache_df["scheme_id"].astype(np.int64).to_numpy()
        if len(scheme_ids) == 0:
            raise ValueError("schemes_cache.csv contains zero schemes.")
        if len(np.unique(scheme_ids)) != len(scheme_ids):
            raise ValueError("schemes_cache.csv contains duplicate scheme_id entries.")

        embeddings = np.load(self.embeddings_path)
        if embeddings.ndim != 2:
            raise ValueError(f"Expected 2D embedding matrix, got shape {embeddings.shape}.")
        if embeddings.shape[0] != len(scheme_ids):
            raise ValueError(
                f"Alignment mismatch: {embeddings.shape[0]} embedding rows vs {len(scheme_ids)} scheme_ids."
            )
        if embeddings.shape[1] != self.expected_dim:
            raise ValueError(
                f"Embedding dimension mismatch: expected {self.expected_dim}, got {embeddings.shape[1]}."
            )
        if not np.isfinite(embeddings).all():
            raise ValueError("Precomputed scheme_embeddings.npy contains NaN or Inf values.")

        norms = np.linalg.norm(embeddings, axis=1)
        if np.any(norms <= 0.0):
            raise ValueError("Precomputed scheme_embeddings.npy contains zero-norm vectors.")

        self.scheme_ids = scheme_ids
        self.id_to_index: Dict[int, int] = {int(sid): idx for idx, sid in enumerate(scheme_ids)}
        self.embeddings = embeddings.astype(np.float32, copy=False)
        self.embedding_count = int(self.embeddings.shape[0])
        self.embedding_dimension = int(self.embeddings.shape[1])
        logger.info(
            "Loaded %d aligned schemes and (%d, %d) embeddings from disk.",
            self.embedding_count,
            self.embedding_count,
            self.embedding_dimension,
        )

    def _load_offline_model(self) -> SentenceTransformer:
        os.environ["HF_HUB_OFFLINE"] = "1"
        os.environ["TRANSFORMERS_OFFLINE"] = "1"
        os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
        logger.info("Loading SentenceTransformer '%s' from local cache only (local_files_only=True)...", self.model_name)
        model = SentenceTransformer(self.model_name, local_files_only=True)
        return model

    def retrieve(
        self,
        need: str,
        top_k: int,
        allowed_scheme_ids: Optional[Sequence[int]] = None,
    ) -> List[Tuple[int, float]]:
        if not isinstance(need, str) or not need.strip():
            raise ValueError("Query 'need' must be a non-empty string.")
        if isinstance(top_k, bool) or not isinstance(top_k, int) or top_k < 1:
            raise ValueError("'topK' must be a positive integer.")

        target_embeddings = self.embeddings
        target_ids = self.scheme_ids
        if allowed_scheme_ids is not None:
            valid_indices_set = set()
            for raw_id in allowed_scheme_ids:
                if isinstance(raw_id, bool) or not isinstance(raw_id, int) or raw_id <= 0:
                    raise ValueError("'allowedSchemeIds' must contain strictly positive integers.")
                idx = self.id_to_index.get(raw_id)
                if idx is not None:
                    valid_indices_set.add(idx)
            if not valid_indices_set:
                return []
            sub_indices = np.asarray(sorted(valid_indices_set), dtype=np.int64)
            target_embeddings = self.embeddings[sub_indices]
            target_ids = self.scheme_ids[sub_indices]

        encoded = self.model.encode([need.strip()], convert_to_numpy=True)
        q_vec = np.asarray(encoded, dtype=np.float32)
        if q_vec.ndim == 2:
            if q_vec.shape[0] != 1:
                raise ValueError(f"Unexpected query embedding batch size: {q_vec.shape}")
            q_vec = q_vec[0]

        if q_vec.ndim != 1 or q_vec.shape[0] != self.expected_dim:
            raise ValueError(
                f"Encoded query dimension mismatch: expected ({self.expected_dim},), got {q_vec.shape}."
            )
        if not np.isfinite(q_vec).all():
            raise ValueError("Encoded query vector contains non-finite values.")

        q_norm = float(np.linalg.norm(q_vec))
        if not np.isfinite(q_norm) or q_norm <= 0.0:
            raise ValueError("Encoded query vector has zero or invalid norm.")

        q_unit = q_vec / np.float32(q_norm)
        scores = np.dot(target_embeddings, q_unit)
        if not np.isfinite(scores).all():
            raise ValueError("Computed similarity scores contain non-finite values.")

        # Clip only floating-point overshoot beyond [-1.0, 1.0]
        scores = np.clip(scores, -1.0, 1.0)

        candidate_count = len(target_ids)
        k = min(top_k, candidate_count)
        if k == candidate_count:
            candidate_indices = np.arange(candidate_count)
        else:
            candidate_indices = np.argpartition(scores, -k)[-k:]

        # Sort candidates descending by similarity, tie-breaking deterministically by ascending scheme_id
        ordered_indices = sorted(
            candidate_indices.tolist(),
            key=lambda idx: (-float(scores[idx]), int(target_ids[idx])),
        )

        results: List[Tuple[int, float]] = []
        for idx in ordered_indices:
            sim = round(float(scores[idx]), 6)
            results.append((int(target_ids[idx]), sim))
        return results
