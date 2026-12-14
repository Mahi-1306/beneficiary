# Smart Benefit AI — Production Retrieval Automated & Live Verification Results

**Document:** `PRODUCTION_RETRIEVAL_TEST_RESULTS.md`  
**Date:** 2026-12-12  
**Raw Smoke Data:** [PRODUCTION_RETRIEVAL_SMOKE_RESULTS.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/PRODUCTION_RETRIEVAL_SMOKE_RESULTS.json)

---

## 1. Automated Backend Suite (`mvn -f backend/pom.xml test`)

Executed after final Java edits against live MySQL (`beneficiary_system_v2`, `4,703` active schemes): **121 / 121 PASSED** (`Failures: 0, Errors: 0, Skipped: 0`).

| Test Class | Passed / Total | Coverage Highlights |
| :--- | :---: | :--- |
| `HybridSchemeRecommendationTest` | **20 / 20** | All 16 required cases: semantic priority over weak lexical, category normalization & `"Healthcare"` <-> `"Health & Wellness"`, 4 jurisdiction classes (`IN_STATE_MATCH`, `CENTRAL_ALL_INDIA`, `OUT_OF_STATE`, `UNKNOWN`), unknown citizen state Tier 0 vs Tier 1, candidate starvation pre-filtering (`allowedSchemeIds`), duplicates, inactive scheme exclusion, word-boundary lexical & state checks (`"ship"`/`"goal"`), unrelated query empty result, timeout/outage/malformed JSON fallback, tie-breaking, flag on/off, AIBERA & controller contract preservation. |
| `SemanticRetrievalClientTest` | **12 / 12** | Valid `200`, multi-candidate ordering, empty list, `500`, connection refused, timeout (`0` retries), malformed JSON, `NaN`/out-of-range similarity, disabled flag, `{need, topK}` privacy, `search()` distinguishing `DISABLED`/`FAILURE`/`SUCCESS` (empty vs non-empty), and `allowedSchemeIds`. |
| `SchemeRecommendationServiceTest` | **5 / 5** | Active/imported filtering, Tamil Nadu cap at 5, agriculture/senior citizen priority, Uttarakhand freeship regression. |
| `DeterministicIntentServiceTest` | **4 / 4** | Deterministic intent category/beneficiary extraction & normalization. |
| `EligibilityRankingServiceTest` | **22 / 22** | AIBERA deterministic `ELIGIBLE`, `INELIGIBLE`, `INSUFFICIENT_INFORMATION`, `MANUAL_REVIEW`, document/conflict regressions. |
| `BeneficiaryExtractionServiceTest` | **12 / 12** | OCR field extraction & noise cleaning. |
| `BeneficiaryProfileFusionServiceTest` | **3 / 3** | Profile fusion & conflict detection. |
| `DocumentClassificationServiceTest` | **2 / 2** | Document classification rules. |
| `PmUspDocumentRequirementsTest` | **7 / 7** | Mandatory/conditional checklist validation. |
| `PdfReportServiceTest` | **11 / 11** | PDF report data & pagination regressions. |
| `GovernmentSchemeSeedDataTest` | **4 / 4** | Seed data verification. |
| `Phase10IntegrationTest` | **18 / 18** | Live Spring Boot + MySQL E2E workflow creation, retrieval, selection, upload, fusion, evaluation, guidance. |
| `BeneficiarySystemV2ApplicationTests` | **1 / 1** | Full Spring Boot context startup (`app.ml.enabled=false`). |

---

## 2. Automated FastAPI Service Tests (`python -m unittest discover -s ml-engine/service/tests -v`)

Executed after final Python FastAPI edits: **11 / 11 PASSED** (`Failures: 0, Errors: 0`).
- Covers `test_01`–`test_08` (health, finite ordered similarity, `topK`, empty/bad query 422, bad `topK` 422, PII & `state` rejected 422, offline local cache with socket guard, bad dims/`NaN`/zero-norm guards).
- New `test_09`–`test_11`: `allowedSchemeIds` cross-state starvation prevention (Gujarat + All India returns `20` unique accessible IDs), empty/non-matching `allowedSchemeIds` returning HTTP `200` `results=[]`, and negative/`0` `allowedSchemeIds` returning HTTP `422`.

---

## 3. Live Full-Catalog (`4,703` Schemes) E2E Verification Summary

Executed via Spring Boot (`port 18080`, `--app.ml.enabled=true --app.ml.top-k=100 --app.ml.min-similarity=0.30`) against live MySQL (`4,703` schemes) with live FastAPI (`port 8000`) UP, then STOPPED (`curl` / Python urllib HTTP E2E):

### 3.1 Semantic Service RUNNING (`source=HYBRID_SEMANTIC`)
| Domain & State | `POST` E2E Latency | Standalone FastAPI Latency | Returned | Duplicates | OOS Leaks | Top-1 Scheme (`schemeId`, Classification) |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| **Education** (`Tamil Nadu`) | `2721.92 ms` (cold) | `255.76 ms` | `5` | `0` | `0` | `[3963]` Scholarships to Students Studying in Central Government Institution... (`IN_STATE_MATCH`) |
| **Healthcare** (`Maharashtra`) | `1228.67 ms` | `27.98 ms` | `5` | `0` | `0` | `[1287]` Financial Assistance for Normal Delivery and Surgical Delivery (`IN_STATE_MATCH`); `#2` `[2447]` Critical Illness |
| **Agriculture** (`Tamil Nadu`) | `884.74 ms` | `17.44 ms` | `5` | `0` | `0` | `[3445]` Quality Paddy Seed Distribution (`IN_STATE_MATCH`); `#3` `[4699]` Crop Insurance PMFBY |
| **Employment** (`Karnataka`) | `802.34 ms` | `19.39 ms` | `5` | `0` | `0` | `[4082]` Skill Development Training Karnataka (`IN_STATE_MATCH`) |
| **Housing** (`Uttar Pradesh`) | `787.04 ms` | `23.45 ms` | `5` | `0` | `0` | `[3124]` PM Janjati Adivasi Nyaya Maha Abhiyan (`CENTRAL_ALL_INDIA`); `#2` `[3224]` PMAY-Urban |
| **Pension** (`Gujarat`) | `686.79 ms` | `20.59 ms` | `5` | `0` | `0` | `[1344]` Financial Assistance to Destitute Elderly and Disabled Person (`IN_STATE_MATCH`) |
| **Entrepreneurship** (`Rajasthan`) | `733.47 ms` | `20.62 ms` | `5` | `0` | `0` | `[1882]` Indira Gandhi Shehri Credit Card Yojana (`IN_STATE_MATCH`) |
| **Unrelated Gibberish** (`None`) | `2871.26 ms` | — | **`0`** | `0` | `0` | Empty result (`[]`) — guarded cleanly |
| **Unknown Citizen State** (`None`) | `1816.38 ms` | — | `5` | `0` | `0` | `[4693]` National Scholarship Scheme (`CENTRAL_ALL_INDIA`, all 5 Tier `0`) |

### 3.2 Semantic Service STOPPED (`source=LEXICAL_FALLBACK`, Outage Failover)
| Domain & State | `POST` E2E Latency | Returned | Ranking Source Confirmed | Top-1 Scheme (`schemeId`) |
| :--- | :---: | :---: | :--- | :--- |
| **Education** (`Tamil Nadu`) | `689.69 ms` | `5` | `LEXICAL_FALLBACK` (`semanticStatus=FAILURE`) | `[3771]` Meritorious Students Scheme - Tamil Nadu |
| **Healthcare** (`Maharashtra`) | `588.71 ms` | `5` | `LEXICAL_FALLBACK` (`semanticStatus=FAILURE`) | `[2447]` Medical Assistance for Treatment of Critical Illness |
| **Agriculture** (`Tamil Nadu`) | `519.68 ms` | `5` | `LEXICAL_FALLBACK` (`semanticStatus=FAILURE`) | `[4699]` Crop Insurance Scheme (PMFBY) - Tamil Nadu |
| **Unrelated Gibberish** (`None`) | `1507.02 ms` | **`0`** | `LEXICAL_FALLBACK` (`semanticStatus=FAILURE`) | Empty result (`[]`) |

---

## 4. Benchmark V2 & Database Integrity Validation

- `python remediation/v2/validate_benchmark_v2.py`: **PASS (`11/11` checks)** after all code changes.
- MySQL `government_schemes` count verified untouched: **`4,703`**. Workflow `59` intact (`WF59_EXISTS: 1`); all temporary Phase 8 smoke workflow IDs (`133`–`145`) cleaned up after verification.
