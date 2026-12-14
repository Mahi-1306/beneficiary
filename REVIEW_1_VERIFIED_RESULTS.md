# Smart Benefit AI — Review 1 Strictly Verified Results & Statistics

**Audit Date:** December 14, 2026  
**Integrity Notice:** All figures below come exclusively from executed builds, tests, MySQL queries, and offline evaluation logs. AI-generated pilot judgments (`50` pairs) are explicitly labeled **`AI_GENERATED`** and are **never** presented as independent human gold-standard labels.

---

## 1. System Scale, Dataset & Infrastructure Metrics

| Category | Verified Measurement |
| :--- | :--- |
| **MySQL Scheme Catalog (`government_schemes`)** | **`4,703`** active schemes (`4,691` IMPORTED from `Schemes.csv`, `12` MANUAL verified; `686` All India + `4,017` state schemes across `36` States/UTs) |
| **Structured Attribute Density (`4,703` rows)** | `documents_required`: `99.64%` (`4,686`), `official_link`: `99.91%`, `age_min`: `22.39%`, `age_max`: `16.69%`, `income_max`: `16.54%`, `caste_criteria`: `15.29%` |
| **Dense Embedding Matrix (`scheme_embeddings.npy`)** | Shape **`(4703, 384)`**, `float32`, unit L2-normalized (`all-MiniLM-L6-v2` offline cache) |
| **Codebase Size** | `55` Java main files, `13` Java test files, `41` React/TSX files, `36` Python ML/benchmark scripts |
| **Operational History in MySQL (pre-cleanup)** | `126` workflows, `156` processed documents (`139` `CLASSIFIED_AND_EXTRACTED`, `17` `OCR_FAILED`), `625` workflow-scheme mappings |
| **Human Gold Annotation Benchmark (V2)** | `500` total blind pairs (`25` scenarios × `20` schemes, `409` unique schemes) + `50`-pair pilot packages (`Pilot_Annotator_A.xlsx` / `B.xlsx`): **`11/11` validator passes**, currently **`0 / 500` and `0 / 50` human-annotated** |

---

## 2. Software Verification & Automated Test Results

| Suite | Command / Target | Measured Result |
| :--- | :--- | :--- |
| **Java Backend Full Suite** | `mvn -f backend/pom.xml test` | **`121 / 121` PASSED** (`0` failures, `0` errors, `0` skipped), incl. `HybridSchemeRecommendationTest` (`20`), `SemanticRetrievalClientTest` (`12`), `EligibilityRankingServiceTest` (`22`), `PdfReportServiceTest` (`11`), `Phase10IntegrationTest` (`18`) |
| **Python FastAPI Retrieval Suite** | `python -m unittest discover -s ml-engine/service/tests -v` | **`11 / 11` PASSED** (health, ordered finite scores, `topK`, PII/`state` `422` rejection, offline socket block, `allowedSchemeIds` starvation prevention) |
| **React 19 Frontend Build** | `npm --prefix frontend run build` | **PASSED** (`510` Vite modules transformed in **`783 ms`**; `0` TS/bundle errors) |
| **Benchmark V2 Integrity Check** | `python remediation/v2/validate_benchmark_v2.py` | **PASS (`11 / 11` checks)** |

---

## 3. Live 13-Step E2E Verification (`2026-12-14`, Unmocked Tesseract OCR + MySQL)

| Scenario (`test-documents/`) | Prompt Used | Selected Scheme | Final AIBERA Status | Conflicts / Missing | PDF Output |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **`TC1_Eligible_Student`** (`1_aadhaar.pdf`, `2_income_certificate.pdf`, `3_student_certificate.pdf`) | `"I am a student from Tamil Nadu and need financial help for my college education"` | National Scholarship Scheme (`#4` in default; `#1` for `"I need a student scholarship"` in both modes) | **`ELIGIBLE`** | `conflictDetected=false`, `missing=[]`, `9` criteria evaluated | `HTTP 200`, `71,740 B`, `%PDF-` valid |
| **`TC3_Identity_Conflict_ManualReview`** (`1_aadhaar_mahitha.pdf`, `2_student_cert_ananya.pdf`) | `"I need a student scholarship"` | National Scholarship Scheme (`#1`) | **`MANUAL_REVIEW`** | `conflictDetected=true` (`fullName`: `Mahitha K` vs `Ananya Testperson`) | `HTTP 200`, `71,773 B`, `%PDF-` valid |
| **`TC5_Missing_Student_Doc_InsufficientInfo`** (`1_aadhaar_only.pdf`) | `"I need a student scholarship"` | National Scholarship Scheme (`#1`) | **`INSUFFICIENT_INFORMATION`** | `missing=["student", "documents"]`, `9` criteria preserved | `HTTP 200`, `71,709 B`, `%PDF-` valid |
| **`TC7_Invalid_Junk_Document`** (`supermarket_receipt_invalid.pdf`) | Existing workflow | Uploaded junk file | Rejected at upload | **`HTTP 422`** (`OCR_FAILED` / unrecognized doc) | N/A |

---

## 4. Full-Catalog (`4,703` Schemes) Runtime Performance (`Exp4+LexFallback`)

- **Startup Times Measured Live (`2026-12-14`):** FastAPI `:8000` **`9.66 s`**; Spring Boot JAR `:18080` **`14.81 s`**; Vite `:18443` **`2.89 s`** (`0` proxy errors).
- **Standalone FastAPI `/api/v1/retrieve` Latency:** **`17.44`–`27.98 ms`** warmed across `4,703`-scheme dot product (`255.76 ms` cold first request).
- **End-to-End `POST /api/workflows` API Latency (7 Domains, `2026-12-12`):**
  - `HYBRID_SEMANTIC` (FastAPI UP): **`686.79`–`1228.67 ms`** warmed (`2721.92 ms` cold first query), **`5/5`** accessible schemes across all 7 domains (`0` duplicates, `0` OOS leaks), **`0`** results for unrelated gibberish `"quantum spaceship propulsion blueprint xyzzy"`.
  - `LEXICAL_FALLBACK` (FastAPI STOPPED outage test): **`519.68`–`689.69 ms`** (`0` HTTP 500 failures, **`0`** results for gibberish).

---

## 5. Preliminary ML Evaluation Metrics (Strictly Exploratory — Clearly Labeled)

### 5.1 Pre-Specified Hybrid Retrieval Experiments on `50`-Pair `AI_GENERATED` Exploratory Pilot (`K=2` Candidates/Scenario)

> [!NOTE]
> These metrics evaluate **`50` `AI_GENERATED` pilot judgments** (not human gold labels; `15/25` scenario overlap with synthetic templates; Track A max `all25` = `0.9600`, Track B max `all25` = `0.9200` due to `[0, 0]` ideal pairs).

| Configuration | Track A `NDCG@1` (`all25` / `nz24`) | Track B `NDCG@1` (`all25` / `nz23`) | Track B `NDCG@2` | Out-of-State Top-1 Leaks |
| :--- | :---: | :---: | :---: | :---: |
| `Exp1_Keyword_Baseline` | `0.7181` / `0.7480` | `0.8133` / `0.8841` | `0.8823` | `0 / 25` |
| `Exp2_Semantic_Baseline` (Unfiltered MiniLM) | **`0.9067` / `0.9444`** | `0.6533` / `0.7101` | `0.8233` | **`7 / 25` (`28%`)** |
| `Exp4_Semantic_Strict_Jurisdiction` (Tiered MiniLM — **Adopted Concept**) | `0.7981` / `0.8313` | **`0.8933` / `0.9710`** | **`0.9119`** | **`0 / 25` (`0%`)** |
| `Exp5`–`Exp7` (50% Lex Blend / Domain-Gated Blend / RRF k=60) | `0.7581` / `0.7897` | `0.8533` / `0.9275` | `0.8971` | `0 / 25` |

### 5.2 Offline Supervised ML Models (`1,200` Synthetic Rows vs. `50`-Pair `AI_GENERATED` Pilot)

- **Model 1 (`LightGBM`):** Synthetic held-out test `NDCG@5 = 1.0000` (inflated by synthetic rule reconstruction + statutory feature leakage); on the 50-pair AI pilot: Track B `NDCG@1 = 0.6667` (Hybrid) / `0.7067` (Residual) with `4–6` OOS leaks and `6–9` scenario ties.
- **Model 2 (`RandomForest` / `XGBoost`, 8 non-PII features):** Synthetic test `Macro F1 = 1.0000` / `0.9920` (`classes_=[0,1,2]`, `0` Grade-3 labels, `3/8` constant features) -> degraded on 50-pair 4-class AI pilot to **`Macro F1 = 0.1250` (RF)** and **`0.2029` (XGBoost)**.
- **Model 3 (`IsolationForest` Anomaly Triage):** Exploratory fit on `N=23` (`7` repeated PDFs); flagged `0/43` operational anomaly candidates (currently `0/71`) and missed `supermarket_receipt_invalid.pdf` (`LOW_RISK`, `+0.0602`), while false-flagging `3` valid `.png` files (`-0.0694`). **Not integrated into runtime.**
