# Smart Benefit AI / Digital Beneficiary Identification System — Read-Only Technical Audit for IEEE Conference Paper Preparation

**Audit Date:** 2026-12-01  
**Audit Scope:** Strict read-only inspection of frontend, backend, MySQL schema/data, Python ML engine, datasets, serialized model artifacts, remediation benchmark, APIs, tests, and configuration. Zero application source files, datasets, models, or database rows were modified or retrained.  
**Verification Legend:**
- **`IMPLEMENTED AND VERIFIED`**: Directly observed in source code/artifacts AND backed by passing automated tests, HTTP checks, DB queries, or direct script/artifact inspection.
- **`IMPLEMENTED BUT NOT FULLY VERIFIED`**: Code/artifacts exist on disk, but have partial verification, known data/metric caveats, stale documentation drift, or incomplete edge-case coverage.
- **`PLANNED`**: Specified in architectural/design documents or placeholder seams without executable implementation.
- **`NOT IMPLEMENTED`**: Explicitly absent from executable code despite being referenced in design documents, reports, or README claims.

---

## 1. Complete Project Directory Structure

Top-level workspace (`c:\Users\kmahi\OneDrive\Desktop\new project\`): **[IMPLEMENTED AND VERIFIED]**

```text
new project/
├── Schemes.csv                                  # Root scheme catalog CSV (4,693 rows, 24 cols)
├── start.bat                                    # Windows dual-launcher (backend :8080 + frontend :8443)
├── DATASET_DESIGN.md                            # Phase 2 ML dataset specification
├── DATASET_DESIGN_REVIEW.md                     # Review of Phase 2 ML dataset design
├── ML_BASELINE_INDEPENDENT_AUDIT.md             # Independent audit of LightGBM baseline
├── PHASE2_PROJECT_ANALYSIS.md                   # Phase 2 architecture & planned FastAPI spec
├── STARTUP_READINESS_REPORT.md                  # Readiness report (contains stale version claims)
├── backend/                                     # Spring Boot 4.1.0 / Java backend
│   ├── pom.xml                                  # Maven build descriptor (Java 21 target, Spring Boot 4.1.0)
│   ├── mvnw / mvnw.cmd                          # Maven Wrapper scripts
│   ├── BACKEND_DOCUMENTATION.md                 # Backend docs
│   ├── app.log / startup.log                    # Runtime log files
│   ├── uploads/                                 # Persisted uploaded test/workflow files
│   └── src/
│       ├── main/resources/
│       │   ├── application.properties           # MySQL, Tesseract, uploads, Gemini env config
│       │   └── Schemes.csv                      # Bundled classpath scheme CSV (4,693 rows, 24 cols)
│       ├── main/java/com/example/beneficiary_system_v2/
│       │   ├── BeneficiarySystemV2Application.java
│       │   ├── ai/
│       │   │   ├── BeneficiaryData.java         # 18-field extracted/fused profile record
│       │   │   ├── BeneficiaryExtractionService.java
│       │   │   └── GeminiIntentService.java
│       │   ├── algorithm/
│       │   │   ├── EligibilityCriterion.java
│       │   │   ├── EligibilityEvaluationResponse.java
│       │   │   ├── EligibilityRankingService.java  # Core AIBERA deterministic engine
│       │   │   ├── EligibilityStatus.java
│       │   │   └── SchemeResults.java
│       │   ├── document/
│       │   │   ├── BeneficiaryProfileFusionService.java
│       │   │   ├── BeneficiaryProfileResponse.java
│       │   │   ├── ConflictValue.java / ProfileConflict.java
│       │   │   ├── Document.java / DocumentRepository.java
│       │   │   ├── DocumentClassification.java  # 12 enum values + canonicalize()
│       │   │   ├── DocumentClassificationService.java
│       │   │   ├── DocumentController.java
│       │   │   ├── DocumentService.java
│       │   │   ├── DocumentStatus.java
│       │   │   ├── LocalFileStorageService.java
│       │   │   └── OcrService.java
│       │   ├── explainability/
│       │   │   └── ExplainabilityService.java
│       │   ├── report/
│       │   │   └── PdfReportService.java        # Apache PDFBox 2-page report generator
│       │   ├── scheme/
│       │   │   ├── AdminSchemeController.java
│       │   │   ├── ClassPathMultipartFile.java
│       │   │   ├── GovernmentScheme.java / GovernmentSchemeRepository.java
│       │   │   ├── GovernmentSchemeController.java
│       │   │   ├── GovernmentSchemeSeedData.java
│       │   │   ├── GovernmentSchemeService.java
│       │   │   ├── ImportResult.java
│       │   │   ├── SchemeDatasetInspector.java
│       │   │   └── SchemeImportService.java
│       │   └── workflow/
│       │       ├── ApplicationInfoResponse.java
│       │       ├── BeneficiaryWorkflow.java / BeneficiaryWorkflowRepository.java
│       │       ├── BeneficiaryWorkflowController.java
│       │       ├── CreateWorkflowRequest.java
│       │       ├── DeterministicIntentService.java
│       │       ├── DocumentRequirement.java
│       │       ├── SchemeRecommendationService.java
│       │       ├── SchemeSelectionResponse.java / SchemeSelectionService.java
│       │       ├── WorkflowDetailsResponse.java
│       │       ├── WorkflowIntent.java
│       │       ├── WorkflowScheme.java / WorkflowSchemeRepository.java
│       │       └── WorkflowStatus.java
│       └── test/java/com/example/beneficiary_system_v2/
│           ├── BeneficiarySystemV2ApplicationTests.java
│           ├── Phase10IntegrationTest.java
│           ├── ai/BeneficiaryExtractionServiceTest.java
│           ├── algorithm/EligibilityRankingServiceTest.java
│           ├── document/BeneficiaryProfileFusionServiceTest.java
│           ├── document/DocumentClassificationServiceTest.java
│           ├── report/PdfReportServiceTest.java
│           ├── scheme/GovernmentSchemeSeedDataTest.java
│           ├── workflow/DeterministicIntentServiceTest.java
│           ├── workflow/PmUspDocumentRequirementsTest.java
│           └── workflow/SchemeRecommendationServiceTest.java
├── frontend/                                    # React 19 + TypeScript + Vite 8 SPA
│   ├── package.json / tsconfig.json / vite.config.ts
│   └── src/
│       ├── App.tsx / main.tsx / index.css
│       ├── api/ (admin.ts, client.ts, documents.ts, schemes.ts, workflows.ts)
│       ├── components/ (Badge, Button, Card, ErrorMessage, Navbar, ProgressStepper, Skeleton)
│       ├── features/
│       │   ├── citizen-dashboard/ (ApplicationGuidance, CitizenLayout, DocumentUpload, EligibilityResult, NeedInput, ProfileReview, RecommendedSchemes, WorkflowHistory, WorkflowRouter, WorkflowShell)
│       │   ├── landing/ (Footer, LandingPage, PublicLayout)
│       │   ├── moderator/ (BulkImport, ModeratorDashboard, ModeratorLayout, PendingReview, SchemeEditor, SchemeTable)
│       │   └── scheme-catalog/ (SchemeCatalog, SchemeDetail)
│       ├── hooks/useSchemeStats.ts
│       └── lib/ (enums.ts, errors.ts, storage.ts, types.ts)
├── ml-engine/                                   # Offline Python ML scripts & serialized artifacts
│   ├── requirements.txt / README.md
│   ├── generate_dataset.py / feature_audit.py / test_semantic_sampling.py
│   ├── train_model.py / evaluate_model.py       # LightGBM LambdaRank (Variant A & B)
│   ├── train_recommendation_models.py           # Model 2 (RandomForest & XGBoost)
│   ├── train_anomaly_detector.py                # Model 3 (IsolationForest)
│   ├── src/ (db.py, synthetic_scenarios.py, waterfall_labeler.py, feature_builder.py, metrics.py, model2_data_prep.py, model2_validation.py, model3_data_prep.py, model3_validation.py)
│   ├── data/ (beneficiary_scheme_training_set.csv, schemes_cache.csv, scheme_embeddings.npy, dataset_metadata.json, train_val_test_splits.json)
│   ├── models/ (6 .joblib files + 3 .json files)
│   └── reports/ (dataset_generation_report.md, feature_safety_audit_report.md, training_evaluation_report.md)
├── remediation/                                 # Human gold benchmark prep & remediation reports
│   ├── annotation/ (ANNOTATION_GUIDELINES.md, annotator_A_sheet.csv, annotator_B_sheet.csv)
│   ├── data/ (benchmark_scenarios.csv, benchmark_candidate_pairs_unlabeled.csv, benchmark_candidate_pairs_provenance.csv)
│   ├── reports/ (MODEL2_*, MODEL3_*, PHASE1_RETRIEVAL_VALIDATION.md, PHASE2_ANNOTATION_PROTOCOL.md, PM_USP_*, PRE_ANNOTATION_QUALITY_AUDIT.md)
│   └── src/ (audit_inspection.py, generate_benchmark_pools.py, hybrid_retriever.py, inspect_pm_usp.py, prepare_annotation_sheets.py, validate_retrieval.py)
├── test-documents/                              # Curated E2E PDF/PNG suite (TC1–TC7 + README.md)
├── uploads/                                     # Root uploads folder (separate from backend/uploads/)
└── scratch/                                     # Temporary diagnostic scripts/outputs
```

---

## 2. Exact Architecture & Technology Versions

### 2.1 System Architecture Overview
The live operational application is a **two-tier web application backed by MySQL 8.0**, while the **Python ML engine is an isolated offline module** (`ml-engine/` and `remediation/`): **[IMPLEMENTED AND VERIFIED]**
- **Client SPA** (Port `8443` in Vite dev mode; `frontend/vite.config.ts:34-42`) proxies `/api/*` to `http://localhost:8080`.
- **Backend Monolith** (`backend/`, Spring Boot, Port `8080`) handles workflow creation, deterministic/Gemini intent derivation, lexical scheme recommendation, local file upload storage, PDFBox/Tesseract OCR, regex attribute extraction, multi-document profile fusion, AIBERA deterministic eligibility evaluation, explanation generation, and PDFBox PDF report rendering.
- **Database** (`MySQL 8.0.40` on `localhost:3306`, schema `beneficiary_system_v2`; `backend/src/main/resources/application.properties:2-10`).
- **Offline ML Module** (`ml-engine/`, `remediation/`) connects directly to MySQL read-only (`ml-engine/src/db.py:15-26`) to cache schemes/documents, compute offline embeddings, and train/evaluate ML models serialized to `ml-engine/models/*.joblib`. There is **no runtime call** from Spring Boot to Python. **[IMPLEMENTED AND VERIFIED]**

### 2.2 Exact Observed Technology Versions

| Layer | Component | Declared / Observed Version | Source / Verification | Status |
| :--- | :--- | :--- | :--- | :--- |
| **JDK Runtime** | Oracle Java / HotSpot 64-bit | `22.0.1` (`build 22.0.1+8-16`) | `java -version` CLI; Maven target `<java.version>21</java.version>` (`backend/pom.xml:30`) | `IMPLEMENTED AND VERIFIED` |
| **Build Tool** | Apache Maven | `3.9.16` | `mvn.cmd -v` CLI | `IMPLEMENTED AND VERIFIED` |
| **Backend Framework** | Spring Boot | `4.1.0` (`spring-boot-starter-parent`) | `backend/pom.xml:8` | `IMPLEMENTED AND VERIFIED` |
| **ORM / DB Driver** | Hibernate ORM / MySQL | Hibernate `7.4.1.Final`; MySQL `8.0.40` | Test log (`task-4967.log`) & MySQL query | `IMPLEMENTED AND VERIFIED` |
| **OCR Engine** | Tess4J + Tesseract Binary | Tess4J `5.19.0`; Tesseract `v5.4.0.20240606` (Leptonica `1.84.1`) | `backend/pom.xml:58`; `tesseract.exe --version` | `IMPLEMENTED AND VERIFIED` |
| **PDF Engine** | Apache PDFBox | `3.0.8` (no iText dependency present) | `backend/pom.xml:61-64` | `IMPLEMENTED AND VERIFIED` |
| **CSV & OpenAPI** | OpenCSV / SpringDoc OpenAPI | OpenCSV `5.9`; SpringDoc `3.0.3` | `backend/pom.xml:42-54` | `IMPLEMENTED AND VERIFIED` |
| **LLM Fallback** | Google Gemini HTTP REST | `gemini-3.5-flash` via `generativelanguage.googleapis.com/v1beta` | `GeminiIntentService.java:23-24` | `IMPLEMENTED BUT NOT FULLY VERIFIED` *(mocked in integration tests; depends on `GEMINI_API_KEY`)* |
| **Frontend Runtime** | Node.js / React / TS / Vite | Node `v22.16.0`, React `^19.0.0`, TypeScript `^5.7.0`, Vite `^8.0.0`, Tailwind CSS `^4.0.0`, React Query `^5.101.4`, React Router `^7.18.2`, Zustand `^5.0.15`, Framer Motion `^13.1.0` | `node -v`; `frontend/package.json:12-30`; `tsc --noEmit` exit `0` | `IMPLEMENTED AND VERIFIED` |
| **Python ML Stack** | Python & ML Libraries | Python `3.13.9`; `scikit-learn 1.8.0`, `lightgbm 4.7.0`, `xgboost 3.2.0`, `pandas 2.3.3`, `numpy 2.3.4`, `joblib 1.5.2`, `sentence-transformers` (declared `>=2.2.0`) | Python runtime check; `ml-engine/requirements.txt:3-10` | `IMPLEMENTED AND VERIFIED` |
| **FastAPI Microservice** | FastAPI / Uvicorn / Resilience4j | None | `Select-String` across repo found 0 matches | `NOT IMPLEMENTED` |
| **Authentication / Security** | Spring Security / Auth Context | Empty `AuthProvider` seam in React; `// TODO: secure this endpoint` in Spring Boot | `frontend/src/App.tsx:24-27`; `AdminSchemeController.java:70`; `backend/pom.xml` | `NOT IMPLEMENTED` |

> **Documentation Drift Note:** `STARTUP_READINESS_REPORT.md:38,73` inaccurately describes the backend as "Spring Boot 3.x" and claims "Apache PDFBox and iText dependencies loaded". Actual `backend/pom.xml:8,61-64` uses **Spring Boot `4.1.0`** and **Apache PDFBox `3.0.8` only** (zero iText).

---

## 3. Scheme Dataset Provenance, Counts, Schema & Embedding Generation

### 3.1 Scheme Dataset Provenance & Counts
- **CSV Source (`Schemes.csv` & `backend/src/main/resources/Schemes.csv`):** **[IMPLEMENTED AND VERIFIED]**
  - Both root `Schemes.csv` and classpath `backend/src/main/resources/Schemes.csv` contain **4,693 rows and 24 columns** (`slug`, `name`, `description`, `ministry`, `department`, `state`, `category`, `beneficiary_type`, `benefits`, `eligibility_text`, `application_process`, `documents_required`, `apply_url`, `official_url`, `eligibility_age_min`, `eligibility_age_max`, `eligibility_gender`, `eligibility_caste`, `eligibility_income_max`, `eligibility_residence`, `eligibility_state`, `eligibility_disability`, `eligibility_bpl`, `scraped_at`).
  - `scraped_at` sample timestamps indicate scraping on `2026-07-05` with portal-style slugs (`myscheme.gov.in` link construction fallback in `BeneficiaryWorkflowController.java:192-193`), consistent with scraped Indian welfare catalog records.
- **Database Seeding & Ingestion (`GovernmentSchemeSeedData.java` & `SchemeImportService.java`):** **[IMPLEMENTED AND VERIFIED]**
  - On empty repository startup (`repository.count() == 0`), `GovernmentSchemeSeedData.seedGovernmentSchemes()` (`GovernmentSchemeSeedData.java:24-46`) auto-imports `Schemes.csv` via `SchemeImportService.importFromFile()` (`SchemeImportService.java:38-46`, setting `source = "IMPORTED"`, `verified = false` at `SchemeImportService.java:197-198`).
  - Next, `GovernmentSchemeSeedData` upserts **12 manual curated schemes** (`source = "MANUAL"`, `verified = true`):
    1. 3 core schemes (`seedCoreSchemes`, lines `49-136`): *National Scholarship Scheme*, *Pradhan Mantri Ujjwala Yojana*, *Ayushman Bharat Pradhan Mantri Jan Arogya Yojana*.
    2. 5 Tamil Nadu Agriculture schemes (`seedManualTamilNaduAgricultureSchemes`, lines `138-245`): *Kuruvai Special Package - 2026*, *Chief Minister's Uzhavar Pathukappu Thittam - Tamil Nadu*, *Tamil Nadu Mission for Sustainable Dry Land Development (TNMSDD)*, *Collective Farming - Tamil Nadu*, *Crop Insurance Scheme (PMFBY) - Tamil Nadu*.
    3. 4 Tamil Nadu Welfare schemes (`seedManualTamilNaduWelfareSchemes`, lines `247-338`): *IGNOAPS - Tamil Nadu*, *DAPS - Tamil Nadu*, *IGNDPS - Tamil Nadu*, *Maintenance Allowance for Intellectually Disabled Persons - Tamil Nadu*.
  - Notice `seedCoreSchemes` overwrites 2 matching CSV entries to `source = "MANUAL"`, `verified = true`, leaving **4,691 `IMPORTED` + 12 `MANUAL` = 4,703 total schemes** in MySQL!

### 3.2 Live MySQL Schema & Empirical Counts (`beneficiary_system_v2`)
Observed directly via read-only SQL query on `2026-12-01`: **[IMPLEMENTED AND VERIFIED]**

| MySQL Table | Row Count | Key Columns / Enum Constraints |
| :--- | :---: | :--- |
| `government_schemes` | **4,703** | `IMPORTED (verified=0, active=1)`: **4,691** (`4,008 State`, `683 Central`); `MANUAL (verified=1, active=1)`: **12** (`9 STATE`, `1 Central`, `2 NULL level`) |
| `beneficiary_workflows` | **96** | `status enum('CREATED','DOCUMENTS_REQUIRED','DOCUMENTS_UPLOADED','SCHEMES_RECOMMENDED','SCHEME_SELECTED')`: `DOCUMENTS_UPLOADED: 45`, `SCHEMES_RECOMMENDED: 33`, `SCHEME_SELECTED: 17`, `CREATED: 1` |
| `workflow_schemes` | **475** | Unique constraint `(workflow_id, scheme_id)`; `recommended` (`bit`), `selected` (`bit`) |
| `documents` | **128** | `status enum('UPLOADED','OCR_PROCESSED','CLASSIFIED_AND_EXTRACTED','OCR_FAILED')`: `CLASSIFIED_AND_EXTRACTED: 115`, `OCR_FAILED: 13`; `processed_documents_json` (`longtext`), `beneficiary_json` (`longtext`) |

**Empirical Structured Attribute Completeness across all 4,703 `government_schemes` rows (verified directly from MySQL):**
- `documents_required`: **4,686 / 4,703** (`99.64%`)
- `application_url`: **4,692 / 4,703** (`99.77%`)
- `official_link`: **4,699 / 4,703** (`99.91%`)
- `age_min`: **1,053 / 4,703** (`22.39%`)
- `age_max`: **785 / 4,703** (`16.69%`)
- `income_max`: **778 / 4,703** (`16.54%`)
- `caste_criteria` (non-empty and `!= '[]'`): **719 / 4,703** (`15.29%`)
- `gender_criteria` (non-empty and `!= 'all'`): **465 / 4,703** (`9.89%`)
- `disability_required = 1`: **308 / 4,703** (`6.55%`)
- `bpl_required = 1`: **157 / 4,703** (`3.34%`)

### 3.3 Scheme Embedding Generation (`ml-engine`)
- **Implementation (`ml-engine/generate_dataset.py:33-57` & `ml-engine/src/db.py:47-135`):** **[IMPLEMENTED AND VERIFIED (Offline Only)]**
  - `fetch_all_schemes()` exports all **4,703** rows into `ml-engine/data/schemes_cache.csv` (`(4703, 25)`), concatenating `scheme_name + scheme_category + description + benefits + keywords` into `combined_text` (`db.py:122-128`). *(Note: `eligibility` text is fetched in SQL line 77 but NOT included in `combined_text` at lines 122-128).*
  - `get_or_create_scheme_embeddings()` encodes `combined_text` using SentenceTransformers **`all-MiniLM-L6-v2`** (`batch_size=64`), L2-normalizes each vector (`norms[norms == 0] = 1e-10`), and serializes to `ml-engine/data/scheme_embeddings.npy`.
  - **Verification:** `np.load('ml-engine/data/scheme_embeddings.npy')` confirmed shape **`(4703, 384)`**, dtype **`float32`**, L2 norm bounds `[0.99999988, 1.00000012]` (unit-normalized).
  - **ANN / FAISS Index Claim:** `PHASE2_PROJECT_ANALYSIS.md:634,657` proposed FAISS/ChromaDB/HNSW ANN indexing; actual retrieval in `remediation/src/hybrid_retriever.py:170` uses brute-force `np.dot(self.scheme_embeddings, q_emb.T)` across 4,703 vectors. FAISS/ChromaDB is **`NOT IMPLEMENTED`**.

---

## 4. Retrieval Algorithms & Ranking Logic

There are **three distinct retrieval/ranking paths** in the repository, only **one** of which runs in the live Spring Boot application:

### 4.1 Live Production Retrieval & Ranking (`SchemeRecommendationService.java`) — `IMPLEMENTED AND VERIFIED`
- Executed on `POST /api/workflows` (`BeneficiaryWorkflowController.java:101-124`).
- **Step 1 — Intent Derivation:**
  - `DeterministicIntentService.deriveIntent(need)` (`DeterministicIntentService.java:23-85`) matches keyword patterns for `Education` (`STUDENT`), `Agriculture` (`FARMER`), `Social Welfare` (`SENIOR_CITIZEN`, `disability`, `lpg`), `Business & Entrepreneurship`, `Skills & Employment`, `Housing & Shelter`, `Women and Child` (`WOMAN`), `Healthcare`, plus extracts non-stopword query tokens.
  - Only when `category` resolves to `"GENERAL"` does `BeneficiaryWorkflowController.java:107-112` call `GeminiIntentService.deriveIntent(need)` (`gemini-3.5-flash`), falling back to `deterministicIntent` on missing key, non-200 HTTP, or parse exception (`GeminiIntentService.java:55-86`).
- **Step 2 — Candidate Filtering (`SchemeRecommendationService.java:53-86,154-207`):**
  - Loads all active schemes (`governmentSchemeRepository.findByActiveTrue()`), requiring `verified == true` OR `source.equalsIgnoreCase("IMPORTED")` (`isRecommendable()`, lines `75-78`).
  - Hard-filters out schemes where a state detected in `rawNeed` (from 36 `INDIAN_STATES`, lines `18-25`) does not match `scheme.getState()` and `scheme.getState()` is not `"All India"` (`matchesRequestedState()`, lines `184-194`).
  - Hard-filters domain mismatches (`hasIntentDomainMismatch()`, lines `154-182`) between `STUDENT`, `FARMER`, and `SENIOR_CITIZEN` signals.
- **Step 3 — Heuristic Lexical Scoring (`relevanceScore()`, lines `80-152`):**
  - Additive rule weights:
    - `+90`: Category/domain overlap (`categoryMatch`)
    - `+75 * exactNameMatches`: Meaningful intent keywords found in `schemeName`
    - `+100 * queryTokenInNameMatches`: Non-generic raw query tokens (`length >= 2`) found in `schemeName`
    - `+45 * schemeKeywordMatches`: Intent keywords in `scheme.keywords`
    - `+30 * domainMatches`: Beneficiary domain terms in combined `searchableText`
    - `+20 * benefitTypeMatches`: Benefit type terms (`scholarship`, `subsidy`, `loan`, `pension`) in `searchableText`
    - `+6 * detailMatches`: Intent keywords in `searchableText`
    - `+500`: Explicit boost for `"National Scholarship Scheme"` when `STUDENT` or `Education` (`lines 137-140`)
    - `+150` for exact state match, `+20` for `"All India"` (`lines 142-149`)
  - Returns Top **`MAX_RECOMMENDATIONS = 5`** (`line 17`), breaking ties by ascending `scheme.id` (`lines 57-60`), persisted as `WorkflowScheme(recommended=true, selected=false)`.
  - **Verification:** Covered by `SchemeRecommendationServiceTest` (5/5 passing) and live Workflow 59 (`workflow_schemes` has 5 recommended IDs `[3132, 3278, 3771, 3926, 4125]`).

### 4.2 Offline Experimental Hybrid Retriever (`remediation/src/hybrid_retriever.py`) — `IMPLEMENTED BUT NOT FULLY VERIFIED` *(Offline benchmark only; not wired to Spring Boot)*
- Implements 5-source quota sampling ($K = 20$ per query) over `schemes_cache.csv` + `scheme_embeddings.npy`:
  1. `IN_STATE_OR_CENTRAL_SEMANTIC` (target 6): Top cosine similarity (`np.dot`) restricted to `scheme_state in [citizen_state, "All India"]` (`lines 235-245`).
  2. `SAME_STATE_CATEGORY_CORE` (target 4): State-specific / Central matches in primary category/sector (`lines 248+`).
  3. `ADJACENT_DOMAIN` (target 4): Via `SECTOR_ADJACENCY_MAP` (`lines 35-83`).
  4. `CONTROLLED_OUT_OF_STATE` (target 3): Out-of-state semantic matches to test jurisdiction gating.
  5. `HARD_DISJOINT_NEGATIVE` (target 3): Disjoint-sector negatives.
- Verified on 25 benchmark scenarios (500 pairs, 409 unique schemes, 0 intra-pool duplicates) in `remediation/reports/PHASE1_RETRIEVAL_VALIDATION.md`.

### 4.3 Offline ML Rankers (`ml-engine/train_model.py`, `ml-engine/train_recommendation_models.py`) — `IMPLEMENTED BUT NOT FULLY VERIFIED` *(Trained offline; not integrated into runtime retrieval)*
- Detailed in Section 7 below.

---

## 5. OCR, Document Classification, Extraction & Profile Fusion

### 5.1 Storage & Ingestion Orchestration (`LocalFileStorageService`, `DocumentController`, `DocumentService`) — `IMPLEMENTED AND VERIFIED`
- Endpoint: `POST /api/documents/upload` (`DocumentController.java:21-28`) accepts `workflowId` + multipart `file` (limit 50 MB in `application.properties:11-13`; frontend restricts to PNG/JPG/PDF $\le 10$ MB in `DocumentUpload.tsx:23-24`).
- Precondition gate (`DocumentService.java:63-70`): Requires workflow status $\ge$ `SCHEME_SELECTED` and at least one `WorkflowScheme.selected == true` (returns HTTP 400 otherwise).
- `LocalFileStorageService.store()` (`LocalFileStorageService.java:21-34`) writes `<documentId>_<cleanFilename>` into `${APP_UPLOADS_DIRECTORY:uploads}` with path-traversal guard (`..` check + `.startsWith(uploadDirectory)`).

### 5.2 OCR Extraction (`OcrService.java`) — `IMPLEMENTED AND VERIFIED`
- For images (`ImageIO.read`): executes `Tesseract.doOCR(image)` (`OcrService.java:37-41`) with `tessdata` path `C:/Program Files/Tesseract-OCR/tessdata` and language `"eng"` (`lines 76-81`).
- For PDFs (`OcrService.java:44-68`):
  1. First strips embedded text using Apache PDFBox `Loader.loadPDF()` + `PDFTextStripper().getText(pdf)`.
  2. Checks `hasSufficientEmbeddedText()` (`length >= 30` and `alphanumericCharacters >= 15`, lines `70-74`).
  3. If insufficient (scanned PDFs), renders each page at **300 DPI (`ImageType.RGB`)** via `PDFRenderer` and runs `Tesseract.doOCR()` per page.
- **Note on Persistence:** `DocumentService.java:88,120-126` saves only `{"rawText": extractedText}` in `documents.processed_documents_json`; Tess4J word/character confidence scores are **not** extracted or stored.

### 5.3 Document Classification (`DocumentClassification.java`, `DocumentClassificationService.java`) — `IMPLEMENTED AND VERIFIED`
- **Canonical Enum (`DocumentClassification.java:5-17`):** 12 values: `AADHAAR`, `PAN`, `INCOME_CERTIFICATE`, `CASTE_CERTIFICATE`, `RESIDENCE_CERTIFICATE`, `STUDENT_CERTIFICATE`, `DISABILITY_CERTIFICATE`, `BANK_PASSBOOK`, `FARMER_LAND_RECORD`, `MARKSHEET_12TH`, `PREVIOUS_YEAR_MARKSHEET`, `UNKNOWN`.
- **Canonical Alias Mapping (`DocumentClassification.java:19-79`):** `canonicalize(String)` and `canonicalName(String)` normalize punctuation/aliases across requirement strings and uploaded document lists.
- **Rule-Based OCR Classifier (`DocumentClassificationService.java:19-80`):** Inspects uppercased `ocrText` + regexes (`AADHAAR_NUMBER` 12-digit pattern, `PAN_NUMBER` `[A-Z]{5}\d{4}[A-Z]`, `ACCOUNT_NUMBER` 9–18 digits, `IFSC_CODE` `[A-Z]{4}0[A-Z0-9]{6}`) in prioritized order. If classified as `UNKNOWN`, `DocumentService.java:91-98` marks `DocumentStatus.OCR_FAILED` and throws HTTP **422 Unprocessable Entity**.

### 5.4 Attribute Extraction (`BeneficiaryExtractionService.java`, `BeneficiaryData.java`) — `IMPLEMENTED AND VERIFIED`
- Produces an 18-field immutable Java record `BeneficiaryData` (`BeneficiaryData.java:8-27`): `fullName`, `aadhaarNumber`, `dateOfBirth`, `gender`, `address`, `state`, `annualIncome`, `occupation`, `student`, `farmer`, `category`, `availableDocuments`, `panNumber`, `accountHolderName`, `accountNumber`, `ifscCode`, `bankName`, `branch`.
- Per-document extraction rules (`BeneficiaryExtractionService.java:49-161`):
  - `AADHAAR`: `nameValue`, `aadhaarNumber`, `dateOfBirth`, `gender`, `address`, `stateValue`, `incomeValue`, `occupation`, `farmer = ("Farmer".equalsIgnoreCase(occupation))`, `category`, `availableDocuments="AADHAAR"`.
  - `INCOME_CERTIFICATE`: `stateValue`, `incomeValue`.
  - `CASTE_CERTIFICATE`: `category`.
  - `STUDENT_CERTIFICATE`: `nameValue`, `student = true`.
  - `MARKSHEET_12TH` (`lines 97-102`): extracts `nameValue`, `dateOfBirth`, `gender`, `stateValue`, and explicitly sets **`student = null`** (academic completion does **not** establish active college enrollment).
  - `PREVIOUS_YEAR_MARKSHEET` (`lines 104-124`): checks `hasActiveCollegiateContext(text)` requiring both a collegiate term (`college`, `university`, `institute`, `semester`, `undergraduate`, `degree`, `b.tech`, etc.) AND an active enrollment/current term (`currently studying`, `bonafide`, `enrolled`, `regular student`, `academic year 20`, etc.) before setting `student = Boolean.TRUE`; otherwise `null`.
  - `PAN`: `nameValue`, `panNumber`.
  - `BANK_PASSBOOK`: `panNumber`, `accountHolderName`, `accountNumber`, `ifscCode`, `bankName`, `branch`.
  - `RESIDENCE_CERTIFICATE`: `address`, `stateValue`.
  - `FARMER_LAND_RECORD`: `nameValue`, `address`, `stateValue`, `farmer = true`.
- Text normalization helpers (`lines 207-298`): `cleanName()` strips `"of the candidate"`, `"of the student"`, honorifics (`Selvi`, `Shri`, `Smt`, `Mr`, `Ms`, `Miss`, `Mrs`), and trailing OCR dashes/punctuation; `cleanDateOfBirth()` normalizes to `dd/MM/yyyy`; `stateValue()` excludes false hits containing `"STATEMENT"` and checks 22 `KNOWN_STATES` (`lines 27-33`). *(Limitation: `KNOWN_STATES` here lists 22 states, fewer than the 36 `INDIAN_STATES` in `SchemeRecommendationService.java:18-25`.)*

### 5.5 Multi-Document Profile Fusion & Conflict Detection (`BeneficiaryProfileFusionService.java`) — `IMPLEMENTED AND VERIFIED`
- **No `beneficiary_profile` DB table exists**; profiles are computed dynamically on `GET /api/workflows/{workflowId}/profile` and during AIBERA evaluation by reading all `CLASSIFIED_AND_EXTRACTED` documents for `workflowId` ordered by `uploadTime ASC` (`BeneficiaryProfileFusionService.java:29-62`).
- **Read-Time Legacy JSON Cleanup & Invariant Guards (`lines 115-171`):** Re-cleans `fullName`, `dob`, `gender`; enforces `student = null` if `cls == MARKSHEET_12TH` even on older persisted DB rows (such as Workflow 59 doc IDs 90–91 whose `beneficiary_json` still holds legacy `"student":true`); re-validates `hasActiveCollegiateContext(rawText)` for `PREVIOUS_YEAR_MARKSHEET`; and falls back to `rawText` extraction for missing `fullName`/`dob`/`gender`/`state` (restricting `fullName` fallback to identity/academic/land documents so income certificates do not leak signatory names).
- **Authoritative Source Priority (`lines 37-58, 92-97`):**
  - Priority `0` = authoritative source: `AADHAAR` (`fullName`, `aadhaarNumber`, `dateOfBirth`, `gender`, `address`, `state`), `INCOME_CERTIFICATE` (`annualIncome`), `STUDENT_CERTIFICATE` (`student`), `CASTE_CERTIFICATE` (`category`), `PAN` (`panNumber`), `BANK_PASSBOOK` (5 banking fields).
  - Priority `1` = non-authoritative recognized document; Priority `2` = `UNKNOWN`. Ties break by most recent document (`-values.indexOf(value)`).
- **Cross-Document Conflict Detection (`lines 79-84`):** If `values.stream().map(FieldValue::value).distinct().count() > 1` for any field across documents, records a `ProfileConflict(field, values)` and sets `conflictDetected = true` on `BeneficiaryProfileResponse`.

---

## 6. AIBERA Deterministic Eligibility Engine & Safeguards

Implemented in `EligibilityRankingService.java` (759 lines) + `ExplainabilityService.java` (118 lines): **[IMPLEMENTED AND VERIFIED]**

### 6.1 Policy Gates & Decision Statuses (`EligibilityStatus.java:3-8`)
Evaluated on `POST /api/workflows/{workflowId}/eligibility/evaluate`:
1. **`MANUAL_REVIEW`** (`EligibilityRankingService.java:69-82`): Hard conflict gate. If `profile.conflictDetected()` is `true`, evaluation **aborts immediately** with `schemeResults = null`, `criteria = []`, `conflictDetected = true`, `conflicts = profile.conflicts()`.
2. **`INSUFFICIENT_INFORMATION`** (`lines 92, 121-142`): Triggered when `missingFields` is non-empty (`state`, `gender`, `dateOfBirth`, `annualIncome`, `occupation`, `student`, `farmer` when required by scheme, or `"documents"` when mandatory documents are missing). **Crucial Safeguard:** Unlike the `MANUAL_REVIEW` abort, `INSUFFICIENT_INFORMATION` **preserves and returns non-null `schemeResults` and full `criteria` details** (`lines 108, 134-135`), enabling transparent display of already-verified criteria alongside pending/missing items.
3. **`ELIGIBLE` / `INELIGIBLE`** (`lines 144-196`): Returned only when `missingFields` is empty and no conflicts exist. Requires logical conjunction (`&&`) across all 9 boolean checks: `stateMatched`, `genderMatched`, `ageMatched`, `incomeMatched`, `occupationMatched`, `studentMatched`, `farmerMatched`, `documentMatched`, `categoryMatched`.

### 6.2 Rule Parsing & Document Requirement Resolution
- **Criteria Parsing (`parseCriteria()`, `lines 212-259`):** Combines structured DB columns (`state`, `genderCriteria`, `ageMin`, `ageMax`, `incomeMax`, `casteCriteria`, `documentsRequired`, `beneficiaryType`) with regex parsing of inline rules in `eligibility` text (`state=`, `gender=`, `minAge=`, `maxAge=`, `maxIncome=`, `occupation=`, `documents=`), `"women"` $\to$ `female`, `"student"`, `"farmer"`, and caste category tokens (`BC`, `MBC`, `DNC`, `SC`, `ST`, `OBC`, `General`).
- **Genuine Mandatory Document Matching (`resolveMandatoryDocumentTypes()`, `findMissingMandatoryDocuments()`, `matchesDocuments()`, `lines 276-348`):**
  - **PM-USP (`id == 3278` or name contains `"pm-usp"`):** Mandatory documents are strictly `MARKSHEET_12TH` and `INCOME_CERTIFICATE`; `CASTE_CERTIFICATE` becomes mandatory **only if** `isReservedCategory(data.category())` is true; `DISABILITY_CERTIFICATE` and `BANK_PASSBOOK` are **not** mandatory portal uploads (`lines 279-290`, aligned with `BeneficiaryWorkflowController.resolveDocumentRequirements()` lines `294-372`).
  - **Generic Schemes:** Splits `documentsRequired`, excludes conditional phrases (`"if applicable"`, `"if any"`, `"wherever applicable"`, `"optional"`), canonicalizes tokens via `DocumentClassification.canonicalName()`, keeps `CASTE_CERTIFICATE`/`DISABILITY_CERTIFICATE` conditional unless explicitly claimed or mandated by schema flags, and compares canonically against `data.availableDocuments()`.

### 6.3 Explanations & Dynamic PDF Reporting
- **`ExplainabilityService.java` (`lines 28-117`):** Formats human-readable audit lines filtered to genuinely restricted criteria (`restrictedCriteriaKeys`), clearly distinguishing `[VERIFIED]` (`✓`), `[PENDING]` (`⚠`), and `[MISSING]` (`✗`) in `INSUFFICIENT_INFORMATION`.
- **`PdfReportService.java` (1,151 lines) & `GET /api/workflows/{workflowId}/report/pdf` (`BeneficiaryWorkflowController.java:218-229`):**
  - Renders an A4 2-page advisory PDF via Apache PDFBox `3.0.8` (UTF-8 Arial TTF with `INR` ASCII fallback), SHA-256 content-hash deduplication of uploaded documents (`lines 800-838`), evidence-based state/student labeling (`State: Tamil Nadu (User-provided)` vs `(Document-verified)` when Aadhaar/Residence cert exists; `Student Status: 12th Passed (College unverified)` vs `Currently enrolled - verified`), amber provisional callout for `INSUFFICIENT_INFORMATION` when only college enrollment is pending (`lines 448-460`), and a 4-tier PM-USP checklist separating mandatory uploads, claim-based conditionals, institutional INO verification, and PFMS Aadhaar-seeded DBT (no bank passbook upload).

### 6.4 ML Cannot Override AIBERA Decisions — `IMPLEMENTED AND VERIFIED`
- **Verification Across Codebase:**
  - `EligibilityRankingService.java` has **zero imports, HTTP calls, or references** to Python, `ml-engine`, `joblib`, `XGBoost`, `RandomForest`, `LightGBM`, `IsolationForest`, or `GeminiIntentService`.
  - `GeminiIntentService` is called **only** at workflow creation (`BeneficiaryWorkflowController.java:107-109`) when `DeterministicIntentService` yields `"GENERAL"` to propose an initial `WorkflowIntent` for scheme discovery. It never touches `BeneficiaryData`, `BeneficiaryProfileFusionService`, or `EligibilityRankingService`.
  - All ML models live offline in `ml-engine/models/` and are never invoked by the Spring Boot runtime. Therefore, it is architecturally guaranteed that **ML/LLM predictions cannot predict, alter, or override AIBERA statutory eligibility decisions**.

---

## 7. Complete Audit of ML Artifacts, Datasets, Splits & Metrics

All ML artifacts reside in `ml-engine/models/` and `ml-engine/data/`. Read-only Python verification confirmed all **6 `.joblib` files load cleanly** under `scikit-learn 1.8.0`, `lightgbm 4.7.0`, `xgboost 3.2.0`, `joblib 1.5.2`.

### 7.1 ML Artifact Inventory Matrix

| # | Artifact File (`ml-engine/models/` or `data/`) | Algorithm / Type | Training / Generation Script | Dataset & Sample Size | Train / Val / Test Split | Loadable | Tests | Runtime Integrated |
| :---: | :--- | :--- | :--- | :--- | :--- | :---: | :---: | :---: |
| 1 | `scheme_embeddings.npy` (`data/`, 7,223,936 B) | `all-MiniLM-L6-v2` L2-normalized dense embeddings | `ml-engine/generate_dataset.py:33-57` | `schemes_cache.csv` (`4,703 × 384`, `float32`) | N/A (catalog index) | **Yes** (`IMPLEMENTED AND VERIFIED`) | Verified via `np.load` & `remediation/src/validate_retrieval.py` | **No** (offline only) |
| 2 | `preprocessing_pipeline.joblib` (13,163 B) | `OrdinalEncoder` (`handle_unknown="use_encoded_value"`, `-1`) | `ml-engine/train_model.py:97-115,191` | `beneficiary_scheme_training_set.csv` (9 categorical cols) | Fitted on 10 train families (`800` rows) | **Yes** (`IMPLEMENTED AND VERIFIED`) | `evaluate_model.py` | **No** |
| 3 | `lightgbm_ranker_hybrid.joblib` (27,324 B) | `LGBMRanker` (`objective="lambdarank"`, `best_iter=12`) | `ml-engine/train_model.py:134-202` | `beneficiary_scheme_training_set.csv` (`1,200` rows, 60 queries) | Group split by `scenario_family_id` (`10 / 2 / 3` families = `800 / 160 / 240` rows) | **Yes** (`IMPLEMENTED AND VERIFIED`) | `evaluate_model.py` | **No** |
| 4 | `lightgbm_ranker_residual.joblib` (7,819 B) | `LGBMRanker` (`objective="lambdarank"`, `best_iter=1`) | `ml-engine/train_model.py:134-206` | `beneficiary_scheme_training_set.csv` (`1,200` rows, ablation w/o cosine sim) | Same `10 / 2 / 3` family split (`800 / 160 / 240`) | **Yes** (`IMPLEMENTED AND VERIFIED`) | `evaluate_model.py` | **No** |
| 5 | `random_forest_recommender.joblib` (305,585 B) | `RandomForestClassifier` (150 trees, `max_depth=6`, `class_weight="balanced"`) | `ml-engine/train_recommendation_models.py:140-158,226` | `beneficiary_scheme_training_set.csv` (`1,200` rows, 60 queries) | `GroupShuffleSplit` on `scenario_family_id` (`9 / 3 / 3` families = `720 / 240 / 240` rows) | **Yes** (`IMPLEMENTED AND VERIFIED`) | `model2_validation.py` + held-out eval in training script | **No** |
| 6 | `xgboost_recommender.joblib` (389,921 B) | `XGBClassifier` (150 trees, `max_depth=4`, `lr=0.05`, `compute_sample_weight("balanced")`) | `ml-engine/train_recommendation_models.py:160-180,229` | `beneficiary_scheme_training_set.csv` (`1,200` rows, 60 queries) | Same `9 / 3 / 3` family split (`720 / 240 / 240` rows) | **Yes** (`IMPLEMENTED AND VERIFIED`) | `model2_validation.py` + held-out eval in training script | **No** |
| 7 | `isolation_forest_anomaly_detector.joblib` (173,337 B) | `IsolationForest` (100 trees, `contamination=0.08`, `random_state=42`) | `ml-engine/train_anomaly_detector.py:86-96,199` | MySQL `documents` at training time (`93` rows partitioned to `23` train / `43` op-anom / `27` test) | Unsupervised fit on `N=23` operational PDFs (**only 7 unique files**, repeated uploads) | **Yes** (`IMPLEMENTED AND VERIFIED`) | `model3_validation.py` + exploratory eval | **No** |

*(Metadata JSONs also present in `ml-engine/models/`: `feature_names.json`, `model2_recommender_metadata.json`, `model3_anomaly_metadata.json`.)*

### 7.2 Training Dataset, Label Source & Synthetic vs. Human Ground Truth
- **Synthetic Training Set (`ml-engine/data/beneficiary_scheme_training_set.csv`, 1,200 rows × 29 cols):** **`IMPLEMENTED AND VERIFIED` (Synthetic Teacher-Distillation Only)**
  - Generated by `generate_dataset.py` using 60 synthetic template queries across **15 scenario families** (4 queries/family × 20 candidate schemes/query in `synthetic_scenarios.py:38-366`).
  - **Label Source (`src/waterfall_labeler.py:82-118`):** Deterministic priority waterfall pseudo-labeler assigning grades `{0, 1, 2, 3}` from `semantic_similarity`, `evaluate_category_overlap()`, and `evaluate_persona_alignment()`.
  - **Label Degeneracy (Directly Verified):**
    - Actual distribution in `beneficiary_scheme_training_set.csv`: **Grade 0 = `867` (`72.25%`)**, **Grade 1 = `322` (`26.83%`)**, **Grade 2 = `11` (`0.92%`)**, **Grade 3 = `0` (`0.00%`)**.
    - `semantic_similarity` across all 1,200 rows spans `min=0.0`, `mean=0.2933`, **`max=0.7142`** — **below the `0.8000` threshold** required by `assign_relevance_grade()` (`waterfall_labeler.py:102`), making Grade 3 empirically unreachable and collapsing `classes_` in RF/XGBoost to `[0, 1, 2]` with **only 1 Grade 2 sample in Validation and 1 Grade 2 sample in Test**.
- **Human Gold Benchmark (`remediation/annotation/`):** **`IMPLEMENTED BUT NOT FULLY VERIFIED` (Prepared, 0% Annotated)**
  - `remediation/src/generate_benchmark_pools.py` and `prepare_annotation_sheets.py` generated **500 blind candidate pairs** (`25` scenarios × `20` candidates across 10 states and 5 sectors, `409` unique schemes) into `annotator_A_sheet.csv` (`seed=101`) and `annotator_B_sheet.csv` (`seed=202`).
  - Direct CSV inspection confirms **`non_null_grade = 0` out of 500** in both `annotator_A_sheet.csv` and `annotator_B_sheet.csv`.
  - **Therefore, ZERO human ground-truth labels exist in the repository.** All reported ML metrics strictly measure **fidelity to synthetic waterfall pseudo-labels**, NOT real-world citizen relevance or human preference.

### 7.3 Features, Splits & Recorded Evaluation Metrics

#### A. LightGBM LambdaRank Models (`train_model.py`, `evaluate_model.py`)
- **Feature Lists (`ml-engine/models/feature_names.json:2-44`):**
  - *Variant A Hybrid (20 features):* `citizen_age`, `citizen_income_missing`, `citizen_is_student`, `citizen_is_farmer`, `state_match_flag`, `category_match_flag`, `persona_match_flag`, `income_margin_normalized`, `age_in_bounds_flag`, `doc_readiness_ratio`, `semantic_similarity`, plus 9 `OrdinalEncoder`-encoded categoricals (`citizen_state`, `scheme_category`, `scheme_state`, `scheme_level`, `scheme_beneficiary_role`, `income_cap_status`, `age_min_status`, `age_max_status`, `docs_status`). *(Note: includes `income_margin_normalized` and `age_in_bounds_flag`, which were later excluded from Model 2's stricter fairness schema.)*
  - *Variant B Residual (19 features):* Identical except omitting `semantic_similarity`.
- **Split (`train_val_test_splits.json`):** `10` train / `2` val / `3` test scenario families (`800 / 160 / 240` rows; `12` test queries). Zero family overlap.
- **Test Metrics (`ml-engine/reports/training_evaluation_report.md:21-25` & `ML_BASELINE_INDEPENDENT_AUDIT.md:118-132`):**
  - Heuristic Baseline (`0.6*sim + 0.2*state + 0.2*cat`): `P@5 = 0.6000`, `R@5 = 0.5360`, `NDCG@5 = 0.7771`
  - **Variant A (Hybrid LambdaRank):** `P@5 = 0.8167`, `R@5 = 0.8037`, `NDCG@5 = 1.0000` *(Per `ML_BASELINE_INDEPENDENT_AUDIT.md:134-152`, `NDCG@5 = 1.0000` is an artifact of 11/12 test queries having single-class positive sets `{Grade 0, Grade 1}` and circular reconstruction of teacher split thresholds on `semantic_similarity`, `category_match_flag`, `persona_match_flag`.)*
  - **Variant B (Residual LambdaRank):** `P@5 = 0.5167`, `R@5 = 0.5224`, `NDCG@5 = 0.5743` (`best_iter = 1`).

#### B. Model 2: RandomForestClassifier & XGBClassifier (`model2_data_prep.py`, `train_recommendation_models.py`)
- **Feature List (8 features in `model2_data_prep.py:30-39` & `model2_recommender_metadata.json:7-16`):**
  1. `semantic_similarity`
  2. `state_match_level` (`2` matching state, `1` Central/All India, `0` out-of-state)
  3. `sector_match_flag`
  4. `adjacent_sector_flag`
  5. `persona_match_flag`
  6. `is_central_scheme`
  7. `scheme_verified_prior`
  8. `log_scheme_recommendations`
- **Critical Feature Degeneracy Finding (`model2_data_prep.py:128-171`, verified empirically):** On `beneficiary_scheme_training_set.csv`, **3 of the 8 features are exact constants with zero variance**:
  - `adjacent_sector_flag`: `nunique=1`, all `0` (`sector` column absent from CSV).
  - `scheme_verified_prior`: `nunique=1`, all `1` (hardcoded `1` in lines `162-165`).
  - `log_scheme_recommendations`: `nunique=1`, all `0.0` (`recommendation_count` absent from CSV).
  - Direct inspection of `feature_importances_` confirms `0.0` importance for all three features in both `RandomForestClassifier` and `XGBClassifier`; `semantic_similarity` (`0.765` RF / `0.6609` XGB) and `sector_match_flag` (`0.1842` RF / `0.2231` XGB) dominate.
- **Split (`model2_recommender_metadata.json:17-43`):** `9 / 3 / 3` scenario families (`720 / 240 / 240` rows; `36 / 12 / 12` queries). Zero family overlap. Class imbalance handled via `class_weight="balanced"` (RF) and `compute_sample_weight("balanced", y_train)` (XGB), zero SMOTE.
- **Recorded Metrics (`model2_recommender_metadata.json:56-230`):**
  - *Validation (12 queries, support: `Grade 0=169, Grade 1=70, Grade 2=1`):*
    - **RandomForest:** `Macro F1 = 0.9966`, `NDCG@3 = 1.0`, `NDCG@5 = 1.0`, `P@1 = 1.0`, `P@3 = 0.9722`, `MRR = 1.0`.
    - **XGBoost (Selected Champion):** `Macro F1 = 1.0`, `NDCG@3 = 1.0`, `NDCG@5 = 1.0`, `P@1 = 1.0`, `P@3 = 0.9722`, `MRR = 1.0`. *(Note: `remediation/reports/MODEL2_SCHEME_RECOMMENDATION_EVALUATION_REPORT.md:80` lists Validation `P@3 = 0.9444`, diverging slightly from `0.9722` recorded in `model2_recommender_metadata.json:62,131`.)*
  - *Held-Out Test (12 queries, support: `Grade 0=186, Grade 1=53, Grade 2=1`):*
    - **RandomForest:** `Macro F1 = 1.0`, `NDCG@3 = 1.0`, `NDCG@5 = 1.0`, `P@1 = 1.0`, `P@3 = 0.9167`, `MRR = 1.0` (Confusion Matrix: `[[186,0,0],[0,53,0],[0,0,1]]`).
    - **XGBoost (Champion):** `Macro F1 = 0.9920`, `NDCG@3 = 0.9933`, `NDCG@5 = 0.9933`, `P@1 = 1.0`, `P@3 = 0.9167`, `MRR = 1.0` (Confusion Matrix: `[[184,2,0],[0,53,0],[0,0,1]]`).
  - *Scientific Caveat:* Validation/test `Grade 2` support is **1 sample (`N=1`)**, making `Macro F1` and Grade 2 precision/recall (`1.0000`) statistically non-robust.

#### C. Model 3: Exploratory Isolation Forest (`model3_data_prep.py`, `train_anomaly_detector.py`)
- **Feature List (14 PII-free structural/regex features, `model3_data_prep.py:31-46`):** `ocr_char_count`, `ocr_word_count`, `alphanumeric_char_ratio`, `ocr_line_count`, `avg_word_length`, `file_size_bytes`, `file_size_to_char_ratio`, `missing_expected_field_count`, `aadhaar_pattern_valid`, `pan_pattern_valid`, `ifsc_pattern_valid`, `income_numerical_plausible`, `age_numerical_plausible`, `is_unclassified_doc`.
- **Training Population & Contamination:** Fitted on `N = 23` operational PDFs (`contamination = 0.08`, compared against `0.05`; in-sample outlier rate `2/23 = 8.7%`). Inspection of `model3_anomaly_metadata.json:29-283` reveals those `23` rows represent **only 7 distinct files** repeated multiple times (`sample aadhar.pdf` $\times 6$, `03_income_certificate.pdf` $\times 4$, etc.).
- **Evaluated Behavior (`model3_anomaly_metadata.json:306-533` & live check across current 128 MySQL docs):**
  - On `27` held-out test-suite documents: flagged `3/27` — specifically **valid high-resolution PNG certificates** (IDs 90, 91, 93; `~2.5 MB`, scores `-0.0694`, `-0.0683`), due to unscaled `file_size_bytes` shift from training PDFs (`1.8 KB–129 KB`).
  - Failed to flag the junk receipt (`doc 41 supermarket_receipt_invalid.pdf`, score `+0.0602`, `supermarket_receipt_detected_as_anomaly: false`).
  - Failed to flag **`0 / 43` operational anomaly candidates** (at training) and **`0 / 71` current operational anomaly candidates** (scores `+0.0163` to `+0.1213`), including 5-byte corrupted test files and `OCR_FAILED` rows.
  - **Status:** Strictly `IMPLEMENTED BUT NOT FULLY VERIFIED` (exploratory offline model only; not integrated into workflow state or UI).

---

## 8. FastAPI & Spring Boot Integration Status

- **FastAPI Microservice:** **`NOT IMPLEMENTED`**
  - Although `PHASE2_PROJECT_ANALYSIS.md:484-563` and `ml-engine/README.md:16` describe a Python FastAPI server on port `8000` (`POST /api/v1/recommend`, `GET /api/v1/health`) with a Resilience4j circuit breaker in Spring Boot, **no FastAPI application, `uvicorn` entrypoint, or `RestTemplate`/`WebClient`/Resilience4j ML client exists anywhere in the repository**.
- **Spring Boot Backend:** **`IMPLEMENTED AND VERIFIED`**
  - Operates independently on port `8080` (`SchemeRecommendationService.java` handles recommendation deterministically via lexical + domain scoring; `EligibilityRankingService.java` handles AIBERA).
- **Frontend SPA (`frontend/`):** **`IMPLEMENTED AND VERIFIED`**
  - All API modules (`workflows.ts`, `documents.ts`, `schemes.ts`, `admin.ts`) point cleanly to Spring Boot `/api/*` endpoints via `frontend/src/api/client.ts` and Vite's `/api` proxy (`vite.config.ts:37-42`). `tsc --noEmit` passes with exit code `0`.

---

## 9. Test Results & Reproducible End-to-End Workflows

### 9.1 Automated Backend Test Suite (`backend/target/surefire-reports/*.txt`, run `2026-11-30 14:47–14:48 IST` after final backend edits)
All **11 test suites (89 tests total)** passed with **0 failures, 0 errors, 0 skipped**: **`IMPLEMENTED AND VERIFIED`** *(Note: tests were NOT re-executed during this read-only audit because `Phase10IntegrationTest` writes synthetic workflows/documents to the live MySQL database.)*

| Test Class | Tests | Failures / Errors / Skipped | Scope & Mocking Notes |
| :--- | :---: | :---: | :--- |
| `BeneficiaryExtractionServiceTest` | 12 | 0 / 0 / 0 | Regex extraction, name cleaning, collegiate context, `student=null` on 12th marksheet |
| `EligibilityRankingServiceTest` | 22 | 0 / 0 / 0 | Mocked repos; mandatory doc matching, pending college enrollment, conditionals, conflicts |
| `BeneficiarySystemV2ApplicationTests` | 1 | 0 / 0 / 0 | Full Spring Boot context load against MySQL 8.0.40 |
| `BeneficiaryProfileFusionServiceTest` | 3 | 0 / 0 / 0 | Source authority priority, conflict detection, marksheet invariant |
| `DocumentClassificationServiceTest` | 2 | 0 / 0 / 0 | Classifier pattern checks |
| `Phase10IntegrationTest` | 18 | 0 / 0 / 0 | Live `@SpringBootTest(RANDOM_PORT)` + MySQL; mocks `@MockitoBean GeminiIntentService` and `OcrService` |
| `PdfReportServiceTest` | 11 | 0 / 0 / 0 | PDFBox output signature, 2-page count assertion, status banners, deduplication, 4-tier checklist |
| `GovernmentSchemeSeedDataTest` | 4 | 0 / 0 / 0 | Seeding logic checks |
| `DeterministicIntentServiceTest` | 4 | 0 / 0 / 0 | Need-to-intent deterministic parsing |
| `PmUspDocumentRequirementsTest` | 7 | 0 / 0 / 0 | Fresh/renewal/disability/category requirement resolution for Scheme 3278 |
| `SchemeRecommendationServiceTest` | 5 | 0 / 0 / 0 | Top-5 lexical ranking, state filtering, domain mismatch exclusion |
| **TOTAL** | **89** | **0 / 0 / 0** | **100% Pass on latest backend code** |

### 9.2 Reproducible End-to-End Workflows
1. **Curated E2E Test Suite (`test-documents/README.md`):** **`IMPLEMENTED AND VERIFIED`**
   - `TC1_Eligible_Student`: Citizen need + Aadhaar + Income Cert + Student Cert $\to$ `ELIGIBLE` (or with Workflow 59's Class 12 Marksheet + Income Cert on Scheme 3278 $\to$ `INSUFFICIENT_INFORMATION` with `missingFields: ["student"]`, verified live on `2026-11-30` returning 2-page PDF `SBAI-WF59-EF2746CF`).
   - `TC2_Eligible_Farmer_TN`: Tamil Nadu farmer need + Farmer Aadhaar + Patta + Bank Passbook on PMFBY TN $\to$ `ELIGIBLE`.
   - `TC3_Identity_Conflict_ManualReview`: Mismatched Aadhaar (`Mahitha`) vs Student Cert (`Ananya`) $\to$ `MANUAL_REVIEW`.
   - `TC4_Income_Exceeds_Cap_Ineligible`: Income `450,000` against `100,000` cap $\to$ `INELIGIBLE`.
   - `TC5_Missing_Student_Doc_InsufficientInfo`: Aadhaar only $\to$ `INSUFFICIENT_INFORMATION` (`missingFields: ["student", "documents"]`).
   - `TC6_Caste_Category_Check`: `SC_PASS` vs `GENERAL_FAIL` caste certificate validation.
   - `TC7_Invalid_Junk_Document`: `supermarket_receipt_invalid.pdf` $\to$ HTTP `422 Unprocessable Entity` (`OCR_FAILED`).
2. **Offline ML Reproduction Pipeline (`ml-engine/`):** **`IMPLEMENTED BUT NOT FULLY VERIFIED`** *(depends on MySQL & synthetic assumptions; outputs verified on disk)*.
   - Dataset & embeddings: `python generate_dataset.py` $\to$ Safety audit: `python feature_audit.py` $\to$ LightGBM: `python train_model.py && python evaluate_model.py` $\to$ Model 2: `python ml-engine/src/model2_validation.py && python ml-engine/train_recommendation_models.py` $\to$ Model 3: `python ml-engine/src/model3_validation.py && python ml-engine/train_anomaly_detector.py`.

---

## 10. Known Limitations, Incomplete Modules & Unsupported Claims

1. **Zero Human Ground-Truth Labels (`NOT IMPLEMENTED` / Pending Annotation):**
   - Both `remediation/annotation/annotator_A_sheet.csv` and `annotator_B_sheet.csv` have **0 / 500** rows annotated. No IEEE paper claim of human relevance accuracy, precision, or Kappa agreement can be made until dual-blind annotation and adjudication finish.
2. **Synthetic Label Degeneracy & Single-Sample Grade 2 Evaluation (`IMPLEMENTED BUT NOT FULLY VERIFIED`):**
   - `beneficiary_scheme_training_set.csv` has **0 Grade 3** rows and only **11 Grade 2** rows (only **1** in validation and **1** in test). Model 2 RF/XGB `Macro F1 >= 0.99` and LightGBM Variant A `NDCG@5 = 1.0000` reflect **synthetic teacher rule reconstruction**, not generalization to real user preferences.
3. **Three Constant Features in Model 2 Training Matrix (`IMPLEMENTED BUT NOT FULLY VERIFIED`):**
   - `adjacent_sector_flag` (all `0`), `scheme_verified_prior` (all `1`), and `log_scheme_recommendations` (all `0.0`) carry zero variance on `beneficiary_scheme_training_set.csv` (`model2_data_prep.py:128-171`).
4. **Model 3 Isolation Forest Unusable for Corruption/Junk Detection (`IMPLEMENTED BUT NOT FULLY VERIFIED`):**
   - Trained on `N=23` rows comprising **only 7 unique PDF files**, without feature scaling. It misses **0 / 71** operational anomaly/5-byte/failed rows and `supermarket_receipt_invalid.pdf`, while falsely flagging valid 2.5 MB PNG certificates.
5. **FastAPI Service, FAISS Index, Authentication & ML-Triggered `MANUAL_REVIEW` Workflow Routing (`NOT IMPLEMENTED`):**
   - No FastAPI app, no FAISS/ChromaDB vector index, no Spring Security/JWT auth (`AdminSchemeController.java:70`), and `BeneficiaryWorkflow.status` does not contain a `MANUAL_REVIEW` enum value (`WorkflowStatus.java:3-9`), contradicting `remediation/reports/MODEL3_ANOMALY_DETECTION_EXPLORATORY_REPORT.md:124-126`.
6. **Scheme Data Verification Backlog & Hardcoded UI/PDF Copy (`IMPLEMENTED BUT NOT FULLY VERIFIED`):**
   - **4,691 / 4,703** imported schemes remain `verified = false` in MySQL, and structured numeric caps (`income_max`: `16.54%`, `age_max`: `16.69%`) are sparse.
   - `PdfReportService.java:640-715` embeds PM-USP-specific scholarship amounts and NSP ITR/OTR guidance inside `renderSchemeAndBenefits()` / `renderRequiredDocumentsChecklist()` / `renderHowToApply()` for generic scheme rendering, and `BeneficiaryWorkflowController.java:294-372` contains dedicated PM-USP document resolution.
7. **Frontend / UI Polish & Minor Consistency Gaps (`IMPLEMENTED BUT NOT FULLY VERIFIED`):**
   - `NeedInput.tsx:53` displays `"Step 1 of 8"` even though `WorkflowShell.tsx:5-12` defines 6 stepper labels (`Need`, `Schemes`, `Documents`, `Profile`, `Eligibility`, `Apply`).
   - `EligibilityResult.tsx:408-412` renders `"✕ Does Not Meet Requirement"` in red for any criterion with `matched === false`, rather than showing `"Pending verification"` in amber when `status === 'INSUFFICIENT_INFORMATION'` (unlike `PdfReportService.java:543-556`).
   - `EligibilityResult.tsx:783` hides `"View Application Guide →"` when `status === 'INSUFFICIENT_INFORMATION'`.
   - `BeneficiaryExtractionService.KNOWN_STATES` (`lines 27-33`) covers 22 states vs. 36 in `SchemeRecommendationService.INDIAN_STATES` (`lines 18-25`).
8. **Stale Project Documentation (`STARTUP_READINESS_REPORT.md`):**
   - Incorrectly states "Spring Boot 3.x" and "iText" instead of actual **Spring Boot `4.1.0`** and **Apache PDFBox `3.0.8`**. Any IEEE manuscript must report the exact verified versions in Section 2.2 above.
