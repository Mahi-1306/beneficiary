# Smart Benefit AI — Official-Source Scheme Verification Framework

**Catalog Scope:** Catalog V3 (`4,704` total rows: `4,703` active, `1` discontinued)  
**Design Principle:** *Never mark all `4,704` imported records verified without authoritative evidence, and never assume that an existing catalog entry is currently accepting applications.*

---

## 1. Current Verified Catalog Baseline (Measured in MySQL `beneficiary_system_v2.government_schemes`)

| Metric | Actual Count | Percentage / Notes |
|---|---:|---|
| Total scheme records | 4,704 | Catalog V3 baseline (`4,703` V2 + `ID=4704` Annal Ambedkar) |
| Active (`active = 1`) | 4,703 | `ID=3011` (*Padho Pardesh*) marked `active = 0`, `DISCONTINUED` |
| Authoritatively verified (`verified = 1`) | 19 | Mostly core manual seed schemes + `ID=4704` |
| Non-empty `official_link` | 4,700 | `myscheme.gov.in` slug/link present for majority, NOT sufficient alone for verification |
| Populated `availability_status` | 7 | `ACTIVE_OPEN` = 5, `DISCONTINUED` = 1, `SUBJECT_TO_NOTIFICATION` = 1, `NULL` = 4,697 |
| Populated `verification_date` | 7 | Explicit date stamped on newly audited Catalog V3 entries |

Because `4,685` records currently have `verified = 0` (`19` verified out of `4,704`), the runtime explanation layer (`RecommendationExplanation`) explicitly labels them `UNVERIFIED_SOURCE_RECORD` and `UNVERIFIED_AVAILABILITY`, warning the user to confirm current portal status before applying.

---

## 2. Verification Schema & Lifecycle States

Each audited `government_schemes` record tracks six mandatory governance attributes (already supported by JPA columns on `GovernmentScheme.java`):

| Attribute | Field / Tracking Target | Allowed Values / Format | Semantics |
|---|---|---|---|
| **Official Source URL** | `official_link` / `verification_source` | Authoritative `.gov.in` / `.nic.in` / statutory ministry portal URL | Primary government gazette, NSP portal, or state department notification URL (never third-party aggregators). |
| **Verification Date** | `verification_date` | `YYYY-MM-DD` (ISO-8601 date) | Exact UTC/IST date on which a reviewer verified the live notification. |
| **Verification Status** | `verified` (and explanation `verificationStatus`) | `VERIFIED` \| `UNVERIFIED_SOURCE_RECORD` \| `STALE_REVIEW_DUE` | Only set `verified = true` when official portal eligibility rules, income caps, and category scope match the stored record. |
| **Application Availability** | `availability_status` | `ACTIVE_OPEN` \| `SUBJECT_TO_NOTIFICATION` \| `CLOSED_CYCLE` \| `DISCONTINUED` \| `UNVERIFIED_AVAILABILITY` | Separates *scheme existence* from *whether applications are currently open*. |
| **Eligibility Freshness** | `last_updated` + review cadence | Review TTL (`<= 180` days for annual schemes; `<= 90` days for scholarship/admission cycles) | Flags schemes whose stored financial ceilings, age limits, or qualifying percentages may be outdated. |
| **Discontinuation / Expiry Evidence** | `verification_source` + audit note + `status` | Citation to official merger, OM, PIB notice, or portal closure banner | Required before setting `active = false` and `availability_status = DISCONTINUED` (e.g., `ID=3011` *Padho Pardesh*, discontinued from FY 2022–23). |

---

## 3. Priority Queue Selection Policy (Operationalized Audit Order)

Bulk verification of all `4,704` schemes without portal evidence is prohibited. Verification capacity is allocated in strict four-tier priority order:

1. **Priority P0 — High-Frequency Production Recommendations (`workflow_schemes` hits):**  
   Schemes most frequently surfaced to real/diagnostic users, especially currently unverified high-hit entries in MySQL (`rec_hits` observed in `workflow_schemes`):
   - `ID=3278` — *PM-USP Central Sector Scheme of Scholarship for College and University students* (`148` recommendation hits, currently `verified = 0`)
   - `ID=3943` — *Scholarship Scheme for Students Studying in Government Colleges* (`80` hits, `verified = 0`)
   - `ID=609` — *BPL Scholarship for College Students* (`79` hits, `verified = 0`)
   - `ID=3884` — *Scheme of Post Matric Scholarship to Lower Income Group Student for Studies in India* (`75` hits, `verified = 0`)
   - `ID=3184` — *Post Graduate Scholarship Scheme for GATE/GPAT Qualified Students-AICTE* (`54` hits, `verified = 0`)
   - `ID=3130` — *PM-YASASVI: Post-Matric Scholarship for OBC, EBC and DNT Students* (`50` hits, `verified = 0`)
   - `ID=232`, `ID=3132`, `ID=670` (`25–27` hits each, `verified = 0`)
2. **Priority P1 — Benchmark & Evaluation Catalog (`409` unique Benchmark V2 schemes + Overseas/Critical V3 schemes):**  
   All candidate schemes appearing in the 500-pair independent evaluation benchmark and overseas/cross-domain diagnostic suites so human evaluators and live users see verified official portal status.
3. **Priority P2 — National Flagship & High-Impact Domain Schemes:**  
   NSP schemes, PMFBY, PM-JAY, PMMY/Mudra, NSAP pensions, PMMVY, PMEGP, and state flagship welfare schemes.
4. **Priority P3 — Long-Tail Imported Catalog (`> 4,000` regional schemes):**  
   Audited incrementally on demand when surfaced by hybrid retrieval or when reported as stale by coordinators.

---

## 4. Reusable Verification Procedure (Step-by-Step Workflow)

For every scheme in the priority queue:

1. **Locate Primary Source:** Open the official `.gov.in` ministry/department guideline or National Scholarship Portal (NSP) / MyScheme canonical page (`official_link` / `verification_source`).
2. **Check Scheme Existence vs. Merger/Discontinuation:**
   - If an authoritative government Office Memorandum (OM), PIB release, or ministry notice confirms abolition/discontinuation or merger into another scheme: record the official citation URL and date, set `availability_status = 'DISCONTINUED'`, `status = 'DISCONTINUED'`, `active = false`, and keep historical ID intact without deleting the row (so prior `workflow_schemes` foreign references and Catalog V2 rollback never break).
   - **Prohibition:** Never mark a scheme discontinued merely because an annual window temporarily closed or a portal returned a transient HTTP timeout.
3. **Verify Statutory Criteria & Document Requirements:** Cross-check age bounds, income ceiling, caste/community scope, domicile requirement, benefit amount, and mandatory vs. conditional/DBT documents (`Eligibility` + `Documents Required`).
4. **Classify Application Availability:**
   - Currently accepting applications -> `ACTIVE_OPEN`
   - Active yearly scheme awaiting next academic/fiscal window -> `SUBJECT_TO_NOTIFICATION`
   - Seasonal window closed until next cycle -> `CLOSED_CYCLE`
5. **Stamp Verification Metadata & Recompute V3 Checksums:** Record `verified = true`, `verification_date`, `verification_source`, and `availability_status`; append an entry to the Catalog V3 audit log (`remediation/v3/`), and only refresh V3 embeddings (`ml-engine/build_catalog_v3.py`) if textual eligibility/description fields changed.
6. **Freshness Re-Check Trigger:** Any `ACTIVE_OPEN` or `SUBJECT_TO_NOTIFICATION` record older than its review TTL (`180` days) automatically drops back to `STALE_REVIEW_DUE` / unverified UI notice until re-confirmed.
