import os
import json
import urllib.request

print("="*60)
print("PHASE 4: PROFILE FUSION & CONFLICT DETECTION VERIFICATION")
print("="*60)

# 1. Profile Fusion for Workflow 59
print("\n--- 1. Profile Fusion on Workflow 59 (Multi-document fusion) ---")
req = urllib.request.Request("http://localhost:8080/api/workflows/59/profile")
with urllib.request.urlopen(req) as resp:
    assert resp.status == 200, f"Expected 200, got {resp.status}"
    profile_59 = json.loads(resp.read().decode())

print(f"Profile 59 Response:\n{json.dumps(profile_59, indent=2)}")

ben_59 = profile_59.get("beneficiaryData", {})
assert ben_59.get("annualIncome") == 120000, f"Expected annualIncome 120000, got {ben_59.get('annualIncome')}"
assert ben_59.get("student") is True, f"Expected student True, got {ben_59.get('student')}"
assert "INCOME_CERTIFICATE" in ben_59.get("availableDocuments", ""), f"Missing INCOME_CERTIFICATE in availableDocuments"
assert "MARKSHEET_12TH" in ben_59.get("availableDocuments", ""), f"Missing MARKSHEET_12TH in availableDocuments"
print(">> Check 1 (Workflow 59 Multi-Document Profile Fusion): PASS")

# 2. Conflict Detection Test using TC3 (Aadhaar Mahitha + Student Cert Ananya)
print("\n--- 2. Identity Conflict Detection on Isolated Test Workflow ---")

# Create isolated workflow
create_req = urllib.request.Request(
    "http://localhost:8080/api/workflows",
    data=json.dumps({"need": "I am a student needing financial scholarship"}).encode(),
    headers={"Content-Type": "application/json"}
)
with urllib.request.urlopen(create_req) as resp:
    wf = json.loads(resp.read().decode())
    conflict_wf_id = wf["id"]
    print(f"Created isolated conflict test workflow ID: {conflict_wf_id}")

# Select scheme 3278
select_req = urllib.request.Request(
    f"http://localhost:8080/api/workflows/{conflict_wf_id}/schemes/3278/select",
    data=b"",
    headers={"Content-Type": "application/json"}
)
urllib.request.urlopen(select_req)

def upload_file_conflict(wf_id, file_path):
    filename = os.path.basename(file_path)
    boundary = "----WebKitFormBoundary7MA4YWxkTrZu0gW"
    with open(file_path, "rb") as f:
        file_bytes = f.read()

    body = (
        f"--{boundary}\r\n"
        f'Content-Disposition: form-data; name="file"; filename="{filename}"\r\n'
        f"Content-Type: application/pdf\r\n\r\n"
    ).encode() + file_bytes + f"\r\n--{boundary}--\r\n".encode()

    req = urllib.request.Request(
        f"http://localhost:8080/api/documents/upload?workflowId={wf_id}",
        data=body,
        headers={"Content-Type": f"multipart/form-data; boundary={boundary}"}
    )
    with urllib.request.urlopen(req) as resp:
        return json.loads(resp.read().decode())

# Upload doc 1: 1_aadhaar_mahitha.pdf
doc1 = upload_file_conflict(conflict_wf_id, "test-documents/TC3_Identity_Conflict_ManualReview/1_aadhaar_mahitha.pdf")
print(f"Uploaded Doc 1 (Aadhaar Mahitha): {doc1.get('fileName')}")

# Upload doc 2: 2_student_cert_ananya.pdf
doc2 = upload_file_conflict(conflict_wf_id, "test-documents/TC3_Identity_Conflict_ManualReview/2_student_cert_ananya.pdf")
print(f"Uploaded Doc 2 (Student Cert Ananya): {doc2.get('fileName')}")

# Query fused profile for conflict_wf_id
profile_req = urllib.request.Request(f"http://localhost:8080/api/workflows/{conflict_wf_id}/profile")
with urllib.request.urlopen(profile_req) as resp:
    conflict_profile = json.loads(resp.read().decode())

print(f"\nConflict Profile Output:\n{json.dumps(conflict_profile, indent=2)}")

conflict_detected = conflict_profile.get("conflictDetected")
conflicts = conflict_profile.get("conflicts", [])
print(f"Conflict Detected: {conflict_detected}")
print(f"Conflicts List: {conflicts}")

assert conflict_detected is True, f"ASSERTION FAILED: Expected conflictDetected=True, got {conflict_detected}"
assert len(conflicts) > 0, "ASSERTION FAILED: Expected at least 1 conflict field"
print(">> Check 2 (Cross-Document Name Conflict Detection): PASS")

print("\n" + "="*60)
print("PHASE 4 ALL CHECKS: PASS [PASS]")
print("="*60)
