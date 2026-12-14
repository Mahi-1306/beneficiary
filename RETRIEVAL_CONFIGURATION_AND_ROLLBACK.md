# Smart Benefit AI — Retrieval Configuration, Startup & Rollback Guide

**Document:** `RETRIEVAL_CONFIGURATION_AND_ROLLBACK.md`  
**Date:** 2026-12-12

---

## 1. Committed Feature Flag Configuration (`application.properties`)

Location: [application.properties](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/backend/src/main/resources/application.properties#L18-L22)

```properties
app.ml.enabled=false
app.ml.base-url=http://127.0.0.1:8000
app.ml.timeout-ms=2000
app.ml.top-k=100
app.ml.min-similarity=0.30
```

- `app.ml.enabled` stays **`false`** in committed configuration until manual approval for permanent enablement.
- `app.ml.top-k=100` provides full pre-filtered headroom per accessible jurisdiction pool.
- `app.ml.timeout-ms=2000` with **`0` retries** protects Spring Boot API responsiveness.
- `app.ml.min-similarity=0.30` enforces the conservative semantic noise floor alongside word-boundary lexical checks.

---

## 2. Commands for Manual Testing (Semantic Service + Backend)

### Step A — Start the Isolated Offline Python FastAPI Semantic Service (Terminal 1)
*(PowerShell from repo root):*
```powershell
cd ml-engine
$env:USE_TF="0"
$env:TRANSFORMERS_NO_TF="1"
$env:HF_HUB_OFFLINE="1"
$env:TRANSFORMERS_OFFLINE="1"
$env:HF_HUB_DISABLE_TELEMETRY="1"
python -m uvicorn service.app:app --host 127.0.0.1 --port 8000
```
Verify readiness:
```powershell
Invoke-RestMethod http://127.0.0.1:8000/api/v1/health
```
Expected: `status="UP"`, `embeddingCount=4703`, `embeddingDimension=384`, `modelName="all-MiniLM-L6-v2"`, `offlineLoaded=true`.

### Step B — Start Spring Boot Backend With Local Override Enabling Hybrid Semantic Retrieval (Terminal 2)
*(PowerShell from repo root — preserves committed `app.ml.enabled=false` on disk):*
```powershell
cd backend
mvn spring-boot:run "-Dspring-boot.run.arguments=--app.ml.enabled=true --app.ml.top-k=100 --app.ml.min-similarity=0.30"
```
Or, if running the packaged JAR:
```powershell
java -jar backend/target/beneficiary-system-v2-0.0.1-SNAPSHOT.jar --app.ml.enabled=true --app.ml.top-k=100 --app.ml.min-similarity=0.30
```

*(Note: When `app.ml.enabled=false` or FastAPI on port `8000` is stopped, Spring Boot continues serving workflows cleanly via `LEXICAL_FALLBACK`.)*

---

## 3. Rollback Instructions

### Immediate Runtime Rollback (No Rebuild Required)
1. Stop the backend process started with the CLI override and start normally (uses committed `app.ml.enabled=false`):
   ```powershell
   mvn -f backend/pom.xml spring-boot:run
   ```
   Or explicitly pass `--app.ml.enabled=false` / `APP_ML_ENABLED=false`.
2. Optionally stop the FastAPI `uvicorn` process (`Ctrl+C`).
3. Verify `[RECOMMENDATION] ... source=LEXICAL_FALLBACK semanticStatus=DISABLED` in backend logs.

### Code-Level Rollback
Because zero database schema changes, zero scheme mutations, zero ML model artifact changes, and zero React changes were made, reverting solely the retrieval service commits/files (`SchemeRecommendationService.java`, `JurisdictionStatus.java`, `SemanticRetrievalClient.java`, `SemanticSearchOutcome.java`, `application.properties`, `ml-engine/service/*`) restores the prior codebase without any data migration.
