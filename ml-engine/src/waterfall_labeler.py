"""
Waterfall Pseudo-Labeler Module.
Implements the exact exhaustive 4-level relevance grading decision waterfall
from DATASET_DESIGN.md Revision 3.0 (Section 5).
"""

from typing import Tuple


def evaluate_category_overlap(query_cat: str, scheme_cat: str) -> str:
    """
    Evaluate category overlap C in {DISJOINT, OVERLAP, EXACT}.
    """
    q = (query_cat or "").lower().strip()
    s = (scheme_cat or "").lower().strip()

    if not q or not s:
        return "DISJOINT"

    # Exact or near-exact match
    if q == s or q in s or s in q:
        return "EXACT"

    # Sector overlap
    q_tokens = set(q.replace("&", " ").replace(",", " ").split())
    s_tokens = set(s.replace("&", " ").replace(",", " ").split())
    overlap = q_tokens.intersection(s_tokens)
    # Stop words to ignore in token overlap
    stop_tokens = {"and", "or", "the", "for", "in", "of", "to"}
    meaningful_overlap = overlap - stop_tokens

    if len(meaningful_overlap) > 0:
        return "OVERLAP"

    # Specific known related sectors
    related_pairs = [
        ({"education", "learning"}, {"skills", "employment"}),
        ({"social", "welfare"}, {"women", "child"}),
        ({"agriculture", "rural"}, {"housing", "shelter"}),
        ({"business", "entrepreneurship"}, {"banking", "financial"}),
    ]
    for g1, g2 in related_pairs:
        if (q_tokens.intersection(g1) and s_tokens.intersection(g2)) or \
           (q_tokens.intersection(g2) and s_tokens.intersection(g1)):
            return "OVERLAP"

    return "DISJOINT"


def evaluate_persona_alignment(intent_persona: str, scheme_beneficiary_role: str) -> str:
    """
    Evaluate persona alignment P in {DISJOINT, BROAD, EXACT}.
    Strictly restricted to non-sensitive occupational / organizational roles:
    STUDENT, FARMER, ARTISAN, ENTREPRENEUR, INDIVIDUAL, FAMILY.
    """
    p = (intent_persona or "").upper().strip()
    r = (scheme_beneficiary_role or "").upper().strip()

    if not p or not r:
        return "BROAD"

    # Exact role matches
    if p in r or (p == "STUDENT" and "STUDENT" in r) or (p == "FARMER" and "FARMER" in r):
        return "EXACT"

    # Universal broad groups
    if any(broad in r for broad in ["INDIVIDUAL", "FAMILY", "ALL", "CITIZEN", "NONE"]):
        return "BROAD"

    # Strict persona role conflicts
    # e.g. A student or individual citizen applying to an institutional/corporate grant
    conflicting_institutional_roles = [
        "BUSINESS ENTITY", "INDUSTRIES", "REGISTERED SOCIETIES",
        "UNIVERSITY", "INSTITUTION", "CORPORATE"
    ]
    if p in ["STUDENT", "FARMER", "INDIVIDUAL"] and any(conf in r for conf in conflicting_institutional_roles):
        return "DISJOINT"

    return "BROAD"


def assign_relevance_grade(
    semantic_similarity: float,
    category_overlap: str,
    persona_alignment: str,
) -> int:
    """
    Assign exhaustive relevance grade y_rel in {0, 1, 2, 3}.
    Follows deterministic priority waterfall from DATASET_DESIGN.md Section 5.2.
    """
    s = round(float(semantic_similarity), 4)
    c = category_overlap.upper().strip()
    p = persona_alignment.upper().strip()

    # Priority 1: Disqualification to Grade 0 (Irrelevant)
    # Check lower semantic bound or hard domain/persona conflicts
    if s < 0.3500 or c == "DISJOINT" or p == "DISJOINT":
        return 0

    # Priority 2: Perfect Match to Grade 3 (Highly Relevant)
    # s in [0.8000, 1.0000] AND EXACT Category AND Persona in {EXACT, BROAD}
    if s >= 0.8000 and c == "EXACT" and p in ("EXACT", "BROAD"):
        return 3

    # Priority 3: Moderate Match to Grade 2 (Moderately Relevant)
    # Case 3A: High similarity (s >= 0.8000) with broad category OVERLAP
    # Case 3B: Strong similarity (0.6000 <= s < 0.8000) with EXACT or OVERLAP category
    if (s >= 0.8000 and c == "OVERLAP") or \
       (0.6000 <= s < 0.8000 and c in ("EXACT", "OVERLAP")):
        return 2

    # Priority 4: Marginal Match to Grade 1 (Marginally Relevant)
    # All remaining valid pairs in [0.3500, 0.6000) with valid category and persona
    if 0.3500 <= s < 0.6000 and c in ("EXACT", "OVERLAP") and p in ("EXACT", "BROAD"):
        return 1

    # Fallback to 0 if any unexpected edge case occurs
    return 0


def verify_boundary_conditions():
    """
    Test suite verifying exact boundary value requirements from the prompt.
    """
    # Boundary 0.3500
    assert assign_relevance_grade(0.3499, "EXACT", "EXACT") == 0, "0.3499 must be Grade 0"
    assert assign_relevance_grade(0.3500, "EXACT", "EXACT") == 1, "0.3500 must be Grade 1"

    # Boundary 0.6000
    assert assign_relevance_grade(0.5999, "EXACT", "EXACT") == 1, "0.5999 must be Grade 1"
    assert assign_relevance_grade(0.6000, "EXACT", "EXACT") == 2, "0.6000 must be Grade 2"

    # Boundary 0.8000
    assert assign_relevance_grade(0.7999, "EXACT", "EXACT") == 2, "0.7999 must be Grade 2"
    assert assign_relevance_grade(0.8000, "EXACT", "EXACT") == 3, "0.8000 must be Grade 3"
    assert assign_relevance_grade(0.8000, "OVERLAP", "EXACT") == 2, "0.8000 with OVERLAP must be Grade 2"

    # Disqualification checks
    assert assign_relevance_grade(0.9500, "DISJOINT", "EXACT") == 0, "DISJOINT must be Grade 0"
    assert assign_relevance_grade(0.9500, "EXACT", "DISJOINT") == 0, "DISJOINT persona must be Grade 0"
    print("All waterfall boundary checks passed successfully.")


if __name__ == "__main__":
    verify_boundary_conditions()
