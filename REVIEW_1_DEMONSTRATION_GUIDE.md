# Smart Benefit AI — Project II Review 1 Live Demonstration Guide

**Prepared & Verified Live:** December 14, 2026 (`MySQL + FastAPI + Spring Boot + Vite Proxy + Real Tesseract OCR`)

---

## 1. Startup Commands

### Option A — Quick One-Click Launch (Default Safe Mode: `LEXICAL_FALLBACK + AIBERA`)
Double-click `start.bat` from `c:\Users\kmahi\OneDrive\Desktop\new project\`, OR run in PowerShell:
```powershell
cd "c:\Users\kmahi\OneDrive\Desktop\new project"
.\start.bat
```
Starts Spring Boot (`:8080`, `app.ml.enabled=false`) + React Vite (`:8443`) and opens the browser.

### Option B — Full Phase-II Hybrid Semantic AI Launch (Recommended if Demoing `HYBRID_SEMANTIC`)
Open **three PowerShell terminals** (ensure MySQL `MySQL80` is running on port `3306`):

**Terminal 1 — Offline FastAPI Semantic Service (`port 8000`):**
```powershell
cd "c:\Users\kmahi\OneDrive\Desktop\new project\ml-engine"
$env:USE_TF="0"; $env:TRANSFORMERS_NO_TF="1"; $env:HF_HUB_OFFLINE="1"; $env:TRANSFORMERS_OFFLINE="1"; $env:HF_HUB_DISABLE_TELEMETRY="1"
python -m uvicorn service.app:app --host 127.0.0.1 --port 8000
```

**Terminal 2 — Spring Boot Backend with Semantic Flag Enabled (`port 8080`):**
```powershell
cd "c:\Users\kmahi\OneDrive\Desktop\new project\backend"
java -jar target\beneficiary-system-v2-0.0.1-SNAPSHOT.jar --app.ml.enabled=true --app.ml.top-k=100 --app.ml.min-similarity=0.30
```

**Terminal 3 — React 19 + Vite 8 Frontend (`port 8443`):**
```powershell
cd "c:\Users\kmahi\OneDrive\Desktop\new project\frontend"
npm run dev
```

*(Note: Keep citizen need inputs concise at 6–15 words so MySQL `intent_json TINYTEXT` never truncates.)*

---

## 2. Browser URLs for Review 1

| Screen | URL | What to Show Reviewers |
| :--- | :--- | :--- |
| **Main Citizen Demo Flow** | `http://localhost:8443/dashboard` | Live 13-step end-to-end execution |
| **Landing Page** | `http://localhost:8443` | System overview & quick entry |
| **Scheme Catalog (4,703 schemes)** | `http://localhost:8443/schemes` | Searchable national & state catalog |
| **Moderator Dashboard** | `http://localhost:8443/admin` | Catalog stats (`4,703`) & bulk import UI |
| **Swagger API Reference** | `http://localhost:8080/swagger-ui/index.html` | Live REST endpoint documentation |
| **FastAPI Semantic Health (Option B)** | `http://127.0.0.1:8000/api/v1/health` | `embeddingCount: 4703`, `dim: 384`, `offlineLoaded: true` |

---

## 3. Three Reproducible Live Demonstration Scenarios (All Verified End-to-End)

Open **`http://localhost:8443/dashboard`** for each scenario:

### Scenario 1 — Eligible Beneficiary (`ELIGIBLE`)
- **Step 1 (Need Input):** Enter:
  > `I need a student scholarship`
  *(Works identically in **both** Option A and Option B, placing `National Scholarship Scheme` `#1`! Or in Option A only, `I am a student from Tamil Nadu and need financial help for my college education` returns it at `#4`.)*
- **Step 2 (Recommendation & Selection):** Select **`National Scholarship Scheme`** (`All India`).
- **Step 3 (Required Docs & Upload):** Upload **strictly these 3 PDFs** from `test-documents\TC1_Eligible_Student\`:
  1. `1_aadhaar.pdf`
  2. `2_income_certificate.pdf`
  3. `3_student_certificate.pdf`
  *(**Do NOT** include the `.png` files in that folder, which belong to a different test person.)*
- **Step 4 (Profile Fusion):** Shows `Ananya Testperson`, `Tamil Nadu`, Annual Income `₹1,20,000`, `student: true`, `conflictDetected: false`.
- **Step 5 (AIBERA Evaluation & PDF):** Status **`ELIGIBLE`**, message `"All applicable scheme criteria are satisfied."`, green explanations, working **View Application Guide →** (`https://scholarships.gov.in/`), and **Download Eligibility Report** (`SmartBenefitAI_Workflow_{id}.pdf`, `~71.7 KB`, 2 pages).

### Scenario 2 — Conflicting Documents (`MANUAL_REVIEW`)
- **Step 1:** Start a new workflow (`+ New Check`) at `http://localhost:8443/dashboard` and enter:
  > `I need a student scholarship`
- **Step 2:** Select **`National Scholarship Scheme`**.
- **Step 3:** Upload both files from `test-documents\TC3_Identity_Conflict_ManualReview\`:
  1. `1_aadhaar_mahitha.pdf`
  2. `2_student_cert_ananya.pdf`
- **Step 4:** Profile review flags cross-document identity conflict on `fullName` (`"Mahitha K"` from `AADHAAR` vs `"Ananya Testperson"` from `STUDENT_CERTIFICATE`).
- **Step 5:** AIBERA hard conflict gate outputs **`MANUAL_REVIEW`** (`"Conflicting beneficiary data requires manual review."`) and generates downloadable conflict audit PDF (`~71.8 KB`).

### Scenario 3 — Missing Information (`INSUFFICIENT_INFORMATION`)
- **Step 1:** Start a new workflow at `http://localhost:8443/dashboard` and enter:
  > `I need a student scholarship`
- **Step 2:** Select **`National Scholarship Scheme`**.
- **Step 3:** Upload the single file from `test-documents\TC5_Missing_Student_Doc_InsufficientInfo\`:
  1. `1_aadhaar_only.pdf`
- **Step 4–5:** AIBERA outputs **`INSUFFICIENT_INFORMATION`** (`missingFields: ["student", "documents"]`), listing missing `Family Income Certificate` & `Student / Bonafide Certificate`, provisional explanation bullets, and downloadable PDF report (`~71.7 KB`).

### Optional Quick Extras (30 Seconds Each)
- **Junk / Fraud File Rejection (`TC7`):** Upload `test-documents\TC7_Invalid_Junk_Document\supermarket_receipt_invalid.pdf` -> UI shows clean `HTTP 422` unrecognized document rejection.
- **Hybrid Semantic Agricultural Query (Option B running):** Enter `I am a farmer in Tamil Nadu looking for crop insurance and agriculture support` -> ranks **`Crop Insurance Scheme (PMFBY) - Tamil Nadu` (`#1`)** via `HYBRID_SEMANTIC`.
- **Live Outage Resilience Test (Option B running):** Stop FastAPI (`Ctrl+C` in Terminal 1) and run a new query -> Spring Boot seamlessly falls back to `LEXICAL_FALLBACK` with zero user-facing crash.
