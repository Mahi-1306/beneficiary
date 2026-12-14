# Smart Benefit AI — Review 1 Pre-Review Fixes & Verification Report

**Date:** December 14, 2026 (`Review 1 Date: December 15, 2026`)  
**Objective:** Resolve only targeted blockers ahead of Review 1 while preserving AIBERA eligibility logic, offline ML artifacts, government scheme records (`4,703`), and Benchmark V1/V2 annotations.

---

## 1. Files Modified & Created

### Modified Application Source Files
1. [BeneficiaryWorkflow.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/workflow/BeneficiaryWorkflow.java) — Mapped `rawNeed` with `columnDefinition = "TEXT"` and `intentJson` with `columnDefinition = "MEDIUMTEXT"` to stay synchronized with MySQL DDL.
2. [NeedInput.tsx](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/frontend/src/features/citizen-dashboard/NeedInput.tsx#L53) — Updated step label `"Step 1 of 8 — Describe your need"` to **`"Step 1 of 6 — Describe your need"`**, matching the 6 steps in [WorkflowShell.tsx](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/frontend/src/features/citizen-dashboard/WorkflowShell.tsx#L5-L12) (`Need`, `Schemes`, `Documents`, `Profile`, `Eligibility`, `Apply`, `currentStep` indices `0`–`5`).
3. [EligibilityResult.tsx](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/frontend/src/features/citizen-dashboard/EligibilityResult.tsx) — Split unmatched criteria cleanly during `INSUFFICIENT_INFORMATION` using `isPendingVerificationCriterion()`: missing/unverified evidence renders under amber **`Additional Information Required (Pending Verification)`** with pill **`⚠ Pending Verification`** instead of red **`✕ Does Not Meet Requirement`**. Preserved distinct UI states for `ELIGIBLE`, `INELIGIBLE`, `MANUAL_REVIEW`, and `INSUFFICIENT_INFORMATION` without modifying AIBERA backend rules.

### Created Demonstration Package
4. [REVIEW_1_DEMO/README.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/REVIEW_1_DEMO/README.md) and clean subfolders containing **strictly the 7 verified synthetic test PDFs** (`DEMO TEST DOCUMENT - FOR SOFTWARE TESTING ONLY`, placeholder Aadhaar `1234 5678 9012`, excluding unrelated PNG files from `TC1_Eligible_Student/`):
   - [1_Eligible_Student](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/REVIEW_1_DEMO/1_Eligible_Student): `1_aadhaar.pdf`, `2_income_certificate.pdf`, `3_student_certificate.pdf`
   - [2_Identity_Conflict](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/REVIEW_1_DEMO/2_Identity_Conflict): `1_aadhaar_mahitha.pdf`, `2_student_cert_ananya.pdf`
   - [3_Missing_Student_Evidence](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/REVIEW_1_DEMO/3_Missing_Student_Evidence): `1_aadhaar_only.pdf`
   - [4_Invalid_Supermarket_Receipt](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/REVIEW_1_DEMO/4_Invalid_Supermarket_Receipt): `supermarket_receipt_invalid.pdf`

---

## 2. Database Migration & Rollback Plan (`Fix 1`)

- **Pre-Migration Backup:** Exported original `SHOW CREATE TABLE beneficiary_workflows` DDL and all `126` existing workflow rows to `scratch/beneficiary_workflows_backup_20261214.json` prior to alteration.
- **Root Cause:** `beneficiary_workflows.raw_need` and `intent_json` were `tinytext NOT NULL` (`255`-byte cap), causing `MysqlDataTruncation` (`HTTP 500`) whenever long queries generated `intentJson > 255` bytes.
- **Non-Destructive Widening Executed (`InnoDB`, zero table drops):**
  ```sql
  ALTER TABLE beneficiary_workflows
    MODIFY COLUMN raw_need TEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
    MODIFY COLUMN intent_json MEDIUMTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL;
  ```
- **Verification:** Pre-migration rows = `126`; post-migration rows = **`126`** (`0` lost records, Workflow `59` intact); `government_schemes` untouched (`4,703` rows).
- **Rollback Instructions:**
  - If rolling back schema safely (assuming no rows > 255 bytes are kept):
    ```sql
    DELETE FROM workflow_schemes WHERE workflow_id IN (SELECT id FROM beneficiary_workflows WHERE OCTET_LENGTH(raw_need) > 255 OR OCTET_LENGTH(intent_json) > 255);
    DELETE FROM documents WHERE workflow_id IN (SELECT id FROM beneficiary_workflows WHERE OCTET_LENGTH(raw_need) > 255 OR OCTET_LENGTH(intent_json) > 255);
    DELETE FROM beneficiary_workflows WHERE OCTET_LENGTH(raw_need) > 255 OR OCTET_LENGTH(intent_json) > 255;
    ALTER TABLE beneficiary_workflows MODIFY COLUMN raw_need TINYTEXT NOT NULL, MODIFY COLUMN intent_json TINYTEXT NOT NULL;
    ```
  - Or restore from the pre-migration snapshot in `scratch/beneficiary_workflows_backup_20261214.json`.

---

## 3. Actual Verification & Test Results

| Verification Check | Target / Method | Measured Result |
| :--- | :--- | :--- |
| **Java Backend Tests & Package** | `mvn -f backend/pom.xml test package` | **`121 / 121` PASSED** (`0` failures, `0` errors, `0` skipped); freshly packaged `beneficiary-system-v2-0.0.1-SNAPSHOT.jar` |
| **FastAPI Service Tests** | `python -m unittest discover -s ml-engine/service/tests -v` | **`11 / 11` PASSED** |
| **Frontend TypeScript + Vite Build** | `.\node_modules\.bin\tsc --noEmit` + `npm run build` | **PASSED (`510` modules, `1.45 s`)**; bundle verified to contain `"Step 1 of 6"`, `"Pending Verification"`, `"Additional Information Required (Pending Verification)"`, and zero `"Step 1 of 8"` |
| **Short Query (`28` chars)** | `"I need a student scholarship"` (`--app.ml.enabled=true`) | `HTTP 201`, `intentJson = 185 B`, Top-1: `National Scholarship Scheme` |
| **Long Query (`90` chars, prev. HTTP 500)** | `"Small retail shop owner needing collateral free working capital business loan in Rajasthan"` | **`HTTP 201`**, `intentJson = 263 B` (`rawNeed` exact match persisted) |
| **Extra-Long Query (`488` chars)** | Multi-clause education/scholarship/housing/medical query | **`HTTP 201`**, `intentJson = 617 B`, Top-1: `National Scholarship Scheme` |
| **Unicode Query (`112` chars)** | `"தமிழ்நாடு கல்லூரி மாணவர் உதவித்தொகை — Need financial support for undergraduate college scholarship in Tamil Nadu"` | **`HTTP 201`**, `intentJson = 216 B`, exact UTF-8 Tamil + English persisted |
| **`REVIEW_1_DEMO` #1 (`1_Eligible_Student`)** | 3 numbered PDFs (`National Scholarship Scheme`) | **`ELIGIBLE`**, PDF `HTTP 200` (`71,825 B`, `%PDF-` valid) |
| **`REVIEW_1_DEMO` #2 (`2_Identity_Conflict`)** | `1_aadhaar_mahitha.pdf` + `2_student_cert_ananya.pdf` | **`MANUAL_REVIEW`**, PDF `HTTP 200` (`71,631 B`, `%PDF-` valid) |
| **`REVIEW_1_DEMO` #3 (`3_Missing_Student_Evidence`)** | `1_aadhaar_only.pdf` (`missingFields: ["student", "documents"]`) | **`INSUFFICIENT_INFORMATION`**, PDF `HTTP 200` (`71,661 B`, `%PDF-` valid) |
| **`REVIEW_1_DEMO` #4 (`supermarket_receipt_invalid.pdf`)** | Invalid receipt upload | Rejected cleanly with **`HTTP 422`** |
| **Semantic Outage Failover** | Stop FastAPI `:8000` while `--app.ml.enabled=true`, query Tamil Nadu farmer crop insurance | **`HTTP 201`** (`539.44 ms`), `source=LEXICAL_FALLBACK`, Top-1: `Crop Insurance Scheme (PMFBY) - Tamil Nadu` (`5` results) |
| **Benchmark V2 Integrity Check** | `python remediation/v2/validate_benchmark_v2.py` | **PASS (`11 / 11` checks)** |

---

## 4. Remaining Limitations (Preserved Intentionally Until Post-Review 1)

- `app.ml.enabled` remains `false` by default in `application.properties` (`start.bat` launches default lexical mode; pass `--app.ml.enabled=true` alongside FastAPI `:8000` to demo live semantic retrieval).
- Supervised `.joblib` models (`LightGBM`, `RandomForest`, `XGBoost`, `IsolationForest`) remain offline/experimental until dual-blind human annotations (`0/500`) are collected and models are retrained safely.
- Authentication (`AuthProvider` / admin routes) and moderator manual-review workflow persistence remain scoped for subsequent Phase-II milestones.
