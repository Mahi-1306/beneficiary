"""
Script to deeply inspect jurisdiction, hard negatives, information sufficiency,
and independence for the Pre-Annotation Quality Audit.
"""

import pandas as pd
import numpy as np

unlabeled = pd.read_csv("remediation/data/benchmark_candidate_pairs_unlabeled.csv")
prov = pd.read_csv("remediation/data/benchmark_candidate_pairs_provenance.csv")
scenarios = pd.read_csv("remediation/data/benchmark_scenarios.csv")
catalog = pd.read_csv("ml-engine/data/schemes_cache.csv")

# 1. JURISDICTION AUDIT
merged = prov.merge(scenarios[["scenario_id", "citizen_state"]], on="scenario_id")
merged["computed_in_scope"] = (merged["scheme_state"] == merged["citizen_state"]) | (merged["scheme_state"] == "All India")
merged["computed_central"] = (merged["scheme_state"] == "All India")
merged["computed_out_of_state"] = ~merged["computed_in_scope"]

print("=" * 80)
print("1. JURISDICTION AUDIT RESULTS")
print("=" * 80)
print("Reported is_state_applicable sum:", prov["is_state_applicable"].sum())
print("Directly computed in_scope sum:", merged["computed_in_scope"].sum())
mismatches = merged[merged["is_state_applicable"] != merged["computed_in_scope"].astype(int)]
print(f"Mismatches: {len(mismatches)}")
if len(mismatches) > 0:
    print(mismatches[["pair_id", "scenario_id", "scheme_id", "scheme_state", "citizen_state", "is_state_applicable", "computed_in_scope"]])

print("\n--- Cross-Tabulation: Candidate Source vs. Geographic In-Scope (True = Out-of-Scope) ---")
ct_scope = pd.crosstab(merged["candidate_source"], merged["computed_out_of_state"], margins=True)
ct_scope.columns = ["In-Scope (Central or Citizen State)", "Out-of-Scope (Other State)", "Total"]
print(ct_scope)

print("\n--- Cross-Tabulation: Candidate Source vs. Central Scheme Status ---")
ct_central = pd.crosstab(merged["candidate_source"], merged["computed_central"], margins=True)
ct_central.columns = ["State-Specific", "Central ('All India')", "Total"]
print(ct_central)

print("\n--- Detailed Breakdown by Candidate Source ---")
for src in merged["candidate_source"].unique():
    sub = merged[merged["candidate_source"] == src]
    n_total = len(sub)
    n_central = sub["computed_central"].sum()
    n_same_state = (sub["scheme_state"] == sub["citizen_state"]).sum()
    n_other_state = sub["computed_out_of_state"].sum()
    print(f"Source: {src}")
    print(f"  Total: {n_total} | Central: {n_central} | Same State: {n_same_state} | Other State: {n_other_state}")

print("\n--- State-Level Cross-Tabulation of Candidate Applicability ---")
ct_state = pd.crosstab(merged["citizen_state"], merged["computed_out_of_state"], margins=True)
ct_state.columns = ["In-Scope", "Out-of-State", "Total"]
print(ct_state)


# 2. HARD NEGATIVE DIFFICULTY AUDIT
print("\n" + "=" * 80)
print("2. HARD NEGATIVE DIFFICULTY AUDIT")
print("=" * 80)
hdn = merged[merged["candidate_source"] == "HARD_DISJOINT_NEGATIVE"].copy()
print(f"Total Hard Negatives: {len(hdn)}")
print("Categories in Hard Negatives:")
print(hdn["scheme_category"].value_counts())

# Merge with unlabeled to get full text without overlapping column collisions
cols_to_use = [c for c in unlabeled.columns if c not in hdn.columns or c == "pair_id"]
hdn_full = hdn.merge(unlabeled[cols_to_use], on="pair_id")

# Analyze all 75 hard negatives
print("\n--- Full Audit of all 75 Hard Negatives ---")
obvious_unrelated = []
confusable = []
insufficient_info = []

for idx, r in hdn_full.iterrows():
    q = r["query_text"]
    sname = r["scheme_name"]
    cat = r["scheme_category"]
    desc = str(r["scheme_description"])
    bene = str(r["scheme_benefits"])
    elig = str(r["scheme_eligibility"])

    # Check for potential confusability (e.g. mentions youth, grant, loan, stipend, assistance, training, sports)
    # E.g. in Education queries, sports grants or science research grants
    # E.g. in Agri queries, banking credit or cultural handlooms
    is_confusable = False
    reasons = []

    if len(desc) < 40 and len(bene) < 40:
        insufficient_info.append((r["pair_id"], sname, "Very short text"))
        continue

    # Confusability rules:
    # 1. Education query but scheme mentions scholarship/fellowship/training/award in sports/science
    if "scholarship" in q.lower() or "student" in q.lower() or "college" in q.lower() or "matric" in q.lower():
        if any(w in (sname + " " + desc).lower() for w in ["award", "fellowship", "scholarship", "cash prize", "training", "grant"]):
            is_confusable = True
            reasons.append("Mentions award/scholarship/grant in sports/science context")
    # 2. Agri query but scheme mentions subsidy/loan in banking/cultural
    if "crop" in q.lower() or "farm" in q.lower() or "drip" in q.lower() or "tractor" in q.lower():
        if any(w in (sname + " " + desc).lower() for w in ["subsidy", "credit", "loan", "infrastructure", "grant"]):
            is_confusable = True
            reasons.append("Mentions subsidy/credit in financial/cultural domain")
    # 3. Women query but scheme mentions women/child in science/cultural/sports
    if "women" in q.lower() or "widow" in q.lower() or "mother" in q.lower():
        if any(w in (sname + " " + desc).lower() for w in ["women", "child", "girl", "self help"]):
            is_confusable = True
            reasons.append("Mentions women/child in non-target sector")
    # 4. Housing / Social query but mentions grant / pension / housing in another context
    if "housing" in q.lower() or "pension" in q.lower() or "disability" in q.lower():
        if any(w in (sname + " " + desc).lower() for w in ["pension", "housing", "disabled", "financial assistance"]):
            is_confusable = True
            reasons.append("Mentions financial assistance/aid in disjoint domain")
    # 5. Business / Skills query but mentions skill / tool / entrepreneur in sports/arts
    if "business" in q.lower() or "skill" in q.lower() or "loan" in q.lower() or "artisan" in q.lower():
        if any(w in (sname + " " + desc).lower() for w in ["entrepreneur", "training", "skill", "subsidy", "exhibition"]):
            is_confusable = True
            reasons.append("Mentions enterprise/training in cultural/sports sector")

    if is_confusable:
        confusable.append((r["pair_id"], r["scenario_id"], sname, cat, "; ".join(reasons)))
    else:
        obvious_unrelated.append((r["pair_id"], r["scenario_id"], sname, cat))

print(f"Total Hard Negatives Audited: {len(hdn_full)}")
print(f"  - Obvious Unrelated Negatives: {len(obvious_unrelated)} ({len(obvious_unrelated)/75*100:.1f}%)")
print(f"  - Potentially Confusable Negatives: {len(confusable)} ({len(confusable)/75*100:.1f}%)")
print(f"  - Insufficient Information: {len(insufficient_info)} ({len(insufficient_info)/75*100:.1f}%)")

print("\n--- Examples of Potentially Confusable Negatives ---")
for p_id, scen_id, sname, cat, reason in confusable[:10]:
    print(f"[{p_id}] ({scen_id}): {sname}")
    print(f"   Category: {cat} | Reason: {reason}")



# 3. ANNOTATION INFORMATION SUFFICIENCY AUDIT
print("\n" + "=" * 80)
print("3. ANNOTATION INFORMATION SUFFICIENCY AUDIT")
print("=" * 80)
print("Null values in Unlabeled Export:")
print(unlabeled.isnull().sum())

# Text length distributions in blind export
print("\nText lengths in Unlabeled Export:")
for col in ["query_text", "scheme_name", "scheme_category", "scheme_description", "scheme_benefits", "scheme_eligibility"]:
    lens = unlabeled[col].astype(str).str.len()
    print(f"  {col:20s}: Min = {lens.min():4d}, Median = {lens.median():4.0f}, Mean = {lens.mean():5.1f}, Max = {lens.max():4d}, Count < 30 chars = {(lens < 30).sum()}")

# Identify schemes with very short or missing description/benefits
short_info = unlabeled[(unlabeled["scheme_description"].astype(str).str.len() < 50) & (unlabeled["scheme_benefits"].astype(str).str.len() < 50)]
print(f"\nPairs with short description AND short benefits (< 50 chars each): {len(short_info)}")
if len(short_info) > 0:
    for idx, r in short_info.head(5).iterrows():
        print(f"  [{r['pair_id']}] Scheme {r['scheme_id']}: {r['scheme_name']}")
        print(f"    Desc: {r['scheme_description']}")
        print(f"    Benefits: {r['scheme_benefits']}")
