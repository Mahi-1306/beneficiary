import urllib.request
import json

print("="*60)
print("PHASE 2: WORKFLOW 59 & REQUIREMENTS VERIFICATION")
print("="*60)

# 1. GET /api/workflows/59
print("\n--- 1. Inspecting GET /api/workflows/59 ---")
req = urllib.request.Request("http://localhost:8080/api/workflows/59")
with urllib.request.urlopen(req) as resp:
    assert resp.status == 200, f"Expected 200 but got {resp.status}"
    wf_data = json.loads(resp.read().decode())

print(f"Workflow ID: {wf_data.get('workflow', {}).get('id')}")
print(f"Raw Need: {wf_data.get('workflow', {}).get('rawNeed')}")
print(f"Status: {wf_data.get('workflow', {}).get('status')}")

selected_scheme = wf_data.get("selectedScheme")
assert selected_scheme is not None, "ASSERTION FAILED: selectedScheme is None"
print(f"Selected Scheme ID: {selected_scheme.get('id')}")
print(f"Selected Scheme Name: {selected_scheme.get('schemeName')}")
print(f"Selected Scheme Max Income: {selected_scheme.get('incomeMax')}")
print(f"Selected Scheme Official Link: {selected_scheme.get('officialLink')}")
print(f"Selected Scheme Application URL: {selected_scheme.get('applicationUrl')}")

assert selected_scheme.get('id') == 3278, f"Expected scheme 3278, got {selected_scheme.get('id')}"
print(">> Check 1 (Selected Scheme is PM-USP 3278): PASS")

# 2. GET /api/workflows/59/requirements
print("\n--- 2. Inspecting GET /api/workflows/59/requirements ---")
req = urllib.request.Request("http://localhost:8080/api/workflows/59/requirements")
with urllib.request.urlopen(req) as resp:
    assert resp.status == 200, f"Expected 200 but got {resp.status}"
    requirements = json.loads(resp.read().decode())

print(f"Total Requirements Returned: {len(requirements)}")
for r in requirements:
    print(f"  - {r.get('documentType')} | Label: {r.get('label')} | Mandatory: {r.get('mandatory')} | Type: {r.get('requirementType')} | Desc: {r.get('conditionDescription')}")

req_map = {r["documentType"]: r for r in requirements}

# Assertions
assert "MARKSHEET_12TH" in req_map, "ASSERTION FAILED: MARKSHEET_12TH missing"
assert req_map["MARKSHEET_12TH"]["mandatory"] is True, "ASSERTION FAILED: MARKSHEET_12TH mandatory != True"
assert req_map["MARKSHEET_12TH"]["requirementType"] == "MANDATORY", "ASSERTION FAILED: MARKSHEET_12TH requirementType != MANDATORY"
print(">> Check 2 (Class 12 Marksheet is MANDATORY): PASS")

assert "INCOME_CERTIFICATE" in req_map, "ASSERTION FAILED: INCOME_CERTIFICATE missing"
assert req_map["INCOME_CERTIFICATE"]["mandatory"] is True, "ASSERTION FAILED: INCOME_CERTIFICATE mandatory != True"
assert req_map["INCOME_CERTIFICATE"]["requirementType"] == "MANDATORY", "ASSERTION FAILED: INCOME_CERTIFICATE requirementType != MANDATORY"
print(">> Check 3 (Family Income Certificate is MANDATORY): PASS")

assert "CASTE_CERTIFICATE" in req_map, "ASSERTION FAILED: CASTE_CERTIFICATE missing"
assert req_map["CASTE_CERTIFICATE"]["mandatory"] is False, "ASSERTION FAILED: CASTE_CERTIFICATE mandatory != False"
assert req_map["CASTE_CERTIFICATE"]["requirementType"] == "CONDITIONAL", "ASSERTION FAILED: CASTE_CERTIFICATE requirementType != CONDITIONAL"
print(">> Check 4 (Category/Caste Certificate is CONDITIONAL): PASS")

assert "DISABILITY_CERTIFICATE" in req_map, "ASSERTION FAILED: DISABILITY_CERTIFICATE missing"
assert req_map["DISABILITY_CERTIFICATE"]["mandatory"] is False, "ASSERTION FAILED: DISABILITY_CERTIFICATE mandatory != False"
assert req_map["DISABILITY_CERTIFICATE"]["requirementType"] == "CONDITIONAL", "ASSERTION FAILED: DISABILITY_CERTIFICATE requirementType != CONDITIONAL"
print(">> Check 5 (Disability Certificate is CONDITIONAL): PASS")

assert "PREVIOUS_YEAR_MARKSHEET" not in req_map, "ASSERTION FAILED: PREVIOUS_YEAR_MARKSHEET should not be in fresh applicant requirements"
print(">> Check 6 (Previous Year Marksheet excluded for fresh applicants): PASS")

print("\n" + "="*60)
print("PHASE 2 ALL CHECKS: PASS [PASS]")
print("="*60)
