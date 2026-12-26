"""Comprehensive unit and API tests for the isolated semantic retrieval service."""

import math
import os
import socket
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

import numpy as np
import pandas as pd
from fastapi.testclient import TestClient

# Ensure ml-engine/ is on sys.path so `service.*` imports cleanly regardless of CWD
ML_ENGINE_DIR = Path(__file__).resolve().parents[2]
if str(ML_ENGINE_DIR) not in sys.path:
    sys.path.insert(0, str(ML_ENGINE_DIR))

from service.app import app  # noqa: E402
from service.config import (  # noqa: E402
    SCHEMES_CACHE_PATH,
    V2_SCHEME_EMBEDDINGS_PATH,
    V2_SCHEMES_CACHE_PATH,
)
from service.retriever import SemanticRetriever  # noqa: E402


class TestSemanticRetrievalService(unittest.TestCase):
    """End-to-end TestClient and offline safety tests."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.valid_scheme_ids = set(
            pd.read_csv(SCHEMES_CACHE_PATH, usecols=["scheme_id"])["scheme_id"]
            .astype(int)
            .tolist()
        )
        cls.expected_catalog_count = len(cls.valid_scheme_ids)
        cls._client_cm = TestClient(app)
        cls.client = cls._client_cm.__enter__()

    @classmethod
    def tearDownClass(cls) -> None:
        cls._client_cm.__exit__(None, None, None)

    def test_01_health_endpoint_succeeds(self) -> None:
        resp = self.client.get("/api/v1/health")
        self.assertEqual(resp.status_code, 200)
        data = resp.json()
        self.assertEqual(data["status"], "UP")
        self.assertEqual(data["embeddingCount"], self.expected_catalog_count)
        self.assertGreaterEqual(data["embeddingCount"], 4703)
        self.assertEqual(data["embeddingDimension"], 384)
        self.assertEqual(data["modelName"], "all-MiniLM-L6-v2")
        self.assertTrue(data["offlineLoaded"])

    def test_02_valid_query_returns_valid_ordered_finite_results(self) -> None:
        resp = self.client.post(
            "/api/v1/retrieve",
            json={"need": "Heavy rain destroyed my paddy crop.", "topK": 10},
        )
        self.assertEqual(resp.status_code, 200)
        data = resp.json()
        self.assertEqual(data["embeddingCount"], self.expected_catalog_count)
        results = data["results"]
        self.assertEqual(len(results), 10)

        returned_ids = [item["schemeId"] for item in results]
        similarities = [item["semanticSimilarity"] for item in results]

        # Valid unique catalog IDs
        self.assertEqual(len(set(returned_ids)), 10)
        self.assertTrue(all(sid in self.valid_scheme_ids for sid in returned_ids))

        # Finite cosine similarities
        self.assertTrue(all(isinstance(sim, float) and math.isfinite(sim) for sim in similarities))
        self.assertTrue(all(-1.0 <= sim <= 1.0 for sim in similarities))

        # Strictly non-increasing order
        for i in range(len(similarities) - 1):
            self.assertGreaterEqual(similarities[i], similarities[i + 1])

    def test_03_topk_limits_result_count(self) -> None:
        for k in (1, 5, 30, 100):
            resp = self.client.post(
                "/api/v1/retrieve",
                json={"need": "college education scholarship support", "topK": k},
            )
            self.assertEqual(resp.status_code, 200)
            self.assertEqual(len(resp.json()["results"]), k)

    def test_04_empty_or_missing_query_rejected(self) -> None:
        for payload in (
            {"need": "", "topK": 10},
            {"need": "    \t\n  ", "topK": 10},
            {"topK": 10},
        ):
            resp = self.client.post("/api/v1/retrieve", json=payload)
            self.assertEqual(resp.status_code, 422, msg=f"Expected 422 for {payload}")

    def test_05_invalid_topk_rejected(self) -> None:
        for bad_k in (0, -1, 101, "ten", True):
            resp = self.client.post(
                "/api/v1/retrieve",
                json={"need": "financial support for student", "topK": bad_k},
            )
            self.assertEqual(resp.status_code, 422, msg=f"Expected 422 for topK={bad_k!r}")

    def test_06_sensitive_beneficiary_fields_rejected(self) -> None:
        sensitive_payloads = [
            {"need": "scholarship", "topK": 5, "caste": "SC"},
            {"need": "scholarship", "topK": 5, "religion": "Hindu"},
            {"need": "scholarship", "topK": 5, "gender": "Female"},
            {"need": "pension", "topK": 5, "disability": True},
            {"need": "assistance", "topK": 5, "annualIncome": 80000},
            {"need": "pension", "topK": 5, "age": 65},
            {"need": "support", "topK": 5, "aadhaarNumber": "123456789012"},
            {"need": "support", "topK": 5, "state": "Tamil Nadu"},
        ]
        for payload in sensitive_payloads:
            resp = self.client.post("/api/v1/retrieve", json=payload)
            self.assertEqual(resp.status_code, 422, msg=f"Sensitive field accepted: {payload}")

    def test_07_offline_loading_enforces_local_only_and_blocks_network(self) -> None:
        self.assertEqual(os.environ.get("HF_HUB_OFFLINE"), "1")
        self.assertEqual(os.environ.get("TRANSFORMERS_OFFLINE"), "1")

        # Fail immediately if any outbound TCP socket connection is attempted during model load
        def deny_network(*args, **kwargs):
            raise AssertionError(f"Unexpected network connection attempted during offline load: {args}")

        with patch("socket.create_connection", side_effect=deny_network), \
             patch("service.retriever.SentenceTransformer", wraps=__import__("sentence_transformers").SentenceTransformer) as spy_st:
            retriever = SemanticRetriever()
            self.assertTrue(retriever.offline_loaded)
            self.assertEqual(retriever.embedding_count, self.expected_catalog_count)
            self.assertEqual(retriever.embedding_dimension, 384)
            spy_st.assert_called_once_with("all-MiniLM-L6-v2", local_files_only=True)

    def test_08_numerical_and_dimension_errors_handled_safely(self) -> None:
        class BadDimModel:
            def encode(self, texts, convert_to_numpy=True):
                return np.ones((1, 128), dtype=np.float32)

        class NanModel:
            def encode(self, texts, convert_to_numpy=True):
                arr = np.ones((1, 384), dtype=np.float32)
                arr[0, 0] = np.nan
                return arr

        class ZeroNormModel:
            def encode(self, texts, convert_to_numpy=True):
                return np.zeros((1, 384), dtype=np.float32)

        for bad_model in (BadDimModel(), NanModel(), ZeroNormModel()):
            retriever = SemanticRetriever(model_instance=bad_model)
            with self.assertRaises(ValueError):
                retriever.retrieve("crop insurance support", 5)

    def test_09_allowed_scheme_ids_prevents_cross_state_starvation(self) -> None:
        cache_df = pd.read_csv(SCHEMES_CACHE_PATH, usecols=["scheme_id", "scheme_state"])
        gujarat_pension_ids = (
            cache_df[cache_df["scheme_state"].isin(["Gujarat", "All India"])]["scheme_id"]
            .astype(int)
            .tolist()
        )
        gujarat_set = set(gujarat_pension_ids)

        resp = self.client.post(
            "/api/v1/retrieve",
            json={
                "need": "Senior citizen above 65 years looking for monthly old age pension assistance in Gujarat",
                "topK": 20,
                "allowedSchemeIds": gujarat_pension_ids,
            },
        )
        self.assertEqual(resp.status_code, 200)
        results = resp.json()["results"]
        self.assertEqual(len(results), 20)
        returned_ids = [item["schemeId"] for item in results]
        self.assertEqual(len(set(returned_ids)), 20)
        self.assertTrue(all(sid in gujarat_set for sid in returned_ids))

    def test_10_allowed_scheme_ids_empty_or_nonmatching_returns_valid_empty_list(self) -> None:
        for allowed in ([], [99999999]):
            resp = self.client.post(
                "/api/v1/retrieve",
                json={"need": "student scholarship", "topK": 10, "allowedSchemeIds": allowed},
            )
            self.assertEqual(resp.status_code, 200)
            data = resp.json()
            self.assertEqual(data["results"], [])
            self.assertEqual(data["embeddingCount"], self.expected_catalog_count)

    def test_12_v3_catalog_alignment_and_v2_rollback_preserved(self) -> None:
        v2_retriever = SemanticRetriever(
            schemes_cache_path=V2_SCHEMES_CACHE_PATH,
            embeddings_path=V2_SCHEME_EMBEDDINGS_PATH,
            model_instance=self.client.app.state.retriever.model,
        )
        self.assertEqual(v2_retriever.embedding_count, 4703)
        self.assertEqual(v2_retriever.embedding_dimension, 384)

        cache_df = pd.read_csv(SCHEMES_CACHE_PATH)
        self.assertIn("Annal Ambedkar Overseas Higher Education Scholarship", cache_df["scheme_name"].tolist())
        hits = self.client.post(
            "/api/v1/retrieve",
            json={"need": "Tamil Nadu student Annal Ambedkar overseas higher education scholarship", "topK": 10},
        ).json()["results"]
        self.assertTrue(any(item["schemeId"] == 4704 for item in hits))

    def test_11_invalid_allowed_scheme_ids_rejected(self) -> None:
        for bad_allowed in ([0], [-5]):
            resp = self.client.post(
                "/api/v1/retrieve",
                json={"need": "student scholarship", "topK": 10, "allowedSchemeIds": bad_allowed},
            )
            self.assertEqual(resp.status_code, 422)


if __name__ == "__main__":
    unittest.main(verbosity=2)
