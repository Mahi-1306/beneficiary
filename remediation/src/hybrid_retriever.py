"""
Hybrid Candidate Retriever Module.
Smart Benefit AI - Recommendation Engine Remediation (Phase 1)
Implements the 5-source multi-criteria candidate retrieval strategy:
1. In-State & Central Government Dense Semantic Matches (np.dot)
2. Same-State Primary-Category Matches
3. Adjacent-Domain Schemes
4. Controlled Out-of-State Identical-Need Matches (Jurisdiction test)
5. Hard Disjoint-Sector Negatives
Guarantees strict deduplication, provenance tracking, and zero hallucinated scheme IDs.
"""

import os
import random
import logging
from dataclasses import dataclass
from typing import List, Dict, Any, Tuple, Optional
import numpy as np
import pandas as pd
from sentence_transformers import SentenceTransformer

# Set offline environment variables to prevent external network attempts
os.environ["HF_HUB_OFFLINE"] = "1"
os.environ["TRANSFORMERS_OFFLINE"] = "1"

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

DEFAULT_SCHEMES_CACHE = "ml-engine/data/schemes_cache.csv"
DEFAULT_EMBEDDINGS_CACHE = "ml-engine/data/scheme_embeddings.npy"
EMBEDDING_MODEL_NAME = "all-MiniLM-L6-v2"
RANDOM_SEED = 42

# Sector adjacency mapping for candidate source 3 (Adjacent-Domain)
SECTOR_ADJACENCY_MAP = {
    "Education & Learning": [
        "Skills & Employment",
        "Social welfare & Empowerment",
        "Science, IT & Communications",
    ],
    "Agriculture,Rural & Environment": [
        "Banking,Financial Services and Insurance",
        "Business & Entrepreneurship",
        "Social welfare & Empowerment",
    ],
    "Women and Child": [
        "Social welfare & Empowerment",
        "Health & Wellness",
        "Education & Learning",
    ],
    "Social welfare & Empowerment, Women and Child": [
        "Social welfare & Empowerment",
        "Health & Wellness",
        "Women and Child",
        "Business & Entrepreneurship",
    ],
    "Housing & Shelter": [
        "Social welfare & Empowerment",
        "Urban Development",
        "Agriculture,Rural & Environment",
    ],
    "Social welfare & Empowerment": [
        "Health & Wellness",
        "Housing & Shelter",
        "Women and Child",
        "Education & Learning",
    ],
    "Skills & Employment": [
        "Business & Entrepreneurship",
        "Education & Learning",
        "Science, IT & Communications",
    ],
    "Business & Entrepreneurship": [
        "Banking,Financial Services and Insurance",
        "Skills & Employment",
        "Agriculture,Rural & Environment",
    ],
    "Sports & Culture": [
        "Education & Learning",
        "Social welfare & Empowerment",
        "Skills & Employment",
    ],
}


@dataclass
class BenchmarkScenario:
    scenario_id: str
    scenario_family: str
    sector: str
    query_text: str
    intent_category: str
    intent_persona: str  # STUDENT, FARMER, INDIVIDUAL, FAMILY, ENTREPRENEUR, ARTISAN
    citizen_state: str
    citizen_age: int
    citizen_income: float
    citizen_income_missing: int
    citizen_is_student: int
    citizen_is_farmer: int
    citizen_held_docs: str


@dataclass
class CandidateProvenance:
    pair_id: str
    scenario_id: str
    scheme_id: int
    candidate_source: str
    retrieval_rank_in_pool: int
    semantic_similarity: float
    scheme_name: str
    scheme_category: str
    scheme_state: str
    is_state_applicable: int  # 1 if scheme_state in [citizen_state, "All India"], else 0
    is_central_scheme: int    # 1 if scheme_state == "All India", else 0
    is_exact_category_match: int
    fallback_note: str = ""


class HybridRetriever:
    """
    Multi-source hybrid candidate retriever with deterministic deduplication
    and comprehensive provenance tracking.
    """

    def __init__(
        self,
        schemes_csv_path: str = DEFAULT_SCHEMES_CACHE,
        embeddings_npy_path: str = DEFAULT_EMBEDDINGS_CACHE,
        model_name: str = EMBEDDING_MODEL_NAME,
        seed: int = RANDOM_SEED,
    ):
        self.seed = seed
        random.seed(seed)
        np.random.seed(seed)

        logger.info(f"Loading scheme catalog from {schemes_csv_path}...")
        self.schemes_df = pd.read_csv(schemes_csv_path)
        self.total_catalog_schemes = len(self.schemes_df)
        logger.info(f"Loaded {self.total_catalog_schemes} schemes.")

        # Ensure scheme_id is integer
        self.schemes_df["scheme_id"] = self.schemes_df["scheme_id"].astype(int)

        logger.info(f"Loading scheme dense embeddings from {embeddings_npy_path}...")
        self.scheme_embeddings = np.load(embeddings_npy_path)
        if len(self.scheme_embeddings) != self.total_catalog_schemes:
            raise ValueError(
                f"Embeddings length ({len(self.scheme_embeddings)}) does not match catalog ({self.total_catalog_schemes})"
            )

        logger.info(f"Loading SentenceTransformer model '{model_name}' offline...")
        try:
            self.model = SentenceTransformer(model_name, local_files_only=True)
        except Exception:
            self.model = SentenceTransformer(model_name)
        logger.info("HybridRetriever initialized successfully.")

    def compute_query_similarities(self, query_text: str) -> np.ndarray:
        """
        Encode query string and compute cosine similarity dot product against all catalog embeddings.
        """
        q_emb = self.model.encode([query_text], convert_to_numpy=True)
        q_norm = np.linalg.norm(q_emb)
        if q_norm > 0:
            q_emb = q_emb / q_norm
        else:
            q_emb = np.zeros_like(q_emb)
        # Cosine similarity via dot product against normalized catalog vectors
        similarities = np.dot(self.scheme_embeddings, q_emb.T).flatten()
        return similarities

    def retrieve_candidate_pool(
        self,
        scenario: BenchmarkScenario,
        k_total: int = 20,
        n_semantic: int = 6,
        n_state_core: int = 4,
        n_adjacent: int = 4,
        n_out_of_state: int = 3,
        n_hard_negatives: int = 3,
    ) -> Tuple[pd.DataFrame, List[CandidateProvenance]]:
        """
        Executes 5-source hybrid candidate retrieval with strict deduplication
        and provenance logging for a single citizen scenario.
        Target slot allocation: 6 / 4 / 4 / 3 / 3 = 20 candidates.
        """
        rng = random.Random(self.seed + hash(scenario.scenario_id) % 10000)

        # Step 1: Compute dense similarities for this query across all 4,703 schemes
        similarities = self.compute_query_similarities(scenario.query_text)
        catalog_with_sim = self.schemes_df.copy()
        catalog_with_sim["semantic_similarity"] = similarities

        citizen_state = scenario.citizen_state
        primary_cat = scenario.intent_category
        primary_sector = scenario.sector

        selected_scheme_ids: List[int] = []
        provenance_records: List[CandidateProvenance] = []

        def add_candidate(row: pd.Series, source_name: str, fallback_note: str = ""):
            sid = int(row["scheme_id"])
            if sid in selected_scheme_ids:
                return False
            selected_scheme_ids.append(sid)
            rank = len(selected_scheme_ids)
            st = str(row["scheme_state"])
            is_applicable = 1 if st in [citizen_state, "All India"] else 0
            is_central = 1 if st == "All India" else 0
            cat_str = str(row["scheme_category"])
            is_cat_match = 1 if primary_sector.lower() in cat_str.lower() or primary_cat.lower() in cat_str.lower() else 0

            prov = CandidateProvenance(
                pair_id=f"{scenario.scenario_id}_SCH_{sid:04d}",
                scenario_id=scenario.scenario_id,
                scheme_id=sid,
                candidate_source=source_name,
                retrieval_rank_in_pool=rank,
                semantic_similarity=float(row["semantic_similarity"]),
                scheme_name=str(row["scheme_name"]),
                scheme_category=cat_str,
                scheme_state=st,
                is_state_applicable=is_applicable,
                is_central_scheme=is_central,
                is_exact_category_match=is_cat_match,
                fallback_note=fallback_note,
            )
            provenance_records.append(prov)
            return True

        # =========================================================================
        # SOURCE 1: In-State and Central Government Dense Semantic Matches (Target: 6)
        # =========================================================================
        # Must be valid for citizen's state or Central Government ("All India")
        s1_pool = catalog_with_sim[
            catalog_with_sim["scheme_state"].isin([citizen_state, "All India"])
        ].sort_values(by="semantic_similarity", ascending=False)

        count_s1 = 0
        for _, row in s1_pool.iterrows():
            if count_s1 >= n_semantic:
                break
            if add_candidate(row, "IN_STATE_OR_CENTRAL_SEMANTIC"):
                count_s1 += 1

        # =========================================================================
        # SOURCE 2: Same-State Primary-Category Matches (Target: 4)
        # =========================================================================
        # Prefer strictly state-specific schemes in the primary category/sector
        # If exhausted, allow Central schemes in the primary category
        cat_filter = catalog_with_sim["scheme_category"].str.contains(
            primary_cat[:8], case=False, na=False
        ) | catalog_with_sim["scheme_category"].str.contains(
            primary_sector[:8], case=False, na=False
        )

        s2_state_pool = catalog_with_sim[
            (catalog_with_sim["scheme_state"] == citizen_state) & cat_filter
        ].sort_values(by="semantic_similarity", ascending=False)

        count_s2 = 0
        for _, row in s2_state_pool.iterrows():
            if count_s2 >= n_state_core:
                break
            if add_candidate(row, "SAME_STATE_CATEGORY_CORE"):
                count_s2 += 1

        # Fallback for Source 2: If state has fewer than n_state_core in category, use Central schemes in category
        if count_s2 < n_state_core:
            s2_central_pool = catalog_with_sim[
                (catalog_with_sim["scheme_state"] == "All India") & cat_filter
            ].sort_values(by="semantic_similarity", ascending=False)
            for _, row in s2_central_pool.iterrows():
                if count_s2 >= n_state_core:
                    break
                if add_candidate(row, "SAME_STATE_CATEGORY_CORE", fallback_note="Backfilled from Central category schemes"):
                    count_s2 += 1

        # =========================================================================
        # SOURCE 3: Adjacent-Domain Candidates (Target: 4)
        # =========================================================================
        adjacent_cats = SECTOR_ADJACENCY_MAP.get(primary_sector, ["Social welfare & Empowerment"])
        adj_regex = "|".join([cat[:10] for cat in adjacent_cats])
        s3_pool = catalog_with_sim[
            (catalog_with_sim["scheme_state"].isin([citizen_state, "All India"])) &
            (catalog_with_sim["scheme_category"].str.contains(adj_regex, case=False, na=False)) &
            (~cat_filter)  # Exclude primary category to guarantee genuine adjacency
        ].sort_values(by="semantic_similarity", ascending=False)

        count_s3 = 0
        for _, row in s3_pool.iterrows():
            if count_s3 >= n_adjacent:
                break
            if add_candidate(row, "ADJACENT_DOMAIN"):
                count_s3 += 1

        # Fallback for Source 3: Any in-state/central scheme outside primary category
        if count_s3 < n_adjacent:
            s3_fallback = catalog_with_sim[
                (catalog_with_sim["scheme_state"].isin([citizen_state, "All India"])) &
                (~cat_filter)
            ].sort_values(by="semantic_similarity", ascending=False)
            for _, row in s3_fallback.iterrows():
                if count_s3 >= n_adjacent:
                    break
                if add_candidate(row, "ADJACENT_DOMAIN", fallback_note="General non-primary domain"):
                    count_s3 += 1

        # =========================================================================
        # SOURCE 4: Controlled Out-of-State Identical-Need Matches (Target: 3)
        # =========================================================================
        # Schemes that match the primary category/sector but belong to a DIFFERENT state
        # Tests jurisdiction awareness (legal inapplicability despite high topical match)
        s4_pool = catalog_with_sim[
            (~catalog_with_sim["scheme_state"].isin([citizen_state, "All India"])) &
            cat_filter
        ].sort_values(by="semantic_similarity", ascending=False)

        count_s4 = 0
        for _, row in s4_pool.iterrows():
            if count_s4 >= n_out_of_state:
                break
            if add_candidate(row, "CONTROLLED_OUT_OF_STATE"):
                count_s4 += 1

        # =========================================================================
        # SOURCE 5: Hard Disjoint-Sector Negatives (Target: 3)
        # =========================================================================
        # Schemes from completely disjoint sectors to train/test noise rejection
        disjoint_sectors = ["Sports & Culture", "Science, IT & Communications", "Banking,Financial Services and Insurance"]
        disjoint_regex = "|".join([s[:8] for s in disjoint_sectors])
        s5_pool = catalog_with_sim[
            (catalog_with_sim["scheme_category"].str.contains(disjoint_regex, case=False, na=False)) &
            (~cat_filter) &
            (~catalog_with_sim["scheme_category"].str.contains(adj_regex, case=False, na=False))
        ]

        # Sample deterministically from disjoint pool (mixing moderate and low similarities)
        available_s5 = s5_pool[~s5_pool["scheme_id"].isin(selected_scheme_ids)]
        count_s5 = 0
        if len(available_s5) > 0:
            # Sort by similarity and pick from lower half to guarantee true negative status
            sorted_s5 = available_s5.sort_values(by="semantic_similarity", ascending=True)
            for _, row in sorted_s5.iterrows():
                if count_s5 >= n_hard_negatives:
                    break
                if add_candidate(row, "HARD_DISJOINT_NEGATIVE"):
                    count_s5 += 1

        # =========================================================================
        # FINAL BACKFILL (Only if pool size < k_total)
        # =========================================================================
        if len(selected_scheme_ids) < k_total:
            logger.warning(
                f"Scenario {scenario.scenario_id}: pool size ({len(selected_scheme_ids)}) < {k_total}. Backfilling..."
            )
            remaining = catalog_with_sim[~catalog_with_sim["scheme_id"].isin(selected_scheme_ids)]
            for _, row in remaining.sort_values(by="semantic_similarity", ascending=False).iterrows():
                if len(selected_scheme_ids) >= k_total:
                    break
                add_candidate(row, "BACKFILL_SEMANTIC", fallback_note="General pool backfill")

        # Slice to exactly k_total
        final_scheme_ids = selected_scheme_ids[:k_total]
        final_provenance = provenance_records[:k_total]

        # Extract rows from schemes_df preserving the exact retrieval order
        ordered_rows = []
        for prov in final_provenance:
            scheme_row = self.schemes_df[self.schemes_df["scheme_id"] == prov.scheme_id].iloc[0].to_dict()
            scheme_row["candidate_source"] = prov.candidate_source
            scheme_row["retrieval_rank_in_pool"] = prov.retrieval_rank_in_pool
            scheme_row["semantic_similarity"] = prov.semantic_similarity
            ordered_rows.append(scheme_row)

        candidates_df = pd.DataFrame(ordered_rows)
        return candidates_df, final_provenance
