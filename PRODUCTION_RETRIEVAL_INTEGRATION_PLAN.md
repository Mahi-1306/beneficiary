# Smart Benefit AI — Production Retrieval Integration Plan (Phase 5)

**Document:** `PRODUCTION_RETRIEVAL_INTEGRATION_PLAN.md`  
**Date:** 2026-12-12  
**Baseline Audited:** [HYBRID_RETRIEVAL_IMPLEMENTATION_AUDIT.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/HYBRID_RETRIEVAL_IMPLEMENTATION_AUDIT.md), [HYBRID_RETRIEVAL_EXPERIMENT_REPORT.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/HYBRID_RETRIEVAL_EXPERIMENT_REPORT.md), [FULL_CATALOG_RETRIEVAL_SMOKE_TEST.md](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/FULL_CATALOG_RETRIEVAL_SMOKE_TEST.md)

---

## 1. Recommended Simplest Technically Defensible Configuration

Based on the measured findings across Phases 1–4, the simplest, lowest-risk, and empirically strongest configuration is **Variant `Exp4+LexFallback` (Jurisdiction-First Semantic Ranking with Optional Lexical Rescue & Safe Outage Fallback)**:

- **Do NOT integrate** `random_forest_recommender.joblib`, `xgboost_recommender.joblib`, `lightgbm_ranker_*.joblib`, or `isolation_forest_anomaly_detector.joblib` into live scheme ranking. Those supervised models rely on synthetic labels (`15/25` scenario overlap) and demonstrated weak generalization on the pilot (`RF F1=0.1250`, `XGBoost F1=0.2029`).
- **Do NOT use heavy uncalibrated lexical blending (`Exp5` `0.5/0.5`) or unfiltered semantic ranking (`Exp2`):** Unfiltered semantic retrieval caused `7/25` out-of-state Top-1 leaks, while giving 30–50% weight to `java_lexical_score` degraded Track B `NDCG@1` from `0.8933` (`Exp4`) to `0.8533` (`Exp5`–`Exp7`).
- **Do fix the two confirmed Java defects** in [SchemeRecommendationService.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/workflow/SchemeRecommendationService.java) before flipping `app.ml.enabled=true`.

---

## 2. Target Runtime Architecture

```text
Citizen Query (need, optional citizenState)
   │
   ▼
[1. DeterministicIntentService]  (category, beneficiaryType, benefitType, keywords; Gemini fallback only if GENERAL)
   │
   ├──► [2A. FastAPI POST /api/v1/retrieve]  ({need, topK: 100}, timeout: 2000ms, 0 retries, zero PII)
   │         │  (on outage/timeout/4xx/5xx -> Optional.empty(), switch immediately to Lexical-Only Fallback)
   │         ▼
   └──► [2B. Spring Boot Repository Pool]  (findByActiveTrue() UNION semantic IDs via findAllById())
             │
             ▼
[3. Explicit 4-Class Jurisdiction Filter + Tiering]
   ├── Tier 0 (Accessible): IN_STATE_MATCH (exact match with requestedState) & CENTRAL_ALL_INDIA
   ├── Tier 1 (Uncertain):  UNKNOWN (scheme.state null/empty/"Unknown" -> preserved only as explicit fallback tier)
   └── Reject / Tier 2:     OUT_OF_STATE (dropped unless citizenState unspecified)
             │
             ▼
[4. Domain Mismatch Gate + Normalized Category Map]
   - Fix category alias ("Healthcare" <-> "Health & Wellness", "Social Welfare" <-> "Social welfare & Empowerment")
   - Drop confirmed cross-domain mismatches (`hasIntentDomainMismatch`)
             │
             ▼
[5. Ranking Inside Accessible Tier]
   - When semantic results present: sort by (jurisdictionTier ASC, semanticSimilarity DESC, small verified lexical tie-break, scheme.id ASC)
   - When semantic unavailable / disabled: sort by (jurisdictionTier ASC, lexicalScore DESC, scheme.id ASC)
             │
             ▼
[6. AIBERA Deterministic Eligibility Authority (UNCHANGED)]
   - Evaluates Top-5 retrieved WorkflowScheme candidates using verified OCR + fused profile
   - Emits ELIGIBLE / INELIGIBLE / INSUFFICIENT_INFORMATION / MANUAL_REVIEW
```

---

## 3. Detailed Design Specifications

### 3.1 Solving Candidate Starvation (`topK` & Pre-Merge Jurisdiction)
- Phase 4 smoke tests showed `31`–`48` of `50` unfiltered `top30` candidates are `OUT_OF_STATE`, shrinking accessible pools in Housing (`5`), Pension (`4`), and Entrepreneurship (`7`).
- **Fix:** Increase `app.ml.top-k` default for hybrid mode from `30` to `100` (allowed `[1, 100]` by [app.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/app.py)), and filter `OUT_OF_STATE` **using Spring Boot's full active catalog for lexical + all `topK=100` semantic IDs** before slicing Top-5. FastAPI remains stateless and jurisdiction-agnostic (`scheme_embeddings.npy` is unchanged).

### 3.2 Explicit `UNKNOWN` Jurisdiction Handling
- Replace boolean `matchesRequestedState()` (`SchemeRecommendationService.java:296-305`) with an explicit 4-value classifier:
  - `IN_STATE_MATCH` -> Tier `0`
  - `CENTRAL_ALL_INDIA` -> Tier `0`
  - `UNKNOWN` (null/empty/`"Unknown"`/`"Not specified"` or empty `citizenState`) -> Tier `1` (never silently reclassified as `OUT_OF_STATE` or `CENTRAL_ALL_INDIA`)
  - `OUT_OF_STATE` -> Rejected (or Tier `2` only if strict accessible pool is empty and caller explicitly allows fallback review)
- When a `UNKNOWN` scheme surfaces as Tier `1`, persist/log a transparent warning badge indicating state applicability requires manual verification; AIBERA independently verifies state rules downstream.

### 3.3 Fixing Java Ranking Bugs in `SchemeRecommendationService.java`
1. **Fix `containsAny(intentCategory, domainTerms)` bug (`SchemeRecommendationService.java:219`):** Currently passes `intentCategory` instead of `schemeText` for `STUDENT`/`FARMER`/`SENIOR_CITIZEN`/`WOMAN`, granting `+90` points to nearly every active scheme and blocking semantic-only candidates. Change to score against actual scheme fields AND normalize `"Healthcare"` -> `"Health & Wellness"`.
2. **Do Not Let Any `lexicalScore > 0` Beat Higher `semanticSimilarity` (`compareCandidates`, lines 173–189):** Replace `(lexicalScore DESC, semanticSimilarity DESC)` with primary `semanticSimilarity DESC` when FastAPI returned results, using word-boundary lexical overlap only as a bounded secondary signal/tie-breaker (avoiding raw substring `"ship"` inside `"scholarship"` inflation seen on the gibberish test).
3. **Minimum Relevance Floor:** Enforce a minimum floor (e.g., if FastAPI returns no candidate above a configured low-noise semantic floor like `0.25` AND lexical score has zero whole-word intent matches, return empty/explicit low-confidence state rather than surfacing unrelated `"Multimedia Training"` schemes).

### 3.4 Timeout, Failure Handling, Privacy, & Observability
- **Timeout & Fallback:** Keep [SemanticRetrievalClient.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/ai/SemanticRetrievalClient.java) settings: `timeoutMs=2000`, `0` retries, immediate fallback to deterministic lexical ranking upon `Optional.empty()` (HTTP `4xx`/`5xx`, `ConnectException`, `HttpTimeoutException`, malformed JSON).
- **Privacy Invariant:** Request DTO `SemanticRetrievalRequest` strictly permits `{need, topK}` and `app.py` (`extra="forbid"`) rejects any protected attributes, age, income, caste, gender, disability, or OCR fields.
- **Structured Logging & Explainability:** Log per-workflow metrics (`mlEnabled`, `semanticSuccess`, `semanticLatencyMs`, `semanticCount`, `lexicalCount`, `rejectedOutOfStateCount`, `retainedUnknownCount`, `fallbackReason`) at `INFO`/`DEBUG` without logging citizen PII; record `retrievalSource` (`HYBRID_SEMANTIC`, `LEXICAL_FALLBACK`) in explainability metadata while preserving AIBERA's `EligibilityStatus` unchanged.

### 3.5 Sync Safeguard Between `schemes_cache.csv` and MySQL
- Because [retriever.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/retriever.py) queries an offline `4,703`-row snapshot (`schemes_cache.csv`), `SchemeRecommendationService` already intersects/hydrates returned `schemeId`s via `governmentSchemeRepository.findAllById(...)` and skips missing or `active == false` rows. Add a health startup log comparing DB count vs `/api/v1/health` `embeddingCount`.

---

## 4. Rollout, Feature Flags, Verification, & Rollback Plan

1. **Feature Flag & Safe Rollout:**
   - Merge code fixes into `SchemeRecommendationService.java` with `app.ml.enabled=false` (exact existing lexical default preserved).
   - Enable `app.ml.enabled=true` and `app.ml.top-k=100` in staging/dev profile alongside FastAPI (`uvicorn ml-engine.service.app:app --port 8000`).
2. **Test Plan Before Enabling in Production:**
   - **Unit Tests (Java Mockito / JUnit 5):**
     - Assert semantic candidate with `lexicalScore = 0` is NOT starved behind weak lexical hits.
     - Assert `UNKNOWN` scheme state classifies as Tier `1` (`UNKNOWN`), not `OUT_OF_STATE` or `CENTRAL_ALL_INDIA`.
     - Assert `"Healthcare"` intent matches `"Health & Wellness"` schemes without false `DISJOINT`.
     - Assert `SemanticRetrievalClient` timeout / `500` / connection refused triggers transparent lexical fallback with zero HTTP `500` workflow errors.
     - Assert `EligibilityRankingService` (AIBERA) produces identical eligibility outcomes regardless of `app.ml.enabled=true/false`.
   - **Integration Tests:** Run Spring Boot + live FastAPI smoke test across the 7 domain queries; verify `0` out-of-state leakage, `0` duplicate schemes, end-to-end latency `< 500 ms`, and complete Workflow E2E completion through AIBERA.
3. **Instant Rollback:**
   - Set `app.ml.enabled=false` (or `APP_ML_ENABLED=false`) and restart Spring Boot (zero DB migrations, zero schema changes, zero model deletions). Production immediately reverts to deterministic lexical + AIBERA execution.
