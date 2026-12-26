# Smart Benefit AI — Retrieval Configuration Freeze (Catalog V3 + Hardening V4)

**Status:** **FROZEN FOR INDEPENDENT 500-PAIR HUMAN EVALUATION**  
**Catalog Baseline:** Catalog V3 (`4,704` schemes: `4,703` active, `1` discontinued `ID=3011` *Padho Pardesh*, `ID=4704` *Annal Ambedkar Overseas Higher Education Scholarship* verified)  
**Benchmark V2 Preservation:** Unaltered (`500` pairs / `409` unique schemes, `11/11 PASS` verified by `remediation/v2/validate_benchmark_v2.py`)

---

## 1. Frozen Architecture & Parameters

### A. FastAPI Semantic & Voice Service (`ml-engine/service/`)
- **Embedding Model:** `all-MiniLM-L6-v2` (`384` dimensions, `local_files_only=True`, `HF_HUB_OFFLINE=1`, `TRANSFORMERS_OFFLINE=1`)
- **Active Catalog:** `CATALOG_VERSION=auto` -> `ml-engine/data/v3/schemes_cache_v3.csv` + `scheme_embeddings_v3.npy` (`(4704, 384)`)
- **Voice Model (`start.bat --low-memory`):** `faster-whisper-base-int8` (`SPEECH_COMPUTE_TYPE=int8`, `SPEECH_CPU_THREADS=2`, default non-low-memory: `small` with automatic `base`/`tiny` `MemoryError` fallback)
- **Strict Boundary:** Semantic endpoint receives `{need, topK, allowedSchemeIds}` only — zero demographic/PII/AIBERA eligibility features enter semantic ranking or offline models (LightGBM/RF/XGBoost remain undeployed).

### B. Spring Boot Retrieval Configuration (`application.properties` + `SchemeRecommendationService.java`)
- `app.ml.enabled=true` (when started via `start.bat`), `app.ml.base-url=http://127.0.0.1:8000`, `app.ml.timeout-ms=2000`, `app.ml.top-k=100`, `app.ml.min-similarity=0.30`
- `LEXICAL_RESCUE_MIN_SIMILARITY = 0.20`, `MIN_SUBINTENT_ALIGNMENT = 0.45`, `MAX_RECOMMENDATIONS = 5` (never pads below 5 when fewer valid schemes exist)
- **Jurisdiction Tiers:** Tier 0 (`IN_STATE_MATCH`, `CENTRAL_ALL_INDIA`), Tier 1 (`UNKNOWN`, explicitly disclosed), Tier 2 (`OUT_OF_STATE`, excluded pre-semantic).
- **Applicant-Type Pre-Filtering (`isApplicantTypeIncompatible` before semantic call):** Supports `STUDENT`, `FARMER`, `EMPLOYEE`, `RESEARCHER`, `INDIVIDUAL_CITIZEN`, `EDUCATIONAL_INSTITUTION`, `NGO_ORGANIZATION`, `BUSINESS_ENTERPRISE`, distinguishing indirect beneficiaries from intended applicants and excluding confirmed institutional/host-institution/official/diaspora schemes (`ID=3537`, `3341`, `4538`, `1027`) for individual citizens/students without hardcoding scheme IDs.
- **Multi-Signal No-Match & Confidence Gating (`isInsufficientQuery` & `passesSubjectCoverageGate`):**
  - Outputs four explicit retrieval statuses on `?includeExplanations=true`: `STRONG_RELEVANT`, `ALTERNATIVE_ONLY`, `INSUFFICIENT_QUERY_INFO` (with clarification questions), and `NO_RELEVANT_MATCH` (`0` schemes, no false padding).
  - Never reports similarity/composite ranking scores as calibrated probabilities.
- **Primary vs. Alternative Separation:** Direct scholarships/grants/crop-insurance/training rank in `PRIMARY`; education loans, interest subsidies, exam-prep coaching, and indirect farmer credit rank cleanly labeled in `ALTERNATIVE`. Default `GET /api/workflows/{id}` preserves the exact backwards-compatible response contract.

---

## 2. Dataset Checksum Locks

| Artifact | Checksum (SHA-256) | Role |
|---|---|---|
| `ml-engine/data/schemes_cache.csv` | `a74b23f5f12c0a472f288a4b0d1b341c976a385e32361a960e87313b2b755f75` | Benchmark V2 baseline (`4,703` rows, **DO NOT MODIFY**) |
| `ml-engine/data/scheme_embeddings.npy` | `0699e9301d0fd8ece5a56fb935a0347b3174184349b3a2157b84ee1c45bf6f48` | Benchmark V2 embeddings (**DO NOT MODIFY**) |
| `ml-engine/data/v3/schemes_cache_v3.csv` | `b71e9cc6cc2fc27bbbdf80591b6164c68be196811df26c582d25aa4716280131` | Active Catalog V3 (`4,704` rows) |
| `ml-engine/data/v3/scheme_embeddings_v3.npy` | `eea87abe1c81c757aa126257e6e73e4cdc1166823170785bda546607d9b9a51d` | Active Catalog V3 embeddings `(4704, 384)` |

---

## 3. Pre-Freeze Verification Record (All Checks Run After Final Code Edits)

| Verification Check | Command / Target | Measured Outcome |
|---|---|---|
| Backend Maven Suite & Package | `.\backend\mvnw.cmd -f backend/pom.xml clean test package` | **136 / 136 tests passed** (`0` failures, `0` errors, `0` skipped) |
| FastAPI Retrieval & Speech Tests | `python -m unittest discover -s ml-engine/service/tests -v` | **20 / 20 tests passed** |
| Frontend TypeScript Check | `npx tsc -p frontend/tsconfig.json --noEmit` | **Exit code 0** (`0` TS errors) |
| Frontend Production Build | `npm --prefix frontend run build` | **Built in 745 ms** (`vite v8.2.1`) |
| Benchmark V2 Integrity | `python -u remediation/v2/validate_benchmark_v2.py` | **11 / 11 PASS** (`500` pairs, `409` schemes intact) |
| Hardening Diagnostic Suite V4 | `python -u ml-engine/diagnostic_v4_hardening_benchmark.py` | **12 / 12 PASS** (`0` applicant violations, `0` jurisdiction violations, `0` false positives, `0` false no-match, mean latency `881.17 ms`) |
| Live E2E (`start.bat --low-memory --no-browser` -> `:8443` -> `stop.bat`) | `wf=59` backward compat + PDF, `wf=242..245` | `wf=59` PDF `73,165` bytes valid; Overseas TN ranked `4704, 2850`; Antarctica submarine -> `NO_RELEVANT_MATCH (0)`; Ambiguous help -> `INSUFFICIENT_QUERY_INFO` + 3 questions; Tamil voice crop query separated `2` primary PMFBY + `3` alternative farmer support; `stop.bat` clean shutdown |

---

## 4. Known Boundaries Before Final Human Evaluation

1. **Source Verification Scope:** Out of `4,704` schemes in MySQL, `19` are marked `verified = 1` and `7` have `availability_status` explicitly populated; `4,685` unverified imported rows explicitly surface `UNVERIFIED_SOURCE_RECORD` until audited under `remediation/SCHEME_VERIFICATION_FRAMEWORK.md`.
2. **Diagnostic vs. Human Evaluation:** `diagnostic_v4_hardening_benchmark.json` uses curated pre-freeze diagnostic cases (`DIAGNOSTIC_HARDENING_AUDIT`), separate from the locked 500-pair independent human benchmark.
3. **Rule Coverage:** Generalizable phrase/role matching governs institutional vs. individual filtering and primary/alternative separation across the catalog without scheme-ID hardcoding; independent human annotation should test long-tail edge cases across remaining unreviewed schemes.
