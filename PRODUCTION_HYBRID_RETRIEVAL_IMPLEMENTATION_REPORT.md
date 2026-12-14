# Smart Benefit AI — Production Hybrid Retrieval Implementation Report

**Document:** `PRODUCTION_HYBRID_RETRIEVAL_IMPLEMENTATION_REPORT.md`  
**Date:** 2026-12-12  
**Mode Implemented:** Controlled `Exp4+LexFallback` (Jurisdiction-Aware Semantic Retrieval with Deterministic Word-Boundary Lexical Outage Fallback)  
**Default Feature Flag:** `app.ml.enabled=false` (preserved disabled until manual approval)

---

## 1. Exact Files Created and Modified

### Newly Created Source Files
- [JurisdictionStatus.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/workflow/JurisdictionStatus.java) — Explicit four-state jurisdiction enum (`IN_STATE_MATCH` tier `0`, `CENTRAL_ALL_INDIA` tier `0`, `UNKNOWN` tier `1`, `OUT_OF_STATE` tier `2`).
- [SemanticSearchOutcome.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/ai/SemanticSearchOutcome.java) — Explicit result state (`DISABLED`, `FAILURE`, `SUCCESS`) separating service failures from valid HTTP `200` empty searches.

### Modified Production & Service Files
- [SchemeRecommendationService.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/workflow/SchemeRecommendationService.java) — Implemented 4-class jurisdiction classification, fixed category/domain bugs and aliases, replaced unsafe substring checks with word-boundary matching, enforced semantic-first ranking within accessible tiers (`Exp4`), implemented Tier-0 -> Tier-1 pre-filtered `allowedSchemeIds` retrieval, conservative relevance guards (`app.ml.min-similarity=0.30`), and `LEXICAL_FALLBACK` on outage/disabled.
- [SemanticRetrievalClient.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/ai/SemanticRetrievalClient.java) — Added `search(need, allowedSchemeIds)` / `search(need, topK, allowedSchemeIds)` returning `SemanticSearchOutcome`, preserving `0` automatic retries, `timeoutMs=2000`, strict non-PII payload, and backwards-compatible `retrieve(...)`.
- [application.properties](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/resources/application.properties) — Updated `app.ml.top-k=100`, added `app.ml.min-similarity=0.30`, kept `app.ml.enabled=false`, `app.ml.timeout-ms=2000`, `app.ml.base-url=http://127.0.0.1:8000`.
- [schemas.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/schemas.py), [retriever.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/retriever.py), [app.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/app.py) — Extended `POST /api/v1/retrieve` backwards-compatibly with optional `allowedSchemeIds` (`max_length=5000`, positive ints only) to filter embeddings before `topK` truncation while continuing `extra="forbid"` rejection (`HTTP 422`) on PII and `state`.

### Modified Automated Tests
- [HybridSchemeRecommendationTest.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/test/java/com/example/beneficiary_system_v2/workflow/HybridSchemeRecommendationTest.java) (`11` -> `20` tests)
- [SemanticRetrievalClientTest.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/test/java/com/example/beneficiary_system_v2/ai/SemanticRetrievalClientTest.java) (`10` -> `12` tests)
- [test_semantic_retrieval.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/tests/test_semantic_retrieval.py) (`8` -> `11` tests)

### Preserved Untouched (Confirmed)
- `EligibilityRankingService.java` (AIBERA), `ExplainabilityService.java`, OCR/profile fusion services, React frontend (`frontend/`), MySQL `government_schemes` (`4,703` rows), Workflow `59`, Benchmark V1/V2 CSVs, `schemes_cache.csv`, `scheme_embeddings.npy`, and all `.joblib` models.

---

## 2. Before vs. After Behavior

| Area | Before Implementation | After Implementation |
| :--- | :--- | :--- |
| **Jurisdiction Classification** | Boolean `matchesRequestedState()` returned `false` on `null`/empty/`"Unknown"` state, silently dropping `UNKNOWN` alongside `OUT_OF_STATE`; `requestedState()` used `.contains("goa")` matching `"goal"`. | Explicit 4-class `JurisdictionStatus`: `IN_STATE_MATCH` (`0`), `CENTRAL_ALL_INDIA` (`0`), `UNKNOWN` (`1`), `OUT_OF_STATE` (`2`). `UNKNOWN` is never treated as `OUT_OF_STATE` or `CENTRAL_ALL_INDIA`; unknown citizen state puts national schemes in Tier `0` and state schemes in Tier `1`. `requestedState()` uses word-boundary matching. |
| **Within-Tier Ranking** | `compareCandidates()` sorted by `lexicalScore DESC` and only read `semanticSimilarity` when both lexical scores were `0`. | When semantic search succeeds (`Status.SUCCESS`), accessible candidates sort by `(jurisdictionTier ASC, semanticSimilarity DESC, lexicalScore DESC, IN_STATE_MATCH > CENTRAL, schemeId ASC)`. Uncached lexical-only candidates with `>= 2` strong signals follow semantic hits. |
| **Category Matching & Aliases** | `containsAny(intentCategory, domainTerms)` checked the intent against itself, granting `+90` points to every non-blank scheme category; `"Healthcare"` mismatched `"Health & Wellness"`. | Evaluates comma-separated scheme category segments against intent via `canonicalCategory()`: `"Healthcare"` <-> `"Health & Wellness"`, `"Education"` <-> `"Education & Learning"`, `"Social Welfare"` <-> `"Social welfare & Empowerment"`, `"Agriculture"` <-> `"Rural & Environment"`. |
| **Lexical Token Matching** | Raw `.contains()` matched `"ship"` inside `"scholarship"` / `"entrepreneurship"`, `"ug"` inside substrings, and stop words like `"for"`/`"in"` in names. | Normalized word-boundary matcher `containsWholeTerm()` (with clean plural `-s` support on `>= 4`-char single words + stop-word filtering + preserving `ug`/`pg`/`sc`/`st`). |
| **Candidate Starvation** | FastAPI ranked all `4,703` schemes globally and returned `topK=30` across 36 states, losing up to `45/50` candidates to `OUT_OF_STATE` post-merge. | Spring Boot pre-classifies active schemes and sends strictly non-PII permitted IDs (`tier0Ids` first, bounded Tier `1` `UNKNOWN` pass only if `< 5` qualified and `Status.SUCCESS`) inside `allowedSchemeIds` to FastAPI (`topK=100`). |
| **Relevance Guards & Unrelated Queries** | Unrelated `"quantum spaceship propulsion blueprint xyzzy"` matched `119` schemes via substrings. | Word-boundary lexical gate (`0` matches on gibberish) + `app.ml.min-similarity=0.30` semantic guard (`0.2417 < 0.30`) returns `0` schemes cleanly. |
| **Failure vs. Empty Search** | Empty HTTP `200` `results=[]` and HTTP `500`/timeout both returned `Optional.empty()`. | `SemanticSearchOutcome` distinguishes `DISABLED`/`FAILURE` (`LEXICAL_FALLBACK`) from `SUCCESS` (empty `[]` respected without forcing unrelated lexical results). |

---

## 3. Threshold Rationale, Frontend Compatibility & AIBERA Integrity

- **Relevance Threshold (`app.ml.min-similarity=0.30`, `LEXICAL_RESCUE_MIN_SIMILARITY=0.20`):** Set without tuning on the 50-pair pilot. Derived from the separation between off-domain noise (`"quantum spaceship propulsion blueprint xyzzy"` max similarity `0.2417`) and domain queries (`~0.40`–`0.75` for `all-MiniLM-L6-v2`). Multi-field word-boundary lexical hits (`>= 2` strong signals) can rescue down to `0.20`. *Limitation:* Extremely terse queries with abstract wording may score `0.25`–`0.29` without lexical overlap; adjustable via `app.ml.min-similarity`.
- **Frontend API Contract:** Verified via live `GET /api/workflows/{id}` (`WorkflowDetailsResponse` exposes `workflow`, `recommendedSchemes`, `selectedScheme`); `frontendApiContractCompatible: true`. Zero React changes needed.
- **AIBERA Preserved:** `EligibilityRankingService.java` untouched; all `22` `EligibilityRankingServiceTest` cases and `HybridSchemeRecommendationTest#aiberaEligibilityEvaluation_UnchangedBySemanticRetrieval` passed.

---

## 4. Measured Live API Latency & Unresolved Issues

- **Standalone FastAPI `/api/v1/retrieve` latency (`4,703`-scheme matrix):** `255.76 ms` cold first request; **`17.44`–`27.98 ms`** across warmed queries.
- **End-to-end `POST /api/workflows` latency (7 domains + edge cases against MySQL `4,703` schemes):**
  - `HYBRID_SEMANTIC` (FastAPI UP): `686.79`–`1228.67 ms` warmed (`2721.92 ms` cold first request; `1816.38 ms` unknown state; `2871.26 ms` gibberish due to `GENERAL` Gemini fallback attempt + dual pass).
  - `LEXICAL_FALLBACK` (FastAPI STOPPED): `519.68`–`689.69 ms` (`1507.02 ms` gibberish), `0` HTTP errors.

### Unresolved Issues Documented Honestly
1. **Pre-existing MySQL `beneficiary_workflows.intent_json` `VARCHAR(255)` limit:** Long user queries with `>= 14` extracted keywords overflow `VARCHAR(255)` (`MysqlDataTruncation: Data too long for column 'intent_json'`), triggering HTTP `500` during workflow creation (`"Small retail shop owner needing collateral free working capital business loan in Rajasthan"` reproduced this). Left untouched per schema preservation rules; requires changing `BeneficiaryWorkflow.intentJson` to `@Lob`/`TEXT` in a future schema task.
2. **Hospital/Healthcare Cross-Domain Top-5 Noise Under `GENERAL` Beneficiary Intent:** When `DeterministicIntentService` classifies a query as `beneficiaryType=GENERAL` (e.g., `"Need financial assistance for major hospital surgery..."`), `hasIntentDomainMismatch` only guards `STUDENT`, `FARMER`, and `SENIOR_CITIZEN`. Consequently, `"Educational Assistance for Medical and Engineering Courses"` (`#3`) and `"Financial Assistance To Disabled For Self Employment"` (`#5`) appeared alongside medical treatment schemes (`1287`, `2447`, `204`) under pure `Exp4` similarity.
3. **`ConnectException` null message formatting:** `SemanticRetrievalClient` logs `Semantic retrieval failed (null)` on Windows TCP connection refused when `IOException.getMessage()` is null; safe behavior is unaffected, though logging exception class name would improve readability.
4. **Static CSV Snapshot vs. Live MySQL:** `schemes_cache.csv` remains a static `4,703`-row snapshot synced at index time; newly inserted manual MySQL schemes rely on uncached strong lexical match until embeddings are regenerated cleanly later.
