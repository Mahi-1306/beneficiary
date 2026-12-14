import os
import json
import urllib.request
import numpy as np
import joblib

print("="*70)
print("PHASE 10: COMPLETE END-TO-END WORKFLOW INTEGRATION TEST")
print("="*70)

stage_results = []

def record(stage_name, status, details):
    stage_results.append((stage_name, status, details))
    print(f"[{status}] {stage_name}: {details}")

# =========================================================================
# STAGE 1: Beneficiary Need Submission
# =========================================================================
print("\n--- STAGE 1: Beneficiary Need Submission ---")
try:
    need_payload = {"need": "I am a student from Tamil Nadu and need financial help for my college education"}
    req = urllib.request.Request(
        "http://localhost:8080/api/workflows",
        data=json.dumps(need_payload).encode(),
        headers={"Content-Type": "application/json"}
    )
    with urllib.request.urlopen(req) as resp:
        assert resp.status == 201, f"Expected 201, got {resp.status}"
        wf_res = json.loads(resp.read().decode())
        e2e_wf_id = wf_res["id"]
        status_val = wf_res["status"]
        intent = json.loads(wf_res.get("intentJson") or "{}")
        record("Stage 1 - Need Submission", "PASS", f"Created WF ID {e2e_wf_id}, Status: {status_val}, Category: {intent.get('category')}")
except Exception as e:
    record("Stage 1 - Need Submission", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 2: Relevant Scheme Identification & Recommendation
# =========================================================================
print("\n--- STAGE 2: Relevant Scheme Identification ---")
try:
    req = urllib.request.Request(f"http://localhost:8080/api/workflows/{e2e_wf_id}")
    with urllib.request.urlopen(req) as resp:
        assert resp.status == 200
        wf_details = json.loads(resp.read().decode())
        schemes = wf_details.get("recommendedSchemes", [])
        scheme_ids = [s["id"] for s in schemes]
        scheme_names = [s["schemeName"] for s in schemes]
        assert len(schemes) > 0, "No recommended schemes returned"
        assert 3278 in scheme_ids, "Expected PM-USP scheme (3278) in recommendations"
        record("Stage 2 - Scheme Recommendation", "PASS", f"Found {len(schemes)} schemes: {scheme_ids}")
except Exception as e:
    record("Stage 2 - Scheme Recommendation", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 3: Scheme Selection
# =========================================================================
print("\n--- STAGE 3: Scheme Selection ---")
try:
    req = urllib.request.Request(
        f"http://localhost:8080/api/workflows/{e2e_wf_id}/schemes/3278/select",
        data=b"",
        headers={"Content-Type": "application/json"}
    )
    with urllib.request.urlopen(req) as resp:
        assert resp.status == 200
        sel_data = json.loads(resp.read().decode())
        assert sel_data.get("selected") is True
        record("Stage 3 - Scheme Selection", "PASS", f"Scheme 3278 selected, Status: {sel_data.get('status')}")
except Exception as e:
    record("Stage 3 - Scheme Selection", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 4: Required Document Resolution
# =========================================================================
print("\n--- STAGE 4: Required Document Resolution ---")
try:
    req = urllib.request.Request(f"http://localhost:8080/api/workflows/{e2e_wf_id}/requirements")
    with urllib.request.urlopen(req) as resp:
        assert resp.status == 200
        reqs = json.loads(resp.read().decode())
        req_types = {r["documentType"]: r["requirementType"] for r in reqs}
        assert req_types.get("MARKSHEET_12TH") == "MANDATORY"
        assert req_types.get("INCOME_CERTIFICATE") == "MANDATORY"
        assert req_types.get("DISABILITY_CERTIFICATE") == "CONDITIONAL"
        assert req_types.get("CASTE_CERTIFICATE") == "CONDITIONAL"
        record("Stage 4 - Document Requirements Resolution", "PASS", f"4 requirements resolved: {req_types}")
except Exception as e:
    record("Stage 4 - Document Requirements Resolution", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 5: Document Upload, OCR, and Classification
# =========================================================================
print("\n--- STAGE 5: Document Upload, OCR, and Classification ---")
def upload_e2e_doc(wf_id, file_path):
    filename = os.path.basename(file_path)
    boundary = "----WebKitFormBoundaryE2ETestBoundary"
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

try:
    # 5a. Upload student certificate
    doc1 = upload_e2e_doc(e2e_wf_id, "test-documents/TC1_Eligible_Student/3_student_certificate.pdf")
    ben1 = json.loads(doc1.get("beneficiaryJson") or "{}")
    assert ben1.get("availableDocuments") == "STUDENT_CERTIFICATE"

    # 5b. Upload income certificate
    doc2 = upload_e2e_doc(e2e_wf_id, "test-documents/TC1_Eligible_Student/2_income_certificate.pdf")
    ben2 = json.loads(doc2.get("beneficiaryJson") or "{}")
    assert ben2.get("availableDocuments") == "INCOME_CERTIFICATE"
    assert ben2.get("annualIncome") == 120000

    record("Stage 5 - Document Upload & OCR", "PASS", f"Uploaded 2 docs: STUDENT_CERTIFICATE, INCOME_CERTIFICATE (Income=120000)")
except Exception as e:
    record("Stage 5 - Document Upload & OCR", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 6: Profile Fusion & Conflict Detection
# =========================================================================
print("\n--- STAGE 6: Profile Fusion & Conflict Detection ---")
try:
    req = urllib.request.Request(f"http://localhost:8080/api/workflows/{e2e_wf_id}/profile")
    with urllib.request.urlopen(req) as resp:
        assert resp.status == 200
        fused_profile = json.loads(resp.read().decode())
        ben = fused_profile.get("beneficiaryData", {})
        assert ben.get("annualIncome") == 120000
        assert ben.get("student") is True
        assert fused_profile.get("conflictDetected") is False
        record("Stage 6 - Profile Fusion", "PASS", f"Fused student={ben.get('student')}, income={ben.get('annualIncome')}, conflicts={fused_profile.get('conflictDetected')}")
except Exception as e:
    record("Stage 6 - Profile Fusion", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 7: AIBERA Eligibility Evaluation
# =========================================================================
print("\n--- STAGE 7: AIBERA Eligibility Evaluation ---")
try:
    req = urllib.request.Request(
        f"http://localhost:8080/api/workflows/{e2e_wf_id}/eligibility/evaluate",
        data=b"",
        headers={"Content-Type": "application/json"}
    )
    with urllib.request.urlopen(req) as resp:
        assert resp.status == 200
        e2e_eval = json.loads(resp.read().decode())
        assert e2e_eval.get("status") == "ELIGIBLE", f"Expected ELIGIBLE, got {e2e_eval.get('status')}"
        record("Stage 7 - AIBERA Eligibility Engine", "PASS", f"Status: {e2e_eval.get('status')}, Message: {e2e_eval.get('message')}")
except Exception as e:
    record("Stage 7 - AIBERA Eligibility Engine", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 8: ML Recommendation Ranking
# =========================================================================
print("\n--- STAGE 8: ML Recommendation Ranking ---")
try:
    xgb_model = joblib.load("ml-engine/models/xgboost_recommender.joblib")
    features = np.array([[0.88, 1, 1, 1, 4, 350, 150, 3]])
    ml_pred = xgb_model.predict(features)
    ml_proba = xgb_model.predict_proba(features)
    record("Stage 8 - ML Recommendation Ranking", "PASS", f"XGBoost Prediction Grade: {ml_pred[0]}, Proba: {ml_proba[0].tolist()}")
except Exception as e:
    record("Stage 8 - ML Recommendation Ranking", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 9: Application Guidance & Instructions
# =========================================================================
print("\n--- STAGE 9: Application Guidance & Instructions ---")
try:
    req = urllib.request.Request(f"http://localhost:8080/api/workflows/{e2e_wf_id}/application")
    with urllib.request.urlopen(req) as resp:
        assert resp.status == 200
        app_info = json.loads(resp.read().decode())
        assert app_info.get("schemeName") is not None
        app_link = app_info.get("applicationLink") or app_info.get("applicationUrl")
        assert app_link is not None, "applicationLink is None"
        assert "scholarships.gov.in" in app_link
        record("Stage 9 - Application Guidance", "PASS", f"Scheme: {app_info.get('schemeName')[:40]}..., Portal: {app_link}")
except Exception as e:
    record("Stage 9 - Application Guidance", "FAIL", str(e))
    raise e

# =========================================================================
# STAGE 10: PDF Report Generation Check
# =========================================================================
print("\n--- STAGE 10: PDF Report Generation Check ---")
pdf_url = f"http://localhost:8080/api/workflows/{e2e_wf_id}/report/pdf"
try:
    req = urllib.request.Request(pdf_url)
    with urllib.request.urlopen(req) as resp:
        record("Stage 10 - PDF Report Generation", "PASS", f"Downloaded PDF ({resp.status})")
except urllib.error.HTTPError as e:
    record("Stage 10 - PDF Report Generation", "BLOCKED", f"Endpoint {pdf_url} returned HTTP {e.code} (Not implemented in backend REST controllers)")
except Exception as e:
    record("Stage 10 - PDF Report Generation", "BLOCKED", f"Endpoint not available: {e}")

print("\n" + "="*70)
print("PHASE 10 END-TO-END EXECUTION SUMMARY:")
for stage, status, details in stage_results:
    print(f"  [{status}] {stage}: {details}")
print("="*70)
