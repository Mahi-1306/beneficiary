import os
import sys
import json
import urllib.request
import mysql.connector

print("="*60)
print("PHASE 1: SERVER & ENVIRONMENT VERIFICATION")
print("="*60)

# 1. Backend Port 8080 Check
print("\n--- 1. Spring Boot Backend (Port 8080) ---")
try:
    with urllib.request.urlopen("http://localhost:8080/api/schemes", timeout=5) as resp:
        print(f"GET http://localhost:8080/api/schemes -> Status {resp.status}")
        data = json.loads(resp.read().decode())
        print(f"Schemes count returned: {len(data)}")
        backend_status = "PASS"
except Exception as e:
    print(f"Backend Check Failed: {e}")
    backend_status = "FAIL"

# 2. Frontend Port 8443 Check
print("\n--- 2. React + Vite Frontend (Port 8443) ---")
try:
    with urllib.request.urlopen("http://localhost:8443/", timeout=5) as resp:
        print(f"GET http://localhost:8443/ -> Status {resp.status}")
        content = resp.read().decode()[:200]
        print(f"Frontend HTML snippet: {content.strip()}")
        frontend_status = "PASS"
except Exception as e:
    print(f"Frontend Check Failed: {e}")
    frontend_status = "FAIL"

# 3. MySQL Connectivity
print("\n--- 3. MySQL Database Connectivity ---")
try:
    conn = mysql.connector.connect(host='localhost', user='root', password='root', database='beneficiary_system_v2')
    cur = conn.cursor(dictionary=True)
    cur.execute("SELECT DATABASE() AS current_db")
    db_res = cur.fetchone()
    print(f"Connected to database: {db_res['current_db']}")
    cur.execute("SELECT COUNT(*) AS total_schemes FROM government_schemes")
    scheme_cnt = cur.fetchone()
    print(f"Total schemes in government_schemes: {scheme_cnt['total_schemes']}")
    cur.execute("SELECT COUNT(*) AS total_workflows FROM beneficiary_workflows")
    wf_cnt = cur.fetchone()
    print(f"Total workflows in beneficiary_workflows: {wf_cnt['total_workflows']}")
    cur.execute("SELECT COUNT(*) AS total_docs FROM documents")
    doc_cnt = cur.fetchone()
    print(f"Total documents in documents: {doc_cnt['total_docs']}")
    mysql_status = "PASS"
    conn.close()
except Exception as e:
    print(f"MySQL Check Failed: {e}")
    mysql_status = "FAIL"

# 4. ML Engine Artifacts Check
print("\n--- 4. ML Engine Model Artifacts in ml-engine/models/ ---")
expected_models = [
    "lightgbm_ranker_hybrid.joblib",
    "lightgbm_ranker_residual.joblib",
    "preprocessing_pipeline.joblib",
    "feature_names.json",
    "xgboost_recommender.joblib",
    "random_forest_recommender.joblib",
    "isolation_forest_anomaly_detector.joblib",
    "model2_recommender_metadata.json",
    "model3_anomaly_metadata.json",
]

model_dir = "ml-engine/models"
missing_models = []
for m in expected_models:
    path = os.path.join(model_dir, m)
    if os.path.exists(path):
        size = os.path.getsize(path)
        print(f"  [FOUND] {m} ({size:,} bytes)")
    else:
        print(f"  [MISSING] {m}")
        missing_models.append(m)

ml_artifacts_status = "PASS" if not missing_models else "FAIL"

# 5. Check Python dependencies (joblib, sklearn, xgboost, etc.)
print("\n--- 5. ML Python Dependencies ---")
try:
    import joblib
    import sklearn
    import xgboost
    print(f"joblib: {joblib.__version__}")
    print(f"scikit-learn: {sklearn.__version__}")
    print(f"xgboost: {xgboost.__version__}")
    deps_status = "PASS"
except Exception as e:
    print(f"Python Dependencies Check Failed: {e}")
    deps_status = "FAIL"

print("\n" + "="*60)
print(f"SUMMARY: Backend={backend_status}, Frontend={frontend_status}, MySQL={mysql_status}, ML_Artifacts={ml_artifacts_status}, Deps={deps_status}")
print("="*60)
