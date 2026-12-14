# Smart Benefit AI — Project II Review 1 Readiness Report

**Audit Date:** December 14, 2026 (`Review 1 Date: December 15, 2026`)  
**Verdict:** **READY FOR REVIEW 1 DEMONSTRATION (WITH CRITICAL DEMO SAFEGUARDS NOTED BELOW)**

---

## 1. Executive Summary

- **30% Phase-II Milestone Met & Exceeded:** Beyond the working Phase-I Spring Boot + React + MySQL + OCR + AIBERA foundation, the project already has a verified **2-page PDF report generator (`PdfReportService`) + UI download**, hardened canonical document/enrollment verification, an **offline `4,703 × 384` dense embedding index (`all-MiniLM-L6-v2`)**, an **isolated offline FastAPI microservice (`port 8000`)**, **Benchmark V2 (`500` pairs / `50`-pair pilot)**, **offline ML training/audit pipelines** (`LightGBM`, `RandomForest`, `XGBoost`, `IsolationForest`), and full **`Exp4+LexFallback`** jurisdiction-aware semantic retrieval integration in `SchemeRecommendationService`.
- **Exp4+LexFallback Production Integration Status:** **CODE-COMPLETE & VERIFIED (`121/121` Java tests, `11/11` Python FastAPI tests, live `4,703`-scheme E2E verified)**. Per safety governance, the committed runtime flag stays **`app.ml.enabled=false`** (`application.properties:18`), so standard `start.bat` launches deterministic **`LEXICAL_FALLBACK` + AIBERA**, while passing `--app.ml.enabled=true` activates live **`HYBRID_SEMANTIC`** alongside FastAPI `:8000`.

---

## 2. Live Service Startup & Build Verification Matrix

| Component | Port / Path | Startup / Build Verification | Result |
| :--- | :---: | :--- | :---: |
| **MySQL Database** | `localhost:3306` (`beneficiary_system_v2`) | Queried live: `4,703` schemes (`4,691` IMPORTED, `12` MANUAL), `126` historical workflows, `156` docs, `625` workflow-scheme links. | **RUNNING & HEALTHY** |
| **Python FastAPI Semantic Service** | `127.0.0.1:8000` (`ml-engine/service/app.py`) | Started live via `uvicorn`; `/api/v1/health` ready in **`9.66 s`** (`embeddingCount=4703`, `dim=384`, `offlineLoaded=true`). | **VERIFIED & READY** |
| **Spring Boot Backend JAR** | `localhost:8080` (`beneficiary-system-v2-0.0.1-SNAPSHOT.jar`) | Started live in **`14.81 s`** (`GEMINI_API_KEY` env confirmed set, length `53`). Tested both default (`app.ml.enabled=false`) and semantic (`--app.ml.enabled=true`). | **VERIFIED & READY** |
| **React 19 + Vite 8 Frontend** | `localhost:8443` (`frontend/`) | `npm run build` passed in **`783 ms`**; live Vite dev server started in **`2.89 s`**, serving HTML (`HTTP 200`) & `/api/schemes` proxy (`HTTP 200`, `4,703` rows). | **VERIFIED & READY** |
| **Tesseract OCR + PDFBox 3.0.8** | `C:\Program Files\Tesseract-OCR\tesseract.exe` | `tesseract v5.4.0.20240606` verified; live multipart PDF uploads extracted Aadhaar, Income Cert, and Student Cert cleanly without mocks. | **VERIFIED & READY** |

---

## 3. Critical Blockers & Demo Pitfalls Found (Audit First — Do Not Ignore!)

> [!WARNING]
> Address or work around these **4 concrete issues** during tomorrow's live presentation:

1. **CRITICAL MYSQL SCHEMA LIMIT (`beneficiary_workflows.raw_need` & `intent_json` = `TINYTEXT`):**
   - **Verified Evidence:** `DESCRIBE beneficiary_workflows` shows `raw_need` and `intent_json` are `tinytext` (**255-byte limit**), even though `BeneficiaryWorkflow.java` declares `@Lob` (`hibernate.ddl-auto=update` does not alter existing `tinytext` columns).
   - **Impact:** Any verbose citizen query generating `> 255` characters of `intent_json` (~14+ unique keywords) throws **`HTTP 500 DataIntegrityViolationException: Data too long for column 'intent_json'`**.
   - **Mitigation for Tomorrow's Demo:** Use concise 8–15 word natural-language need statements (such as the verified prompts in `REVIEW_1_DEMONSTRATION_GUIDE.md`). Wait for approval before running `ALTER TABLE beneficiary_workflows MODIFY raw_need LONGTEXT, MODIFY intent_json LONGTEXT;`.

2. **LIVE DEMO FILE TRAP IN `TC1_Eligible_Student/` FOLDER:**
   - **Verified Evidence:** `test-documents/TC1_Eligible_Student/` contains **5 files**: `1_aadhaar.pdf`, `2_income_certificate.pdf`, `3_student_certificate.pdf` (identity: **Ananya Testperson**), PLUS `Tamil Nadu Family Income Certificate.png` and `Tamil Nadu Higher Secondary Mark Sheet.png` (belonging to **Mahitha K**!).
   - **Impact:** Uploading ALL 5 files from that folder into Scenario 1 triggers an unintended **identity conflict (`MANUAL_REVIEW`)** instead of **`ELIGIBLE`**.
   - **Mitigation:** Upload **strictly the 3 numbered PDFs** (`1_aadhaar.pdf`, `2_income_certificate.pdf`, `3_student_certificate.pdf`) for Scenario 1 (`ELIGIBLE`).

3. **SCHEME SELECTION DIFFERENCE BETWEEN `start.bat` (`app.ml.enabled=false`) AND `--app.ml.enabled=true` FOR `TC1` PROMPT:**
   - **Verified Live:** Under default `start.bat` (`app.ml.enabled=false`), `"I am a student from Tamil Nadu and need financial help for my college education"` returns `National Scholarship Scheme` (`#4`, `id=4693`). Under **`--app.ml.enabled=true`**, that Tamil-Nadu-specific query ranks state/specialized Tamil Nadu/worker scholarships (`1265, 3963, 1428, 2886, 3207`) above `National Scholarship Scheme`, so `4693` is NOT in Top-5!
   - **Clean Workaround (Works in BOTH Modes!):** Use **`"I need a student scholarship"`** for **Scenario 1 (`TC1`), Scenario 2 (`TC3`), and Scenario 3 (`TC5`)** — live tests confirm **`National Scholarship Scheme` (`id=4693`) ranks `#1`** in BOTH `app.ml.enabled=false` and `--app.ml.enabled=true` modes! Use `"I am a farmer in Tamil Nadu looking for crop insurance and agriculture support"` to showcase `HYBRID_SEMANTIC` ranking `Crop Insurance Scheme (PMFBY) - Tamil Nadu` (`4699`) at `#1`.

4. **`NeedInput.tsx` & `EligibilityResult.tsx` Minor UI Labels:**
   - `NeedInput.tsx:53` displays `"Step 1 of 8"` while `WorkflowShell.tsx` shows a 6-step bar; `EligibilityResult.tsx:411` shows red `"✕ Does Not Meet Requirement"` on unmet `INSUFFICIENT_INFORMATION` items (the downloadable PDF distinguishes pending vs missing cleanly); `Workflow 59` / historical scheme `3278` (PM-USP) requires actual college enrollment proof vs Class 12 marksheet, whereas `National Scholarship Scheme` (`4693`) accepts `3_student_certificate.pdf`.

---

## 4. Browser URLs for Tomorrow's Review

| Interface / Tool | URL | Notes |
| :--- | :--- | :--- |
| **Citizen Application Home** | `http://localhost:8443` | Landing page & navigation |
| **Citizen Live Demo Dashboard** | `http://localhost:8443/dashboard` | **Primary URL for all 3 live demo flows** |
| **Public Scheme Catalog (4,703 schemes)** | `http://localhost:8443/schemes` | Search/browse seeded MySQL catalog |
| **Moderator / Admin Dashboard** | `http://localhost:8443/admin` | Catalog stats & CSV import view |
| **Backend Swagger / OpenAPI UI** | `http://localhost:8080/swagger-ui/index.html` | Interactive backend endpoint inspection |
| **FastAPI Semantic Health (when running)** | `http://127.0.0.1:8000/api/v1/health` | Reports `status="UP"`, `embeddingCount=4703`, `dim=384` |
