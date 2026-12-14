import json
import urllib.request

print("="*60)
print("PHASE 5: AIBERA ELIGIBILITY ENGINE EVALUATION")
print("="*60)

# Helper function to evaluate eligibility
def evaluate_workflow(wf_id):
    req = urllib.request.Request(
        f"http://localhost:8080/api/workflows/{wf_id}/eligibility/evaluate",
        data=b"",
        headers={"Content-Type": "application/json"}
    )
    with urllib.request.urlopen(req) as resp:
        return resp.status, json.loads(resp.read().decode())

# Test 1: Workflow 59 (Fresh college student, ₹120,000 income, PM-USP scheme 3278)
print("\n--- 1. Evaluating Workflow 59 (Target: ELIGIBLE) ---")
status, res_59 = evaluate_workflow(59)
print(f"HTTP Status: {status}")
print(f"Eligibility Status: {res_59.get('status')}")
print(f"Summary Message: {res_59.get('message')}")
print("Criteria Evaluation Breakdown:")
for c in res_59.get("criteria", []):
    print(f"  [{'✓' if c.get('matched') else '✕'}] {c.get('criterion')}: Your='{c.get('yourValue')}', Expected='{c.get('requiredValue')}' -> {c.get('explanation')}")

assert res_59.get("status") == "ELIGIBLE", f"Expected ELIGIBLE, got {res_59.get('status')}"
print(">> Check 1 (Workflow 59 Eligible under PM-USP rules): PASS")

# Test 2: Workflow 64 (Identity Conflict -> MANUAL_REVIEW)
print("\n--- 2. Evaluating Workflow 64 (Identity Conflict -> Target: MANUAL_REVIEW) ---")
status, res_64 = evaluate_workflow(64)
print(f"HTTP Status: {status}")
print(f"Eligibility Status: {res_64.get('status')}")
print(f"Summary Message: {res_64.get('message')}")
print(f"Conflict Detected: {res_64.get('conflictDetected')}")
assert res_64.get("status") == "MANUAL_REVIEW", f"Expected MANUAL_REVIEW, got {res_64.get('status')}"
print(">> Check 2 (Conflict Case safely routed to MANUAL_REVIEW): PASS")

# Test 3: Insufficient Information / Missing Documents Case
print("\n--- 3. Evaluating Workflow with Missing Mandatory Documents (Target: INSUFFICIENT_INFORMATION) ---")
create_req = urllib.request.Request(
    "http://localhost:8080/api/workflows",
    data=json.dumps({"need": "I am a student needing scholarship support"}).encode(),
    headers={"Content-Type": "application/json"}
)
with urllib.request.urlopen(create_req) as resp:
    wf = json.loads(resp.read().decode())
    missing_wf_id = wf["id"]

# Select scheme 3278
select_req = urllib.request.Request(
    f"http://localhost:8080/api/workflows/{missing_wf_id}/schemes/3278/select",
    data=b"",
    headers={"Content-Type": "application/json"}
)
urllib.request.urlopen(select_req)

# Evaluate without uploading any documents
status, res_missing = evaluate_workflow(missing_wf_id)
print(f"HTTP Status: {status}")
print(f"Eligibility Status: {res_missing.get('status')}")
print(f"Summary Message: {res_missing.get('message')}")
print(f"Missing Fields: {res_missing.get('missingFields')}")
assert res_missing.get("status") in ["INSUFFICIENT_INFORMATION", "INELIGIBLE"], f"Expected INSUFFICIENT_INFORMATION or INELIGIBLE, got {res_missing.get('status')}"
print(">> Check 3 (Missing Information Handling): PASS")

print("\n" + "="*60)
print("PHASE 5 ALL CHECKS: PASS [PASS]")
print("="*60)
