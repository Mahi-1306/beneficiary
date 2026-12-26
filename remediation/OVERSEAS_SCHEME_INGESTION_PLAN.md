# Smart Benefit AI – Overseas Higher Education Catalog Audit & Verified Ingestion Plan

## 1. Read-Only Catalog Coverage Audit (`4,703` Schemes in `beneficiary_system_v2.government_schemes` & `ml-engine/data/schemes_cache.csv`)

A full SQL + CSV audit across all `4,703` records (`MIN(id)=1`, `MAX(id)=4703`, `4,691` `IMPORTED` + `12` `MANUAL`, all `4,703` `active=1`) produced the following exact findings:

### A. Central (All India) Overseas Higher Education Schemes Present & Active
| ID | Scheme Name | Level / State | Structured Constraints in DB | Status |
|---|---|---|---|---|
| `2850` | National Overseas Scholarship For Scheduled Caste Etc. Candidates | Central / All India | `caste=["SC"]`, `income_max=800000`, `official_link=https://www.myscheme.gov.in/schemes/nos-sc`, `application_url=https://nosmsje.gov.in/public/images/Scheme-guidelines-2025-26.pdf` | Active (`IMPORTED`), **omitted from Top-5** (rank `86` hybrid `sim=0.4899`, rank `89` lexical) |
| `2851` | National Overseas Scholarship For Scheduled Tribes (ST) Students | Central / All India | `caste=["ST"]`, `income_max=600000`, `age_max=38`, `official_link=https://www.myscheme.gov.in/schemes/css-nos-st` | Active (`IMPORTED`), **omitted from Top-5** (rank `60` hybrid `sim=0.5216`, rank `31` lexical) |
| `2852` | National Overseas Scholarship For Students With Disabilities | Central / All India | `income_max=600000`, `age_max=35`, `official_link=https://www.myscheme.gov.in/schemes/nos-swd` | Active (`IMPORTED`), **dropped outside semantic Top-100** (`sim=0.4131`), rank `42` lexical |
| `1031` | Dr Ambedkar Central Sector Scheme of Interest Subsidy on Educational Loans for Overseas Studies for OBCs and EBCs | Central / All India | `caste=["OBC"]`, `income_max=800000` | Active (`IMPORTED`), rank `45` hybrid (`sim=0.5450`) |
| `3959` | Scholarships for Higher Education for Young Achievers Scheme (SHREYAS) (OBC & Others) | Central / All India | OBC/EBC fellowships + overseas education loan interest subsidy | Active (`IMPORTED`), dropped outside semantic Top-100, rank `6` lexical |
| `3003` | Overseas Visiting Doctoral Fellowship | Central / All India | Ph.D. students enrolled in Indian institutions | Active (`IMPORTED`), rank `87` hybrid (`sim=0.4893`) |
| `3011` | Padho Pardesh | Central / All India | Minority overseas loan interest subsidy | Active (`IMPORTED`), rank `91` hybrid (`sim=0.4849`) |

### B. Related False-Positive / Out-of-Scope Schemes Causing Irrelevant Recommendations
- **Incompatible Domicile (`All India` label, Regional Constraint):** `ID=1430` (*NEC Merit Scholarship*, NER states only) and `ID=87` (*Ishan Uday*, North Eastern Region only) had `state="All India"` and ranked `#7` and `#10` in hybrid mode for a Tamil Nadu student.
- **Inbound Foreign Nationals (Reverse Direction):** `ID=4228` (*Study in India Programme*, `sim=0.6664`, **ranked `#3` in hybrid mode!**) and `ID=2078` (*JRF/RA For Foreign Nationals*) apply to foreign nationals coming to India, not Indian students going abroad.
- **Domestic Premier-Institution / School / Polytechnic Schemes:** `ID=3963` (*IIT/IIM/IIIT/NIT/Central Universities*, **ranked `#1` in hybrid mode at `sim=0.7114`**), `ID=2864` (*National Scholarship for PG Studies*, **`#2` at `0.7030`**), `ID=1473` (*Three-Year Diploma Polytechnic*, **`#4` at `0.6559`**), `ID=3771` / `ID=3926` / `ID=4693` (lexical `#1–#3`).
- **Properly Excluded State Schemes (Jurisdiction Safe):** `22+` state overseas scholarships in Telangana (`728`, `2296`), Andhra Pradesh (`552`), Karnataka (`3002`, `3218`), Rajasthan (`272`, `3810`), MP (`495`, `3960`, `4227`, `4565`), Delhi (`1389`), Jharkhand (`2358`), and Gujarat (`122`, `1046`, `1452`–`1454`, `2259`, `2260`, `2267`) are correctly excluded as `OUT_OF_STATE` for Tamil Nadu.

### C. Missing Official Scheme Identified
- **`Annal Ambedkar Overseas Higher Education Scholarship` (`Tamil Nadu`)**: **MISSING** from all `4,703` MySQL and `schemes_cache.csv` records. (The only `Annal Ambedkar` match in the DB is `ID=285 Annal Ambedkar Business Champions Scheme`, which is an MSME entrepreneurship scheme.)
- Also note: `ID=2850` already covers **National Overseas Scholarship (MoSJE / `https://socialjustice.gov.in/schemes/28`)**, linking `https://www.myscheme.gov.in/schemes/nos-sc` and `https://nosmsje.gov.in/public/images/Scheme-guidelines-2025-26.pdf`.

---

## 2. Why `schemes_cache.csv` & `scheme_embeddings.npy` Are Preserved at `4,703` in Benchmark V2

`remediation/v2/benchmark_v2_manifest.json` tracks exact SHA-256 checksums for:
- `ml-engine/data/schemes_cache.csv` (`a74b23f5f12c0a472f288a4b0d1b341c976a385e32361a960e87313b2b755f75`)
- `ml-engine/data/scheme_embeddings.npy` (`0699e9301d0fd8ece5a56fb935a0347b3174184349b3a2157b84ee1c45bf6f48`)
and `remediation/v2/validate_benchmark_v2.py` fails check `#11` if those V2 source files are altered in-place. In addition, direct automated scraping/ingestion of unverified fields without reviewing official portal PDFs risks introducing unverified eligibility clauses.

---

## 3. Verified Ingestion Plan for Missing Overseas Scholarships (V3 Catalog Update)

When expanding the production catalog beyond Benchmark V2 (`4,703` -> `4,704+`), follow this exact non-destructive protocol:

1. **Official Source Verification (No Fabrication):**
   - **Scheme:** Annal Ambedkar Overseas Higher Education Scholarship
   - **Implementing Department:** Adi Dravidar and Tribal Welfare Department, Government of Tamil Nadu
   - **Official Portal URLs (verify live scheme notification PDF before insert):**
     - `https://www.tnadw.tn.gov.in/scholarships/overseas`
     - `https://tnadw.tn.gov.in` / `https://tnadwscholarship.in` / `https://www.tntribalwelfare.tn.gov.in`
   - Verify verbatim from the latest Tamil Nadu Government G.O. / scheme notification before inserting:
     - Exact eligible communities (Adi Dravidar SC, ST, SCC)
     - Current family income slabs (verify latest G.O. ceilings & maximum assistance caps)
     - Academic degree scope (Master's / Ph.D. / Post-Doctoral), minimum marks, university ranking threshold (e.g., QS Top 1,000), age limits, and family cap
     - Exact mandatory documents checklist (Community Certificate, Income Certificate, Foreign University Offer Letter, Passport, Marksheets, Bank Passbook, Undertaking)

2. **Preserve Existing Primary Keys & Workflows:**
   - **Never** truncate `government_schemes`, delete rows `1..4703`, or alter existing `workflow_schemes` foreign keys.
   - Insert newly verified records via `GovernmentSchemeSeedData` or `AdminSchemeController` / `SchemeImportService` (append-only `AUTO_INCREMENT` IDs `4704+`, checking `existsBySchemeNameIgnoreCase` first).

3. **Safe Embedding Cache Regeneration & Alignment Verification (for a versioned `data_v3/` or after archiving Benchmark V2 baseline):**
   - Archive/snapshot the V2 immutable files (`schemes_cache.csv`, `scheme_embeddings.npy`) before building V3.
   - Export active schemes ordered deterministically (`ORDER BY id ASC`) via `ml-engine/src/db.py` (`fetch_all_schemes(use_cache=False)`).
   - Encode `combined_text` offline with `all-MiniLM-L6-v2` (`local_files_only=True`), L2-normalize every row, verify `embeddings.shape == (N, 384)`, zero `NaN`/`Inf`, zero zero-norm rows, and exact 1-to-1 `scheme_id` alignment between `schemes_cache.csv` row `i` and `scheme_embeddings.npy[i]`.
   - Record updated SHA-256 checksums and update semantic retrieval health tests cleanly for V3.
