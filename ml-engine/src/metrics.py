"""
Recommendation Evaluation Metrics Module.
Implements Precision@K, Recall@K, NDCG@K, and MRR@K for grouped query rankings.
"""

from typing import List, Dict
import numpy as np


def dcg_at_k(r: List[int], k: int = 5) -> float:
    """
    Discounted Cumulative Gain at rank K.
    Formula: sum_{i=1}^k (2^{r_i} - 1) / log2(i + 1)
    """
    r = list(r)[:k]
    if not r:
        return 0.0
    dcg = 0.0
    for i, rel in enumerate(r):
        dcg += (2.0 ** rel - 1.0) / np.log2(i + 2.0)  # i+2 because i starts at 0 -> log2(2)=1
    return float(dcg)


def ndcg_at_k(r: List[int], k: int = 5) -> float:
    """
    Normalized Discounted Cumulative Gain at rank K.
    """
    actual_dcg = dcg_at_k(r, k)
    ideal_r = sorted(r, reverse=True)
    ideal_dcg = dcg_at_k(ideal_r, k)
    if ideal_dcg == 0.0:
        return 0.0
    return float(actual_dcg / ideal_dcg)


def precision_at_k(r: List[int], k: int = 5, relevance_threshold: int = 1) -> float:
    """
    Precision at rank K: fraction of top K recommendations with relevance >= threshold.
    """
    r_k = list(r)[:k]
    if not r_k:
        return 0.0
    hits = sum(1 for rel in r_k if rel >= relevance_threshold)
    return float(hits / k)


def recall_at_k(r: List[int], total_relevant_in_pool: int, k: int = 5, relevance_threshold: int = 1) -> float:
    """
    Recall at rank K: fraction of total relevant candidates in pool retrieved in top K.
    """
    if total_relevant_in_pool == 0:
        return 0.0
    r_k = list(r)[:k]
    hits = sum(1 for rel in r_k if rel >= relevance_threshold)
    return float(hits / total_relevant_in_pool)


def evaluate_query_ranking(
    actual_labels: List[int],
    predicted_scores: List[float],
    k: int = 5,
    relevance_threshold: int = 1,
) -> Dict[str, float]:
    """
    Evaluate a single query's ranked candidate list.
    """
    # Sort actual labels by predicted scores descending
    ranked_indices = np.argsort(predicted_scores)[::-1]
    ranked_labels = [actual_labels[i] for i in ranked_indices]

    total_relevant = sum(1 for rel in actual_labels if rel >= relevance_threshold)

    return {
        f"P@{k}": precision_at_k(ranked_labels, k=k, relevance_threshold=relevance_threshold),
        f"R@{k}": recall_at_k(ranked_labels, total_relevant_in_pool=total_relevant, k=k, relevance_threshold=relevance_threshold),
        f"NDCG@{k}": ndcg_at_k(ranked_labels, k=k),
    }


def aggregate_metrics(all_query_metrics: List[Dict[str, float]]) -> Dict[str, float]:
    """
    Compute mean across all evaluated query workflows.
    """
    if not all_query_metrics:
        return {}
    keys = all_query_metrics[0].keys()
    aggregated = {}
    for k in keys:
        vals = [qm[k] for qm in all_query_metrics]
        aggregated[f"mean_{k}"] = round(float(np.mean(vals)), 4)
    return aggregated
