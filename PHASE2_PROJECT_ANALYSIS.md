# Smart Benefit AI – Digital Beneficiary Identification System
## Phase 2 Technical Analysis & Architecture Specification
**Document:** `PHASE2_PROJECT_ANALYSIS.md`  
**Date:** November 2026  
**Status:** Complete — Pending User Review & Approval  
**Focus:** Design of an ML-Based Intelligent Government Scheme Recommendation Engine (Integrating with Existing AIBERA Rule Engine)

---

## 1. Executive Summary & Context

The **Smart Benefit AI – Digital Beneficiary Identification System** is designed to eliminate information asymmetry, administrative overhead, and eligibility verification delays in Indian public welfare delivery. 

In **Phase 1**, the system achieved an operational end-to-end pipeline:
1. **Natural Language Need Ingestion:** Accepts unformatted citizen need statements.
2. **Deterministic & LLM Intent Extraction:** Categorizes need into categories, beneficiary types, and domain keywords.
3. **Heuristic Scheme Recommendation:** Selects Top-5 candidate schemes using lexical token counts and state constraints.
4. **Document Ingestion & OCR:** Extracts text from uploaded citizen credentials (Aadhaar, Income Certificate, Student Certificate, Bank Passbook, Caste Certificate, Land Records) using Tesseract and Apache PDFBox.
5. **Multi-Document Profile Fusion:** Resolves values across documents using an authoritative source hierarchy while detecting identity conflicts.
6. **AIBERA (AI-Based Eligibility and Recommendation Algorithm):** Deterministically evaluates fused citizen data against statutory rules (income caps, age limits, caste, gender, state residency, occupational status) and outputs human-readable explanations.

### The Objective for Phase 2
Phase 1 relies on a heuristic, lexical token-matching scoring model (`SchemeRecommendationService.java`) for the initial scheme retrieval. While functional for test scenarios, lexical matching struggles with vocabulary mismatch (e.g., *"heavy rain ruined my paddy crop"* failing to surface *"PM Fasal Bima Yojana"*), cannot weigh complex cross-feature interactions, and cannot learn from historical eligibility patterns.

**Phase 2 Objective:** Develop an actual **Machine Learning-based Intelligent Recommendation Engine** that operates as an intelligent retrieval and ranking system, working in tandem with the statutory compliance gate (**AIBERA**).

---

## 2. Codebase Structure & Architectural Inventory

### 2.1 Backend Architecture (Spring Boot 4.1.0 / Java 22)
The backend is structured under `com.example.beneficiary_system_v2`:

```
backend/src/main/java/com/example/beneficiary_system_v2/
├── BeneficiarySystemV2Application.java
│
├── ai/                                # Intent & Attribute Extraction
│   ├── BeneficiaryData.java           # 18-field extracted profile record
│   ├── BeneficiaryExtractionService.java # Regex & heuristic OCR text parser
│   └── GeminiIntentService.java       # Fallback LLM intent classification (gemini-3.5-flash)
│
├── algorithm/                         # AIBERA Rule-Based Eligibility Engine
│   ├── EligibilityCriterion.java      # Per-criterion evaluation result DTO
│   ├── EligibilityEvaluationResponse.java # Comprehensive evaluation response
│   ├── EligibilityRankingService.java # Core deterministic evaluation engine
│   ├── EligibilityStatus.java         # Enum: ELIGIBLE, INELIGIBLE, MANUAL_REVIEW, INSUFFICIENT_INFO
│   └── SchemeResults.java             # Boolean record of 8 evaluated criteria
│
├── document/                          # Document Processing & Profile Fusion
│   ├── BeneficiaryProfileFusionService.java # Multi-document profile merger & conflict detector
│   ├── BeneficiaryProfileResponse.java # Fused profile DTO
│   ├── ConflictValue.java / ProfileConflict.java # Cross-document mismatch tracking
│   ├── Document.java                  # JPA Entity for uploaded files
│   ├── DocumentClassification.java    # Enum: AADHAAR, PAN, BANK_PASSBOOK, etc.
│   ├── DocumentClassificationService.java # Heuristic document classifier
│   ├── DocumentController.java        # REST endpoint: POST /api/documents/upload
│   ├── DocumentRepository.java        # JPA Repository for documents
│   ├── DocumentService.java           # OCR & extraction orchestrator
│   ├── DocumentStatus.java            # Enum: UPLOADED, OCR_PROCESSED, CLASSIFIED_AND_EXTRACTED, OCR_FAILED
│   ├── LocalFileStorageService.java   # Filesystem storage service (uploads/)
│   └── OcrService.java                # Tesseract OCR & PDFBox renderer
│
├── explainability/                    # Public Accountability
│   └── ExplainabilityService.java     # Deterministic pass/fail checklist generator
│
├── scheme/                            # Scheme Catalog & Administration
│   ├── AdminSchemeController.java     # REST endpoint: /api/admin/schemes
│   ├── GovernmentScheme.java          # Core JPA Entity (mapped to government_schemes)
│   ├── GovernmentSchemeController.java # Public REST endpoint: /api/schemes
│   ├── GovernmentSchemeRepository.java# Spring Data JPA Repository (findAll, findByActiveTrue)
│   ├── GovernmentSchemeSeedData.java  # Fallback manual scheme seed data
│   ├── GovernmentSchemeService.java   # Scheme CRUD operations
│   ├── ImportResult.java              # CSV import outcome DTO
│   ├── SchemeDatasetInspector.java    # Dataset health & schema utility
│   ├── SchemeImportService.java       # Bulk CSV parser & DB ingestor
│   └── SchemeRequest.java             # Scheme creation/update payload
│
└── workflow/                          # Citizen Lifecycle Orchestration
    ├── ApplicationInfoResponse.java   # Scheme guidance & submission links
    ├── BeneficiaryWorkflow.java       # JPA Entity for citizen workflow sessions
    ├── BeneficiaryWorkflowController.java # Primary workflow REST API (/api/workflows)
    ├── BeneficiaryWorkflowRepository.java # JPA Repository for workflows
    ├── CreateWorkflowRequest.java     # Input payload { need: string }
    ├── DeterministicIntentService.java# Rule-based intent parser & token extractor
    ├── DocumentRequirement.java       # Document type & mandatory flag DTO
    ├── SchemeRecommendationService.java # Existing heuristic lexical ranking engine
    ├── SchemeSelectionResponse.java   # Scheme selection response DTO
    ├── SchemeSelectionService.java    # Workflow-scheme association logic
    ├── WorkflowDetailsResponse.java   # Workflow details with recommended schemes
    ├── WorkflowIntent.java            # Intent DTO (category, beneficiaryType, keywords)
    ├── WorkflowScheme.java            # JPA Entity linking workflow & scheme
    ├── WorkflowSchemeRepository.java  # Repository for workflow-scheme joins
    └── WorkflowStatus.java            # Enum: CREATED, SCHEMES_RECOMMENDED, etc.
```

### 2.2 Frontend Architecture (React 19 / Vite / Tailwind CSS / TypeScript)
The frontend is a single-page application built with modular feature domains:

```
frontend/src/
├── api/                               # Typed Axios/Fetch Clients
│   ├── admin.ts                       # Admin CRUD & bulk import APIs
│   ├── client.ts                      # Base HTTP client with error interceptors
│   ├── documents.ts                   # Document upload API
│   ├── schemes.ts                     # Scheme catalog search API
│   └── workflows.ts                   # Workflow lifecycle APIs
│
├── features/citizen-dashboard/        # Citizen End-to-End Workflow (Steps 1–5)
│   ├── NeedInput.tsx                  # Step 1: Natural-language citizen need input
│   ├── RecommendedSchemes.tsx         # Step 2: Top-5 recommendation selection
│   ├── DocumentUpload.tsx             # Step 3: Drag-and-drop document upload
│   ├── ProfileReview.tsx              # Step 4: Fused profile inspection & conflict resolution
│   ├── EligibilityResult.tsx          # Step 5: Evaluated criteria, pass/fail status & actual reasons
│   ├── ApplicationGuidance.tsx        # Step 6: Official links, application steps & docs
│   ├── WorkflowHistory.tsx            # Session resumption & past workflows
│   ├── WorkflowRouter.tsx             # Dynamic workflow state router
│   └── WorkflowShell.tsx              # Progress bar stepper layout
│
├── features/moderator/                # Administrative & Verification Portal
│   ├── ModeratorDashboard.tsx         # Scheme stats & review queues
│   ├── SchemeTable.tsx                # Scheme directory with search & toggle
│   ├── SchemeEditor.tsx               # Scheme attribute editor
│   └── BulkImport.tsx                 # CSV upload portal
│
├── features/scheme-catalog/           # Public Scheme Exploration
│   ├── SchemeCatalog.tsx              # Filterable scheme directory
│   └── SchemeDetail.tsx               # Comprehensive scheme view
│
└── lib/                               # Data models & utilities
    ├── types.ts                       # TypeScript interfaces mirroring Java DTOs
    └── enums.ts                       # Status & classification enums
```

---

## 3. Database Schema & Empirical Scheme Attribute Analysis

The application connects to a MySQL 8.0 database (`beneficiary_system_v2`) containing 4 tables:

```mermaid
erDiagram
    beneficiary_workflows ||--o{ workflow_schemes : contains
    government_schemes ||--o{ workflow_schemes : referenced_in
    beneficiary_workflows ||--o{ documents : owns

    beneficiary_workflows {
        bigint id PK
        tinytext raw_need
        tinytext intent_json
        varchar status
        datetime created_at
        datetime updated_at
    }

    workflow_schemes {
        bigint id PK
        bigint workflow_id FK
        bigint scheme_id FK
        bit recommended
        bit selected
    }

    documents {
        bigint id PK
        bigint workflow_id FK
        varchar file_name
        varchar file_type
        bigint file_size
        varchar status
        longtext beneficiary_json
        datetime upload_time
    }

    government_schemes {
        bigint id PK
        varchar scheme_name UK
        varchar category
        varchar state
        varchar level
        varchar beneficiary_type
        bigint income_max
        int age_min
        int age_max
        varchar gender_criteria
        varchar caste_criteria
        bit bpl_required
        bit disability_required
        varchar residence_criteria
        longtext keywords
        longtext description
        longtext benefits
        longtext eligibility
        longtext documents_required
        bit active
        bit verified
    }
```

### 3.1 Empirical Coverage of the 4,703 Seeded Schemes
An automated inspection of all 4,703 records in MySQL reveals the exact attribute availability:

| Scheme Column | SQL Data Type | Available Non-Null Rows | Coverage % | ML Utility Assessment |
| :--- | :--- | :---: | :---: | :--- |
| `scheme_name` | `varchar(500)` | 4,703 / 4,703 | **100.0%** | Primary text feature / Title embedding |
| `category` | `varchar(255)` | 4,703 / 4,703 | **100.0%** | Categorical feature (10 primary clusters) |
| `state` | `varchar(255)` | 4,703 / 4,703 | **100.0%** | Categorical feature (36 States/UTs + All India) |
| `level` | `varchar(255)` | 4,701 / 4,703 | **100.0%** | Binary flag: `Central` vs `State` |
| `keywords` | `longtext` | 4,703 / 4,703 | **100.0%** | Lexical feature / Token embedding |
| `description` | `longtext` | 4,699 / 4,703 | **99.9%** | Dense semantic text embedding |
| `benefits` | `longtext` | 4,699 / 4,703 | **99.9%** | Dense benefit text embedding |
| `eligibility` | `longtext` | 4,699 / 4,703 | **99.9%** | Dense unstructured rules embedding |
| `documents_required` | `longtext` | 4,686 / 4,703 | **99.6%** | Document-readiness feature match |
| `gender_criteria` | `varchar(255)` | 4,692 / 4,703 | **99.8%** | Demographic constraint (`all`, `female`, `male`) |
| `caste_criteria` | `varchar(255)` | 4,692 / 4,703 | **99.8%** | Social category constraint (`[]`, `SC`, `ST`, `OBC`) |
| `residence_criteria` | `varchar(255)` | 4,692 / 4,703 | **99.8%** | Geographic constraint (`both`, `rural`, `urban`) |
| `beneficiary_type` | `varchar(255)` | 4,628 / 4,703 | **98.4%** | Target entity: `Individual`, `Farmer`, `Student`, etc. |
| `department` | `varchar(255)` | 4,410 / 4,703 | **93.8%** | Administrative authority |
| `ministry` | `varchar(255)` | 681 / 4,703 | 14.5% | Central ministry level identifier |
| `age_min` | `int` | 1,041 / 4,703 | 22.1% | Numerical constraint (Sparse; default 0) |
| `age_max` | `int` | 783 / 4,703 | 16.6% | Numerical constraint (Sparse; default 120) |
| `income_max` | `bigint` | 778 / 4,703 | 16.5% | Numerical constraint (Sparse; default Unlimited) |
| `disability_required` | `bit(1)` | 308 / 4,703 | 6.5% | Sparse binary indicator |
| `bpl_required` | `bit(1)` | 157 / 4,703 | 3.3% | Sparse binary indicator |

### Critical ML Finding from Data Exploration:
1. **Dense vs. Sparse Features:** Textual narratives (`description`, `benefits`, `keywords`, `eligibility`) and top-level demographics (`state`, `category`, `gender_criteria`, `caste_criteria`, `beneficiary_type`) have **98% to 100% complete coverage**. They form an ideal baseline for both dense vector embeddings (Bi-Encoder) and tabular classification.
2. **Numeric Sparsity:** Strict statutory numeric limits (`income_max`, `age_min`, `age_max`) are populated in ~17–22% of rows because many state schemes encapsulate rules inside free-text `eligibility`. The ML system must treat missing numeric caps as **unconstrained** (e.g. `income_max = None` implies no specific cap recorded), while AIBERA applies parsing heuristics for edge rules.

---

## 4. Beneficiary Profile Lifecycle: Creation, Storage & Fusion

### 4.1 Ingestion & Heuristic Extraction Pipeline
When a citizen uploads a document in Step 3 (`POST /api/documents/upload?workflowId=X`):
1. **File Storage:** `LocalFileStorageService.java` writes the raw byte stream to `uploads/`.
2. **OCR Parsing:** `OcrService.java` executes Tesseract OCR (rendering PDFs to images via PDFBox if required).
3. **Classification:** `DocumentClassificationService.java` detects keywords:
   - Contains *"Government of India"*, *"Aadhaar"*, or 12-digit patterns &rarr; `AADHAAR`
   - Contains *"Income Certificate"*, *"Tehsildar"*, *"Annual Income"* &rarr; `INCOME_CERTIFICATE`
   - Contains *"Bonafide"*, *"College"*, *"Enrollment"*, *"Student"* &rarr; `STUDENT_CERTIFICATE`
   - Contains *"Passbook"*, *"IFSC"*, *"Account Number"* &rarr; `BANK_PASSBOOK`
   - Contains *"Caste"*, *"Community"*, *"SC/ST/OBC"* &rarr; `CASTE_CERTIFICATE`
   - Contains *"Patta"*, *"Adangal"*, *"Chitta"*, *"Land Survey"* &rarr; `FARMER_LAND_RECORD`
4. **Regex Extraction:** `BeneficiaryExtractionService.java` runs targeted regex heuristics over OCR text to populate `BeneficiaryData`.
5. **Persistence:** The extracted `BeneficiaryData` is serialized to JSON and stored directly into `documents.beneficiary_json`.

### 4.2 Multi-Document Fusion & Conflict Detection Engine
Unlike monolithic systems, **there is NO standalone `beneficiary_profile` table in MySQL**. A citizen profile is an ephemeral aggregate computed on-demand:

```mermaid
flowchart TD
    D1["Document 1: Aadhaar (beneficiary_json)"] --> F["BeneficiaryProfileFusionService.fuse(workflowId)"]
    D2["Document 2: Income Cert (beneficiary_json)"] --> F
    D3["Document 3: Student Cert (beneficiary_json)"] --> F
    
    F --> C{"Discrepancy Check"}
    C -->|Distinct Values Found| CF["Flag ProfileConflict (field, values, sources)"]
    C -->|No Mismatch| AC["Select Value by Authoritative Source Priority"]
    
    CF --> PO["BeneficiaryProfileResponse (conflictDetected=true)"]
    AC --> PO
    PO --> AIBERA["AIBERA Policy Gate"]
```

#### Authoritative Source Priority Hierarchy:
When values differ across uploaded certificates, `BeneficiaryProfileFusionService.java` resolves them according to domain authority:
* `fullName`, `dateOfBirth`, `gender`, `address`, `state` &rarr; **`AADHAAR`** (Priority 0)
* `annualIncome` &rarr; **`INCOME_CERTIFICATE`** (Priority 0)
* `student` status &rarr; **`STUDENT_CERTIFICATE`** (Priority 0)
* `category` (Caste) &rarr; **`CASTE_CERTIFICATE`** (Priority 0)
* `panNumber` &rarr; **`PAN`** (Priority 0)
* `accountHolderName`, `accountNumber`, `ifscCode`, `bankName` &rarr; **`BANK_PASSBOOK`** (Priority 0)
* Any non-authoritative document type &rarr; Priority 1; `UNKNOWN` &rarr; Priority 2.

**Policy Gate:** If distinct values exist across documents for any identity attribute (e.g. `fullName: "Ananya Testperson"` on Student ID vs `"Mahitha K"` on Aadhaar), a `ProfileConflict` is registered. This triggers an immediate block at the AIBERA gate (`MANUAL_REVIEW`), preventing automated benefit disbursement under conflicting identities.

---

## 5. AIBERA Engine Deep Dive (Deterministic Eligibility Evaluation)

**AIBERA** (`EligibilityRankingService.java`) is the statutory verification core. It operates with zero hallucination and strict deterministic logic:

### 5.1 The Two Hard Gates
1. **Conflict Gate:**
   ```java
   if (profile.conflictDetected()) {
       return new EligibilityEvaluationResponse(..., EligibilityStatus.MANUAL_REVIEW, ...);
   }
   ```
   If cross-document conflict exists, evaluation aborts immediately.
2. **Missing Information Gate:**
   ```java
   List<String> missingFields = missingFields(data, criteria);
   if (!missingFields.isEmpty()) {
       return new EligibilityEvaluationResponse(..., EligibilityStatus.INSUFFICIENT_INFORMATION, ...);
   }
   ```
   If a scheme mandates student status, income verification, or residency and the citizen has not uploaded the corresponding document, evaluation returns `INSUFFICIENT_INFORMATION`.

### 5.2 Deterministic Criteria Evaluation Matrix

```mermaid
flowchart TD
    SUB["Evaluate Request"] --> G1{"Conflict Detected?"}
    G1 -- Yes --> MR["MANUAL_REVIEW (Action: Human Officer Review)"]
    G1 -- No --> G2{"Mandatory Fields Missing?"}
    G2 -- Yes --> II["INSUFFICIENT_INFORMATION (Action: Prompt Document Upload)"]
    G2 -- No --> CRIT["Evaluate 8 Rules"]

    CRIT --> R1["1. State Match (State == Scheme.State || 'All India')"]
    CRIT --> R2["2. Gender Match (Gender == Scheme.Gender || 'all')"]
    CRIT --> R3["3. Age Match (Scheme.AgeMin <= Age <= Scheme.AgeMax)"]
    CRIT --> R4["4. Income Match (AnnualIncome <= Scheme.IncomeMax)"]
    CRIT --> R5["5. Student Match (!Required || student == true)"]
    CRIT --> R6["6. Farmer Match (!Required || farmer == true)"]
    CRIT --> R7["7. Category Match (Caste in Scheme.CasteCriteria)"]
    CRIT --> R8["8. Occupation Match (Occupation == Scheme.Occupation)"]

    R1 & R2 & R3 & R4 & R5 & R6 & R7 & R8 --> ALL{"All 8 Satisfied?"}
    ALL -- Yes --> ELIG["ELIGIBLE (Action: Issue Application Dossier)"]
    ALL -- No --> INELIG["INELIGIBLE (Action: Display Exact Failed Reason)"]
```

### 5.3 Clear Reason Generation
When ineligible, `EligibilityRankingService.java` constructs structured failure messages:
* **Income Exceeded:** *"Income exceeds limit: Your annual income is ₹4,50,000, but scheme maximum allowed is ₹1,00,000."*
* **State Mismatch:** *"State mismatch: Your state is 'Tamil Nadu', but scheme is restricted to 'Uttarakhand'."*
* **Caste Mismatch:** *"Category mismatch: Your category is 'General', but scheme requires BC, MBC or DNC."*
* **Age Mismatch:** *"Age mismatch: Your age is 22 years, but required age is 60+ years."*

---

## 6. Machine Learning Attribute Inventory & Feature Space

To design the recommendation model, we map available attributes into mathematical feature spaces:

### 6.1 Beneficiary Feature Space ($\mathbf{x}_{\text{user}}$)

| Feature Name | Origin / Source | Type | Representation / Encoding | Missing Handling |
| :--- | :--- | :--- | :--- | :--- |
| `raw_need_text` | `beneficiary_workflows.raw_need` | Free Text | Dense Vector (768-d via Sentence-BERT / Gemini) | Empty string vector |
| `intent_category` | `WorkflowIntent.category` | Categorical | One-Hot / Target Encoding (10 classes) | `"GENERAL"` category |
| `intent_beneficiary_type` | `WorkflowIntent.beneficiaryType`| Categorical | One-Hot Encoding (`STUDENT`, `FARMER`, etc.) | `"GENERAL"` |
| `intent_benefit_type` | `WorkflowIntent.benefitType` | Categorical | One-Hot Encoding (`SUBSIDY`, `FINANCIAL`, etc.) | `"GENERAL_SUPPORT"` |
| `intent_keywords` | `WorkflowIntent.keywords` | Multi-Hot | TF-IDF / Multi-Hot bag of ~200 top vocabulary | Empty vector |
| `age` | `BeneficiaryData.dateOfBirth` | Continuous | Scaled integer: $(\text{Age} - 18) / 80$ | Impute median (30.0) |
| `gender` | `BeneficiaryData.gender` | Categorical | One-Hot (`male`, `female`, `other`) | Unknown category |
| `state` | `BeneficiaryData.state` | Categorical | One-Hot / Embedding (36 states + All India) | `"All India"` |
| `annual_income` | `BeneficiaryData.annualIncome` | Continuous | $\log_{10}(\text{income} + 1)$ normalized | Impute median / -1 flag |
| `category` (Caste) | `BeneficiaryData.category` | Categorical | One-Hot (`SC`, `ST`, `OBC`, `General`, `BC`) | `"General"` / Unknown |
| `is_student` | `BeneficiaryData.student` | Binary | 0 or 1 | 0 |
| `is_farmer` | `BeneficiaryData.farmer` | Binary | 0 or 1 | 0 |
| `available_docs_count` | `BeneficiaryData.availableDocuments`| Integer | Count of uploaded credentials | 0 |
| `has_aadhaar` | `availableDocuments` | Binary | 0 or 1 | 0 |
| `has_income_cert` | `availableDocuments` | Binary | 0 or 1 | 0 |

### 6.2 Scheme Feature Space ($\mathbf{x}_{\text{scheme}}$)

| Feature Name | Origin / Source | Type | Representation / Encoding | Missing Handling |
| :--- | :--- | :--- | :--- | :--- |
| `scheme_text` | `scheme_name + description + benefits` | Text | Dense Vector (768-d embedding) | Default scheme embedding |
| `category` | `government_schemes.category` | Categorical | Categorical Embedding / Target Encoding | Impute `"General"` |
| `state` | `government_schemes.state` | Categorical | Categorical Embedding (36 states) | `"All India"` |
| `level` | `government_schemes.level` | Binary | `Central` (1), `State` (0) | 0 |
| `beneficiary_type` | `government_schemes.beneficiary_type`| Categorical | One-Hot (`Individual`, `Farmer`, etc.) | `"Individual"` |
| `income_max` | `government_schemes.income_max` | Continuous | $\log_{10}(\text{cap} + 1)$ | Sentinel: $10^9$ (unbounded) |
| `has_income_cap` | Derived from `income_max` | Binary | 1 if cap specified, else 0 | 0 |
| `age_min` | `government_schemes.age_min` | Continuous | Normalized Age (0 to 100) | 0 |
| `age_max` | `government_schemes.age_max` | Continuous | Normalized Age (0 to 100) | 120 |
| `gender_criteria` | `government_schemes.gender_criteria`| Categorical | Multi-Hot (`all`, `female`, `male`) | `"all"` |
| `caste_criteria` | `government_schemes.caste_criteria` | Multi-Hot | Multi-Hot vector across all recognized castes | `[]` (unrestricted) |
| `bpl_required` | `government_schemes.bpl_required` | Binary | 0 or 1 | 0 |
| `disability_required`| `government_schemes.disability_required`| Binary | 0 or 1 | 0 |
| `required_docs_count`| `documents_required` | Integer | Count of parsed mandatory documents | 0 |

---

## 7. Gap Analysis: Missing Data for Training an ML Recommendation Model

In standard recommender systems (e.g. Netflix, Amazon), models train on millions of implicit interaction logs (clicks, impressions, watch-time) or explicit labels (ratings, purchases).

### 7.1 Existing Data Gaps in the Project

```
┌────────────────────────────────────────────────────────────────────────────┐
│                              CURRENT STATE                                 │
├───────────────────────────────┬────────────────────────────────────────────┤
│ Available Catalog:            │ 4,703 real Indian schemes (rich metadata)  │
│ Available Interaction Logs:   │ Only ~50 manual developer test workflows   │
│ Ground-Truth Relevance Labels:│ 0 explicit dataset pairs (Query ↔ Scheme)  │
│ Ground-Truth Conversion Logs: │ 0 historical citizen acceptance logs       │
└───────────────────────────────┴────────────────────────────────────────────┘
```

1. **Cold-Start Interaction Problem:** Because the system has not yet been deployed to thousands of live citizens, the database lacks historical user click-throughs, scheme selections, or administrative approvals.
2. **Vocabulary Mismatch in Need Queries:** Uncurated natural language inputs vary drastically (dialect, typos, colloquialisms).
3. **No Direct Ground-Truth Matrix:** There is no preexisting table `citizen_scheme_interactions(user_id, scheme_id, label)`.

### 7.2 The Solution: Ground-Truth Bootstrapping Strategy
To train a machine learning model **without generating fake statistics or dummy synthetic noise**, we will employ a **Domain-Knowledge-Guided Bootstrapping Pipeline**:

1. **AIBERA-Assisted Pseudo-Labeling:**
   - Use the 4,703 schemes in MySQL as the ground-truth rule book.
   - Sample realistic demographic vectors across Indian states, income brackets, age groups, and social categories (calibrated to real Indian demographic Census/NSSO distributions).
   - Pass each demographic profile through the deterministic AIBERA engine across all 4,703 schemes.
   - If AIBERA evaluates `ELIGIBLE` &rarr; ground-truth label $y = 1$.
   - If AIBERA evaluates `INELIGIBLE` &rarr; ground-truth label $y = 0$ (with exact failed constraint feature).
2. **Semantic Query-to-Scheme Ground Truth:**
   - For text matching, extract official scheme descriptions, benefits, and keywords.
   - Generate query variations using back-translation and domain synonym substitution (e.g. *"crop damage"* &harr; *"fasal bima"* &harr; *"agriculture loss subsidy"*).
   - Establish semantic positive pairs $(\text{query}_i, \text{scheme}_j)$ with hard negative mining against schemes from different states or non-matching domains.

---

## 8. Python ML Microservice & Spring Boot Integration Architecture

### 8.1 The Division of Responsibilities

```
┌─────────────────────────────────────────────────────────────────────────────────┐
│                       SMART BENEFIT AI ARCHITECTURE                             │
├───────────────────────────────────────┬─────────────────────────────────────────┤
│    PYTHON ML MICROSERVICE             │    JAVA SPRING BOOT BACKEND             │
│    (smartbenefit-ml-engine)           │    (beneficiary-system-v2)              │
├───────────────────────────────────────┼─────────────────────────────────────────┤
│ • Semantic Vector Embeddings          │ • Core Web APIs & Authentication       │
│ • Bi-Encoder Candidate Retrieval      │ • MySQL Database CRUD & Transactions    │
│ • Tabular Gradient Boosted Ranking    │ • File Upload Storage & Tesseract OCR   │
│ • Top-K Candidate Generation (K=20)   │ • Authoritative Profile Fusion Engine   │
│ • Model Training & Retraining MLOps   │ • Statutory AIBERA Rule Gate (Final 100%)│
│ • Model Inference Latency < 50ms      │ • Public Explainability & UI Generation │
└───────────────────────────────────────┴─────────────────────────────────────────┘
```

### 8.2 End-to-End System Sequence Diagram

```mermaid
sequenceDiagram
    autonumber
    actor Citizen
    participant UI as React Frontend
    participant SB as Spring Boot Backend
    participant ML as Python ML Service (FastAPI)
    participant DB as MySQL Database
    participant AIBERA as AIBERA Rule Engine

    Citizen->>UI: Submits Need ("Freeship for college in Uttarakhand")
    UI->>SB: POST /api/workflows { need }
    SB->>DB: Save Workflow (status: CREATED)
    
    rect rgb(240, 248, 255)
    note right of SB: Stage 1: Intelligent ML Retrieval & Ranking
    SB->>ML: POST /api/v1/recommend { query, state, beneficiary_type }
    ML->>ML: Vector Embedding + Bi-Encoder Similarity
    ML->>ML: Cross-Feature GBDT Reranking
    ML-->>SB: Returns Top-10 Ranked Scheme IDs [6, 1494, 2478, 3287, ...]
    end

    alt ML Microservice Unavailable (Circuit Breaker Trips)
        SB->>SB: Fallback to Deterministic SchemeRecommendationService
    end

    SB->>DB: Persist WorkflowScheme Recommendations
    SB-->>UI: Display Top Recommended Schemes
    
    Citizen->>UI: Selects Scheme & Uploads Documents (Aadhaar, Income, Student Cert)
    UI->>SB: POST /api/documents/upload
    SB->>SB: Run Tesseract OCR & BeneficiaryExtractionService
    
    Citizen->>UI: Clicks "Evaluate Eligibility"
    UI->>SB: POST /api/workflows/{id}/eligibility/evaluate
    
    rect rgb(255, 245, 238)
    note right of SB: Stage 2: Statutory Compliance Gate (AIBERA)
    SB->>SB: Fused Profile Assembly (BeneficiaryProfileFusionService)
    SB->>AIBERA: Evaluate Fused Profile against Selected Scheme Statutory Rules
    AIBERA-->>SB: Return Status (ELIGIBLE / INELIGIBLE) + Exact Failure Reasons
    end

    SB-->>UI: Display Final Result Banner + Failure Explanations + Checklist
```

### 8.3 Communication Protocol Specification

* **Protocol:** HTTP/REST over JSON (internal microservice network).
* **Port Allocation:** Spring Boot on `8080`, Python FastAPI on `8000`, Frontend on `8443`.
* **Resilience Pattern:** Spring Boot utilizes a **Circuit Breaker** (Resilience4j). If the Python service experiences latency $> 500\text{ms}$ or returns HTTP $5\text{xx}$, Spring Boot automatically falls back to `SchemeRecommendationService.java` with zero disruption to the user.

#### API Contract: Python ML Service (`smartbenefit-ml-engine`)

##### 1. Recommendation Endpoint
* **Endpoint:** `POST /api/v1/recommend`
* **Request Payload:**
```json
{
  "workflow_id": 50,
  "need_text": "Freeship for UG students in Uttarakhand",
  "detected_state": "Uttarakhand",
  "category": "Education",
  "beneficiary_type": "STUDENT",
  "extracted_profile": {
    "age": 20,
    "gender": "Male",
    "annual_income": 450000,
    "caste_category": "General",
    "is_student": true,
    "is_farmer": false,
    "available_documents": ["AADHAAR", "INCOME_CERTIFICATE", "STUDENT_CERTIFICATE"]
  },
  "top_k": 10
}
```

* **Response Payload:**
```json
{
  "workflow_id": 50,
  "model_version": "v1.0.0-hybrid-ensemble",
  "latency_ms": 34.2,
  "recommendations": [
    {
      "scheme_id": 6,
      "scheme_name": "Freeship less than ₹1,00,000 (UG students only)",
      "relevance_score": 0.942,
      "predicted_eligibility_prob": 0.88,
      "feature_importance": {
        "text_semantic_similarity": 0.45,
        "state_match": 0.25,
        "category_match": 0.20,
        "profile_congruence": 0.10
      }
    },
    {
      "scheme_id": 1494,
      "scheme_name": "Freeship Less than ₹1,00,000/- (UG Students Only)",
      "relevance_score": 0.938,
      "predicted_eligibility_prob": 0.87,
      "feature_importance": {
        "text_semantic_similarity": 0.44,
        "state_match": 0.25,
        "category_match": 0.20,
        "profile_congruence": 0.11
      }
    }
  ]
}
```

##### 2. Health & Model Metadata
* **Endpoint:** `GET /api/v1/health`
* **Response Payload:**
```json
{
  "status": "UP",
  "model_name": "smartbenefit-ranker-lgbm",
  "embedding_model": "all-MiniLM-L6-v2",
  "schemes_indexed": 4703,
  "gpu_available": false,
  "uptime_seconds": 86400
}
```

---

## 9. Recommended Dataset Structure for Training the ML Recommendation Model

To train the Phase 2 Machine Learning engine, we specify a clean, tabular + vector dataset structure.

### 9.1 Dataset Schema: `beneficiary_scheme_training_set.csv`

Each row represents a candidate pair of **(Beneficiary Profile & Need Query $\times$ Government Scheme)** with a binary target label and relevance grade:

```
┌────────────────────────────────────────────────────────────────────────────────────────────────┐
│                         TRAINING DATASET RECORD SPECIFICATION                                  │
├─────────────────────────┬──────────────────────────────────────────────────────────────────────┤
│ 1. Pair Identifiers     │ sample_id, workflow_id, scheme_id                                    │
│ 2. Citizen Need Input   │ query_text, query_embedding (768-d vector)                           │
│ 3. Citizen Demographics │ citizen_age, citizen_gender, citizen_state, citizen_annual_income,   │
│                         │ citizen_category, is_student, is_farmer, available_doc_count         │
│ 4. Scheme Attributes    │ scheme_name, scheme_category, scheme_state, scheme_level,            │
│                         │ scheme_beneficiary_type, scheme_income_max, scheme_age_min,          │
│                         │ scheme_age_max, scheme_gender_criteria, scheme_caste_criteria,       │
│                         │ scheme_embedding (768-d vector)                                      │
│ 5. Interaction Features │ semantic_cosine_sim, state_match_flag, category_match_flag,          │
│                         │ beneficiary_type_match_flag, income_delta, age_delta, doc_overlap    │
│ 6. Target Labels        │ is_eligible (0 or 1), relevance_grade (0: Unrelated, 1: Relevant,    │
│                         │ 2: Eligible Match, 3: Perfect Fit)                                   │
└─────────────────────────┴──────────────────────────────────────────────────────────────────────┘
```

### 9.2 Exact Field Dictionary for the CSV / Parquet File

| Column Name | Type | Description / Value Range |
| :--- | :--- | :--- |
| `sample_id` | `string` | Unique identifier (e.g. `SAMP_0001042`) |
| `query_text` | `string` | Natural language text typed or spoken by citizen |
| `citizen_state` | `string` | State of residence (e.g. `"Uttarakhand"`, `"Tamil Nadu"`) |
| `citizen_age` | `int` | Age in years (10 to 90) |
| `citizen_gender` | `string` | `"Male"`, `"Female"`, `"Other"` |
| `citizen_income` | `float` | Annual household income in ₹ (e.g. `85000.0`, `450000.0`) |
| `citizen_category` | `string` | Caste/Social group (`"SC"`, `"ST"`, `"OBC"`, `"General"`, `"BC"`) |
| `citizen_is_student` | `int` | Binary flag (0 or 1) |
| `citizen_is_farmer` | `int` | Binary flag (0 or 1) |
| `citizen_docs` | `string` | Comma-delimited list of uploaded document types |
| `scheme_id` | `int` | Primary key matching MySQL `government_schemes.id` |
| `scheme_name` | `string` | Official name of government scheme |
| `scheme_state` | `string` | Scheme state restriction (`"All India"` or specific state) |
| `scheme_category` | `string` | Category (e.g. `"Education & Learning"`, `"Agriculture"`) |
| `scheme_beneficiary_type` | `string` | `"Individual"`, `"Student"`, `"Farmer"`, `"Women"`, etc. |
| `scheme_income_cap` | `float` | Maximum income threshold (-1.0 if no cap) |
| `scheme_age_min` | `int` | Minimum age required (-1 if none) |
| `scheme_age_max` | `int` | Maximum age allowed (-1 if none) |
| `semantic_similarity` | `float` | Cosine similarity between query embedding and scheme embedding $[0.0, 1.0]$ |
| `state_match` | `int` | 1 if `scheme_state` is `"All India"` or equals `citizen_state`, else 0 |
| `category_match` | `int` | 1 if citizen intent category aligns with scheme category, else 0 |
| `income_margin` | `float` | $\text{scheme\_income\_cap} - \text{citizen\_income}$ ($>0$ within cap, $<0$ exceeded) |
| `age_in_range` | `int` | 1 if citizen age satisfies scheme bounds, else 0 |
| `doc_readiness_score`| `float` | Fraction of scheme required documents already held by citizen $[0.0, 1.0]$ |
| `target_label` | `int` | **Target Variable:** 1 = Highly Recommended & Eligible, 0 = Ineligible or Incompatible |

### 9.3 Machine Learning Model Architecture Recommendation

For Phase 2, we recommend a modern **Two-Stage Recommender System** architecture:

```mermaid
flowchart LR
    subgraph Candidate_Retrieval["Stage 1: Candidate Retrieval (High Recall)"]
        direction TB
        Q["Citizen Need Query"] --> BE_User["Bi-Encoder (Sentence-Transformer)"]
        BE_User --> VEC_Q["Query Vector (d=384)"]
        
        CAT["4,703 Pre-Computed Scheme Embeddings"] --> ANN["HNSW Vector Index (FAISS / ChromaDB)"]
        VEC_Q --> ANN
        ANN --> TOP50["Top-50 Semantic Candidates"]
    end

    subgraph Candidate_Ranking["Stage 2: Precision Ranking (Learning-to-Rank)"]
        direction TB
        TOP50 --> GBDT["LightGBM / XGBoost Ranker"]
        PROF["Fused Citizen Profile Features"] --> GBDT
        SCH_FEAT["Scheme Demographic & Income Caps"] --> GBDT
        GBDT --> TOP5["Top-5 Ranked Recommendations (High Precision)"]
    end

    subgraph Rule_Gate["Stage 3: AIBERA Statutory Compliance Gate"]
        direction TB
        TOP5 --> UI["Citizen Selects Scheme"]
        UI --> AIBERA["AIBERA Deterministic Rule Evaluation"]
        AIBERA --> FINAL["Statutory Eligible / Ineligible with Explanations"]
    end
```

1. **Stage 1: Bi-Encoder Semantic Retrieval (High Recall)**
   - Pre-compute 384-dimensional dense vectors for all 4,703 schemes using `all-MiniLM-L6-v2` or `paraphrase-multilingual-MiniLM-L12-v2` (for Indian language support).
   - Index vectors in a high-speed vector index (FAISS or ScaNN).
   - Given a citizen query, instantly retrieve Top-50 candidates in $< 5\text{ms}$.
2. **Stage 2: Cross-Feature Learning-to-Rank (High Precision)**
   - Pass the Top-50 candidates through a **LightGBM Ranker** trained on `beneficiary_scheme_training_set.csv`.
   - The ranker combines semantic similarity with demographic alignment (income headroom, age fit, state matching, document readiness).
   - Outputs the final Top-5 schemes for the citizen dashboard.
3. **Stage 3: AIBERA Rule Gate (100% Statutory Compliance)**
   - The citizen reviews the Top-5, selects one, and uploads supporting certificates.
   - AIBERA evaluates the fused documents deterministically.
   - **Zero AI Hallucination:** No citizen receives government funds based on an ML probability; the ML engine simply ensures they discover the schemes they are most likely to qualify for.

---

## 10. Summary Checklist & Next Steps

| Item | Requirement Status | Notes |
| :--- | :---: | :--- |
| **Inspect frontend and backend folder structures** | Verified | Documented in Section 2 |
| **Inspect MySQL table & column coverage** | Verified | 4,703 rows, 34 columns analyzed in Section 3 |
| **Identify Scheme entity, repo, service, controller**| Verified | Documented in Section 2.1 & 3 |
| **Understand Profile creation, storage & fusion** | Verified | Dynamic on-demand fusion documented in Section 4 |
| **Understand AIBERA eligibility evaluation** | Verified | 8 deterministic criteria & gates documented in Section 5 |
| **Identify Scheme attributes available for ML** | Verified | Categorized in Section 6.2 |
| **Identify Beneficiary attributes available for ML**| Verified | Categorized in Section 6.1 |
| **Identify missing data for recommendation dataset**| Verified | Interaction gap & bootstrap strategy in Section 7 |
| **Determine Python ML & Spring Boot communication** | Verified | REST contract & fallback pattern in Section 8 |
| **Recommend ML dataset structure** | Verified | Full schema & field dictionary in Section 9 |

> [!IMPORTANT]
> **No existing files have been modified. No dummy models or artificial accuracies were created.**
> **This analysis is complete. Ready to proceed to implementation upon your review and explicit approval.**
