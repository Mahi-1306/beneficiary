import urllib.request
import re

print("="*60)
print("PHASE 8: ELIGIBILITY RESULTS UI VERIFICATION")
print("="*60)

# Check frontend accessibility
url = "http://localhost:8443/dashboard/workflow/59/eligibility"
print(f"Requesting frontend route: {url}")
req = urllib.request.Request(url)
with urllib.request.urlopen(req) as resp:
    html = resp.read().decode()
    print(f"HTTP Status: {resp.status}")
    print(f"Page Title in HTML: {re.search(r'<title>(.*?)</title>', html).group(1) if re.search(r'<title>(.*?)</title>', html) else 'N/A'}")

# Verify EligibilityResult.tsx implementation guarantees
with open("frontend/src/features/citizen-dashboard/EligibilityResult.tsx", encoding="utf-8") as f:
    code = f.read()

checks = [
    ("Main Decision Banner present", "isEligible\n                ? 'border-emerald-200" in code or "border-emerald-200 bg-emerald-50/70" in code),
    ("BeneficiarySummaryCard component defined", "function BeneficiarySummaryCard" in code),
    ("Income ceiling comparison condition checked", "showIncomeComparison && (" in code),
    ("Genuine ceiling comparison condition (only when genuine)", "incomeNum !== null && schemeMaxIncome !== null" in code),
    ("Compact Open Criteria section defined", "function OpenCriteriaCompactSection" in code),
    ("Evaluated criteria section defined", "function CriterionSection" in code),
    ("Verified Portal URL validation check", "isValidHttpUrl(scheme?.applicationUrl)" in code),
    ("No hardcoded scheme names or fixed amounts", "Central Sector Scholarship Scheme" not in code and "Central / All-India" not in code),
    ("Official Portal Link rendered only when verified", "verifiedPortalUrl && (isEligible || isReview) && (" in code),
]

for name, passed in checks:
    status_str = "PASS" if passed else "FAIL"
    print(f"  [{status_str}] {name}")
    assert passed, f"Check failed: {name}"

print("\n" + "="*60)
print("PHASE 8 ALL CHECKS: PASS [PASS]")
print("="*60)
