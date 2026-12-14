# Smart Benefit AI — Hybrid Retrieval Implementation Audit (Phase 1)

**Document:** `HYBRID_RETRIEVAL_IMPLEMENTATION_AUDIT.md`  
**Date:** 2026-12-12  
**Scope:** Read-only code inspection of Spring Boot backend, Python FastAPI semantic service, cached catalog/embeddings, and pilot evaluation scripts.

---

## 1. Current Runtime Architecture & Production Status

Smart Benefit AI **already implements a partial Milestone 2B hybrid candidate-union architecture** behind a disabled-by-default feature flag (`app.ml.enabled=false`):

| Component | File & Location | Current Runtime Behavior |
| :--- | :--- | :--- |
| **Intent Extraction** | [DeterministicIntentService.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/workflow/DeterministicIntentService.java#L23-L102) | Rule-based first-match `if/else if` across 10 categories (`Education`, `Agriculture`, `Social Welfare`, `Business & Entrepreneurship`, `Skills & Employment`, `Housing & Shelter`, `Women and Child`, `Healthcare`, LPG); falls back to `GeminiIntentService` only if deterministic category is `GENERAL`. |
| **Hybrid Recommendation Orchestrator** | [SchemeRecommendationService.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/workflow/SchemeRecommendationService.java#L72-L189) | Loads `findByActiveTrue()`, optionally fetches top-K semantic IDs via `SemanticRetrievalClient`, merges & deduplicates IDs (`LinkedHashSet`), fetches any missing IDs via `findAllById()`, runs `scoreCandidate()`, sorts by `(lexicalScore DESC, semanticSimilarity DESC [only when lexicalScore==0], id ASC)`, and persists top **`5`** `WorkflowScheme` rows. |
| **Semantic HTTP Client** | [SemanticRetrievalClient.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/ai/SemanticRetrievalClient.java#L49-L129) | Built-in `java.net.http.HttpClient`, disabled by default (`app.ml.enabled=false`), `timeoutMs=2000`, `topK=30`, sends strictly `{need, topK}` (zero PII/demographics), `0` retries, returns `Optional.empty()` on outage/timeout/malformed JSON. |
| **FastAPI Semantic Engine** | [app.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/app.py), [retriever.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/service/retriever.py) | Serves `GET /api/v1/health` and `POST /api/v1/retrieve` completely offline (`HF_HUB_OFFLINE=1`, `local_files_only=True`) using `all-MiniLM-L6-v2` cosine similarity against `4,703 × 384` `scheme_embeddings.npy` aligned to `schemes_cache.csv`. Strictly rejects sensitive attributes (`extra="forbid"`). |
| **Statutory Eligibility Authority (AIBERA)** | [EligibilityRankingService.java](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/java/com/example/beneficiary_system_v2/algorithm/EligibilityRankingService.java#L65-L399) | 100% deterministic rule evaluation over `BeneficiaryProfileFusionService` outputs and selected scheme constraints (`minAge`/`maxAge`, `maxIncome`, `state`, `gender`, `caste`, canonical mandatory documents). Zero ML calls or weights. |

---

## 2. Specific Technical Gaps in the Existing Production Hybrid Implementation

1. **Candidate-Union Without Hybrid Re-Ranking (`lexicalScore > 0` Always Beats Semantic Matches):**
   - In `SchemeRecommendationService.java` (`compareCandidates`, lines 173–189), semantic similarity is **only** consulted when `left.lexicalScore() == 0 && right.lexicalScore() == 0`.
   - Furthermore, in `relevanceScore()` (lines 215–220), `containsAny(intentCategory, domainTerms)` evaluates `true` (`+90` points) for **every scheme with a non-blank category** whenever `beneficiaryType` is `STUDENT`, `FARMER`, `SENIOR_CITIZEN`, or `WOMAN`! Thus dozens of weak lexical matches get `score >= 90` and completely lock out paraphrased semantic-only discoveries (`lexicalScore == 0`) from the top `5` slots.
2. **`UNKNOWN` Jurisdiction Silently Rejected as `OUT_OF_STATE`:**
   - `matchesRequestedState()` (`SchemeRecommendationService.java:296-305`) checks strictly `schemeState == requestedState || schemeState == "all india"`, returning `false` if `scheme.getState()` is `null`, `""`, or `"Unknown"`.
3. **No Structured Citizen State Input & No Static-Cache Sync Check:**
   - `requestedState(workflow.getRawNeed())` relies purely on the citizen typing an Indian state name inside free-text `rawNeed`.
   - `schemes_cache.csv` (`4,703` rows, `0` null states/levels in cache due to `db.py` default fillna) is static offline relative to live MySQL `government_schemes`, and `SemanticRetrievalClient` has `app.ml.enabled=false` by default.
4. **No Live Endpoint for Offline `.joblib` Models:**
   - `lightgbm_ranker_*.joblib`, `random_forest_recommender.joblib`, `xgboost_recommender.joblib`, and `isolation_forest_anomaly_detector.joblib` are **not loaded or invoked** by either FastAPI or Spring Boot.
