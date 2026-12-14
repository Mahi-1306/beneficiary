# Smart Benefit AI — Project II Review 1 Presentation Content (`PPT Slide Outline`)

**Target Review:** Project II Review 1 (December 15, 2026) — 30% Implementation, Architecture, Integration, Initial Results, Literature & Research Contribution

---

## Slide 1 — Title & Team
- **Title:** Smart Benefit AI: Jurisdiction-Aware Hybrid Semantic Retrieval with Deterministic Statutory Eligibility Verification (**AIBERA**) for Public Welfare Delivery
- **Platform:** React `19` + Vite `8` + Spring Boot `4.1.0` (Java `22`) + MySQL `8.0` + Tesseract `v5.4` OCR + Offline FastAPI (`all-MiniLM-L6-v2`)
- **Dataset Scale:** `4,703` central and state government welfare schemes (`36` States/UTs + `686` All-India schemes)

---

## Slide 2 — Problem Statement & Phase-I Bottlenecks
- **Citizens face vocabulary mismatch & fragmentation:** Conversational needs (*"heavy rain ruined my paddy crop"*) often fail keyword portals requiring exact scheme names (*"PM Fasal Bima Yojana"*).
- **Document & Eligibility Complexity:** Multi-document identity mismatches, missing active college enrollment vs. Class 12 certificates, and sparse structured caps (`age_max: 16.69%`, `income_max: 16.54%`) across `4,703` schemes.
- **Safety Imperative:** Pure neural models can hallucinate statutory rules, leak out-of-state schemes (`28%` in unfiltered semantic baseline), or risk protected-attribute bias (`caste`, `gender`, `disability`).

---

## Slide 3 — Updated Literature Review & Research Gaps
1. **Keyword vs. Dense Retrieval in E-Governance:** Bi-encoder sentence embeddings (`all-MiniLM-L6-v2`) capture latent semantic intent (`Track A NDCG@1 = 0.9067`), **Gap:** unfiltered embeddings leak cross-state schemes (`7/25` OOS Top-1).
2. **Fairness & Neuro-Symbolic Decoupling:** Learned rankers trained on synthetic rules mimic statutory caps and fail calibration (`XGBoost 4-class Macro F1 = 0.2029` on exploratory evaluation), **Gap:** ML must stop at relevance retrieval, while rule engines enforce law.
3. **Document Forensics & Identity Fusion:** Standalone OCR lacks conflict governance across certificates, **Gap:** needs authoritative source hierarchy + hard conflict gates (`MANUAL_REVIEW`).
4. **Reproducible Benchmarks:** Zero independent human ground truth in initial synthetic setups, **Gap:** requires double-blind multi-grade + jurisdiction + `INSUFFICIENT_INFORMATION` schema (Benchmark V2).

---

## Slide 4 — Proposed Enhanced Architecture (Phase-I + Phase-II Integration)
```text
Citizen Need (React 19 UI :8443)
   ▼
Spring Boot Gateway (:8080) -> DeterministicIntentService (+ Gemini fallback if GENERAL)
   ├──► [Phase-II ML Microservice (:8000)] FastAPI offline all-MiniLM-L6-v2 (384-d)
   │      Receives ONLY {need, topK=100, allowedSchemeIds} — ZERO PII/demographics!
   │      Returns cosine scores in 17–28 ms (0 retries; LEXICAL_FALLBACK if down)
   ▼
Jurisdiction Tiering (IN_STATE / CENTRAL = Tier 0 | UNKNOWN = Tier 1 | OUT_OF_STATE rejected)
   ▼
Upload & OCR (PDFBox 3.0.8 + Tesseract 5.4) -> 12-Class Classifier -> Source-Priority Fusion
   ▼
AIBERA Deterministic Authority (ELIGIBLE | INELIGIBLE | MANUAL_REVIEW | INSUFFICIENT_INFORMATION)
   ▼
Explainability + 2-Page Statutory PDF Advisory Report (Apache PDFBox + SHA-256 Deduplication)
```

---

## Slide 5 — Research Contributions (Phase-II)
1. **Fairness-Isolated Hybrid Retrieval (`Exp4+LexFallback`):** Zero protected attributes or eligibility thresholds in retrieval; `allowedSchemeIds` pre-filtering eliminates cross-state candidate starvation before `topK` cutoffs.
2. **Explicit 4-Class Jurisdiction & Enrollment Verification:** Preserves `UNKNOWN` jurisdiction distinctly (`Tier 1`) without guessing nationwide reach; separates Class 12 academic attainment from active college enrollment.
3. **Audit-Grade Scientific Integrity:** Isolates AIBERA (`EligibilityRankingService`) from ML overrides (`100%` deterministic eligibility), rejects synthetic accuracy overclaiming, and delivers validated Benchmark V2 (`500` blind pairs, `11/11` checks).

---

## Slide 6 — Review 1 Implementation Progress (~30%+ Milestone Complete)
- **Completed & Integrated (Verified End-to-End):**
  - 4,703-scheme MySQL catalog (`4,691` CSV imported + `12` manual curated) + React 19 multi-step UI
  - 2-page PDF Advisory Report engine (`PdfReportService`) + UI download (`SmartBenefitAI_Workflow_{id}.pdf`)
  - Offline `4,703 × 384` dense index + isolated FastAPI `/api/v1/retrieve` microservice (`local_files_only=True`)
  - `Exp4+LexFallback` Spring Boot integration (feature-flagged `app.ml.enabled=false` default, tested both UP & outage failover)
  - Full Benchmark V2 package (`benchmark_v2_manifest.json`, Excel workbooks `Pilot_Annotator_A/B.xlsx`)
- **Offline / Experimental / Pending for Review 2 & Final:**
  - Dual human annotation completion (`0/50` pilot, `0/500` full completed; only `50` `AI_GENERATED` exploratory ratings)
  - Retraining Model 2 (`XGBoost`/`RF`) & Model 3 (`IsolationForest`) after genuine human/real document data collection
  - Schema hardening (`beneficiary_workflows.intent_json` `TINYTEXT` -> `LONGTEXT`) & admin auth (`AuthProvider`)

---

## Slide 7 — Verified Verification Results & System Metrics
- **Automated Test Suites:**
  - Spring Boot Backend (`mvn test`): **`121 / 121` PASSED** (`0` failures; includes `20` Hybrid, `22` AIBERA, `18` E2E integration, `12` Semantic Client, `11` PDF tests)
  - FastAPI Microservice (`unittest`): **`11 / 11` PASSED**
  - Frontend Vite Production Build: **PASSED in `783 ms`**
  - Benchmark V2 Validator: **`11 / 11` PASSED**
- **Live Latency & Safety (`4,703`-scheme catalog):**
  - FastAPI Semantic Scoring: **`17.44`–`27.98 ms`** warmed
  - End-to-End `POST /api/workflows`: **`686.79`–`1228.67 ms`** (`HYBRID_SEMANTIC`), **`519.68`–`689.69 ms`** (`LEXICAL_FALLBACK` outage test)
  - **`0`** duplicate schemes, **`0`** out-of-state Top-1 leaks, **`0`** schemes returned for gibberish queries (`"quantum spaceship..."`)

---

## Slide 8 — Preliminary Retrieval Experiments (`50`-Pair `AI_GENERATED` Exploratory Pilot)
*(Note explicitly on slide: Exploratory `AI_GENERATED` labels on `K=2` pools, NOT independent human gold-standard labels.)*
- **Unfiltered `all-MiniLM-L6-v2` (`Exp2`):** Track A `NDCG@1 = 0.9067`, **but `7/25` (`28%`) out-of-state Top-1 leaks** -> Track B `NDCG@1 = 0.6533`.
- **Jurisdiction-Tiered Semantic (`Exp4`):** **`0/25` out-of-state Top-1 leaks**, Track B `NDCG@1 = 0.8933` (**`0.9710` on `23` accessible-ideal scenarios**), Track B `NDCG@2 = 0.9119`.
- **Supervised Baselines Evaluated Honestly:** LightGBM (`NDCG@1 = 0.6667`), RF (`4-class Macro F1 = 0.1250`), XGBoost (`Macro F1 = 0.2029`) failed calibration on real 4-level evaluation due to synthetic teacher threshold bias (`0` Grade-3 training rows) — justifying keeping `Exp4+LexFallback` deterministic/semantic in production until human labels arrive.

---

## Slide 9 — Live Working Demonstration Plan (3 Scenarios)
1. **Eligible Beneficiary (`TC1`):** `"I need a student scholarship"` -> `National Scholarship Scheme` -> Aadhaar + Income Cert (`₹1,20,000`) + Student Cert -> **`ELIGIBLE`** -> Official portal + **2-page PDF download (`71.7 KB`)**.
2. **Conflicting Documents (`TC3`):** Aadhaar (`Mahitha K`) + Student Cert (`Ananya Testperson`) -> Identity conflict flagged in Profile Review -> AIBERA aborts with **`MANUAL_REVIEW`**.
3. **Missing Documents (`TC5`):** Aadhaar only -> AIBERA flags **`INSUFFICIENT_INFORMATION`** (`missingFields: ["student", "documents"]`) while transparently showing partial checks.

---

## Slide 10 — Current Limitations & Phase-II Roadmap (Next Milestones)
- **Known Limitations Found in Audit:** MySQL `beneficiary_workflows.intent_json` & `raw_need` are `TINYTEXT` (`255 B` limit), minor UI badge polish (`NeedInput.tsx` Step 1 of 8 vs 6, red icon on missing criteria), `IsolationForest` under-sampled (`N=23`), `0` human annotations completed.
- **Roadmap (Review 2 -> Final Submission):**
  1. Widen DB text columns & fix minor React status badges
  2. Complete double-blind human annotation (`Pilot_Annotator_A/B.xlsx`, target $\kappa_w \ge 0.75$) -> scale to `500` pairs
  3. Retrain calibrated re-ranker on human gold labels + expand document anomaly corpus
  4. Enable `app.ml.enabled=true` permanently & add JWT role-based moderator security
