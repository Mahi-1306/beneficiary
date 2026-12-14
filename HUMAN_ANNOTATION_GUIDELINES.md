# Smart Benefit AI — Human Gold Benchmark Annotation Guidelines (Benchmark V2, Schema `2.0.0`)

**Document:** `HUMAN_ANNOTATION_GUIDELINES.md`  
**Version:** `2.0.0` (Aligned with `benchmark_v2.0.0` / Schema `2.0.0`)  
**Scope:** Independent Double-Blind Human Annotation for Scheme Recommendation Evaluation  

---

## 1. Purpose & Core Evaluation Principle

Welcome to the **Smart Benefit AI Human Gold Benchmark**. Your independent judgments establish human ground truth for evaluating whether candidate Indian government welfare schemes meaningfully address a citizen's stated need.

For every row `(citizen scenario, candidate scheme)`, answer one primary question first:

> **"Ignoring statutory eligibility verification and state borders for a moment, how directly and substantially does this scheme's stated purpose and benefits address the citizen's need (`query_text`) and life role (`citizen_persona`, `citizen_age`)?"**

Then record geographic applicability separately in `jurisdiction_status`. Statutory eligibility checks (exact income caps, age verification, caste/disability documents, bank passbook rules) remain **100% under the deterministic AIBERA engine** (`EligibilityRankingService`) downstream—do **not** try to act as a legal eligibility officer.

---

## 2. Benchmark V2 Worksheet Schema (`2.0.0`)

Each Excel workbook (`Pilot_Annotator_A.xlsx` or `Pilot_Annotator_B.xlsx`) contains:
- **`Instructions` tab:** Quick-reference legend, rules, and examples.
- **`Pilot_Annotations` tab:** All `50` pairs grouped by `scenario_id` (`25` scenarios × `2` pairs), containing:
  - **18 Read-Only Context Columns** (`pair_id`, `scenario_id`, `query_text`, `citizen_state`, `citizen_age`, `citizen_income`, `citizen_persona`, `citizen_held_docs`, `scheme_id`, `scheme_name`, `scheme_category`, `scheme_state`, `scheme_level`, `scheme_beneficiary_role`, `scheme_description`, `scheme_benefits`, `scheme_eligibility`, `documents_required`). Do **not** edit these columns.
  - **5 Editable Target Columns** (`relevance_grade`, `jurisdiction_status`, `insufficient_information_flag`, `reasoning_note`, `uncertainty_note`) plus a live **Annotation Completion Counter** at the top of the sheet.

---

## 3. Relevance Grade Definitions (`relevance_grade`)

Select **exactly one** value per row from the dropdown menu:

| Value | Label | Operational Criteria |
| :---: | :--- | :--- |
| **`0`** | **Irrelevant scheme** | Does not address the citizen's stated need; unrelated sector; wrong beneficiary type (e.g., grants strictly to factories, municipal corporations, or research universities when the citizen is an individual); or serves an incompatible life-stage cohort (e.g., school uniform grant for a working adult). |
| **`1`** | **Weakly relevant scheme** | Broadly shares a high-level welfare domain or general demographic group, **but provides only weak, indirect, awareness-only, or peripheral help** for the core stated need (does not meaningfully solve the citizen's primary problem). |
| **`2`** | **Substantially relevant scheme** | Operates in the **correct sector and beneficiary group** and offers **meaningful, practical assistance** for the citizen's situation, **but does not deliver the exact primary benefit requested** (or solves only a secondary aspect, or restricts benefits by an unstated demographic condition while matching the core need). |
| **`3`** | **Directly relevant scheme** | **Directly and specifically solves the citizen's primary stated need**, aligns with the citizen's beneficiary role/life stage, and provides the core financial, material, or institutional benefit requested. |
| **`INSUFFICIENT_INFORMATION`** | **Insufficient information to judge reliably** | The available scheme title, description, benefits, and eligibility text are **genuinely too vague, contradictory, or missing core benefit/target details** to decide reliably between grades. Use conservatively—never use this merely because citizen income or optional citizen documents are unstated. |

---

## 4. Jurisdiction Definitions (`jurisdiction_status`)

Topical relevance (`0–3`) and geographic availability (`jurisdiction_status`) are **strictly separate axes**. Always fill `jurisdiction_status` using one of these four dropdown values:

| Value | Exact Rule |
| :--- | :--- |
| **`IN_STATE_MATCH`** | `scheme_state` matches `citizen_state` (e.g., citizen is in `Gujarat` and `scheme_state` is `Gujarat`). |
| **`CENTRAL_ALL_INDIA`** | `scheme_state` is `All India` / `Central`, **or** `scheme_level` is `Central` (nationwide accessibility). |
| **`OUT_OF_STATE`** | `scheme_state` is a valid, non-central Indian state/UT **that differs from `citizen_state`** (e.g., citizen in `Bihar`, scheme restricted to `Kerala`). |
| **`UNKNOWN`** | `scheme_state` (and `scheme_level` where needed) is missing, `"Not specified in source record"`, `"Unknown"`, or genuinely ambiguous. **Never assume an `UNKNOWN` scheme is `OUT_OF_STATE`.** |

### Separating Topical Relevance, Jurisdiction & Statutory Eligibility

1. **Out-of-State Schemes Can Still Be Topically Relevant (`Grade 3` / `Grade 2`):**
   - If a citizen in **Madhya Pradesh** asks for *undergraduate college tuition fee waiver*, and the candidate scheme is a **Tamil Nadu State Undergraduate Tuition Waiver**, rate `relevance_grade = 3` (directly relevant topically) and `jurisdiction_status = OUT_OF_STATE`. Downstream filters evaluate geography separately.
2. **Do Not Confuse Statutory Verification with Topical Relevance:**
   - Do **not** downgrade a direct scheme to `0` or `1` merely because `citizen_held_docs` is missing one conditional document (such as a bank passbook or income certificate) or because you have not verified exact rupee income thresholds with bank statements—**AIBERA** performs deterministic statutory verification later.
   - However, if a scheme explicitly serves a fundamentally incompatible life stage (e.g., pension restricted to ages `60+` shown to a `25`-year-old applicant seeking business credit), treat that structural mismatch as `Grade 0` (unless it partially covers the stated family situation, e.g., parent/household query).

---

## 5. Handling Missing Information, Partial Info & Ambiguity

### 5.1 Missing Optional Beneficiary or Metadata Fields
- **`citizen_income = "Not Declared / Missing"`:** Treat income as **unknown**. Do **not** automatically assign `INSUFFICIENT_INFORMATION` or downgrade a topically relevant scheme; note `"Citizen income not declared"` in `reasoning_note` if an income ceiling appears in `scheme_eligibility`.
- **Missing Optional Docs / Partial Document Readiness:** Holding `AADHAAR` without `BANK_PASSBOOK` does not change topical relevance.
- **Unstated Protected Attributes (Caste, Gender, Disability):**
  - If `query_text` or `citizen_held_docs` explicitly indicates a demographic context (e.g., woman applicant, disability certificate), treat that context as present.
  - If demographic status is **unstated** and the scheme restricts eligibility strictly to a specific protected group (e.g., `SC/ST` only), **do not use `INSUFFICIENT_INFORMATION`**. If it otherwise directly solves the stated need, assign **`Grade 2`** (conditional match) and add tag `DEMOGRAPHIC_RESTRICTION_UNVERIFIED` in `uncertainty_note`.
- **Source Metadata Placeholders (`"Not specified in source record"`):** Where `scheme_beneficiary_role`, `scheme_level`, or `documents_required` displays `"Not specified in source record"`, rely on `scheme_description`, `scheme_benefits`, and `scheme_eligibility`. Never mark `INSUFFICIENT_INFORMATION` solely because `documents_required` or `scheme_beneficiary_role` was unspecified if description/benefits clearly explain the scheme.

### 5.2 Exact Usage of Target Columns
1. **`insufficient_information_flag`** *(dropdown: `0` or `1`)*:
   - Enter **`1`** **only when** `relevance_grade = INSUFFICIENT_INFORMATION`.
   - Enter **`0`** whenever `relevance_grade` is `0`, `1`, `2`, or `3`.
2. **`reasoning_note`** *(required non-empty text on **every row**)*:
   - Write 1–2 concise sentences explaining *why* the scheme received its `relevance_grade` (and noting any jurisdiction or unverified demographic condition).
3. **`uncertainty_note`** *(required when `relevance_grade = INSUFFICIENT_INFORMATION`; optional otherwise)*:
   - When **`relevance_grade = INSUFFICIENT_INFORMATION`**, you **must** enter a short note explaining what critical scheme information is missing/unclear (e.g., `INSUFFICIENT_SCHEME_DETAILS: Benefits text does not state whether aid is individual cash grant or NGO institutional funding`).
   - On borderline `0–3` rows, optionally use standardized tags: `BORDERLINE_0_VS_1`, `BORDERLINE_1_VS_2`, `BORDERLINE_2_VS_3`, `DEMOGRAPHIC_RESTRICTION_UNVERIFIED`, `INSTITUTIONAL_VS_INDIVIDUAL`.

---

## 6. Illustrative Examples (Hypothetical — Not From Pilot Pairs)

| Hypothetical Citizen Need & State | Hypothetical Candidate Scheme (`scheme_state`) | `relevance_grade` | `jurisdiction_status` | `insufficient_information_flag` | Sample `reasoning_note` |
| :--- | :--- | :---: | :---: | :---: | :--- |
| *"Need interest-free credit for small grocery shop stock"* (`citizen_state = Assam`, `ENTREPRENEUR`) | **Assam Micro-Vendor Working Capital Loan Scheme** (`Assam`): Zero-collateral working-capital loan up to ₹50,000 for individual shopkeepers. | `3` | `IN_STATE_MATCH` | `0` | Directly addresses small retail working-capital financing for individual vendors in the right sector. |
| *"Need tuition waiver for 3-year B.Sc. degree"* (`citizen_state = Odisha`, `STUDENT`) | **State Undergraduate Tuition Fee Reimbursement Grant** (`Telangana`): Full college tuition waiver for B.A./B.Sc./B.Com students. | `3` | `OUT_OF_STATE` | `0` | Directly solves UG college tuition cost topically; scheme is restricted to Telangana (`OUT_OF_STATE`). |
| *"Need repair grant after roof damage from cyclone"* (`citizen_state = Kerala`, `FAMILY`) | **National Household Solar Rooftop Subsidy** (`All India`): 40% subsidy for residential solar panels (does not rebuild damaged roof). | `2` | `CENTRAL_ALL_INDIA` | `0` | Substantial residential home assistance in housing/utility sector, but funds solar panels rather than cyclone structural repair. |
| *"Seeking emergency medical surgery financial aid"* (`citizen_state = Punjab`, `INDIVIDUAL`) | **Municipal Community Hygiene Awareness Drive** (`All India`): Public cleanliness awareness workshops conducted by urban wards. | `1` | `CENTRAL_ALL_INDIA` | `0` | Shares public-health welfare theme weakly, but awareness workshops do not help pay for individual surgery. |
| *"Seeking monthly senior citizen pension"* (`citizen_state = Haryana`, `INDIVIDUAL`) | **State Export Garment Machinery Freight Subsidy** (`Haryana`): Freight reimbursement for commercial textile export factories. | `0` | `IN_STATE_MATCH` | `0` | Completely unrelated commercial manufacturing export grant with zero utility for senior pension. |
| *"Seeking tool grant for rural carpentry"* (`citizen_state = Goa`, `ARTISAN`) | **Special Welfare Umbrella Initiative** (*`scheme_state = Unknown`*): Brief note says "supports state initiatives as notified later" with no beneficiary or benefit details. | `INSUFFICIENT_INFORMATION` | `UNKNOWN` | `1` | Scheme text fails to identify whether individuals can apply or what benefit is offered (`uncertainty_note`: `INSUFFICIENT_SCHEME_DETAILS`). |

---

## 7. Independent Review & Submission Rules

1. **Strict Independence:** Work completely alone. Do **not** discuss ratings, compare rows, or view the other reviewer's file until submissions are collected and validated.
2. **Preserve Read-Only Fields:** Never edit `pair_id`, `scenario_id`, citizen context, or scheme text columns, and do not reorder rows.
3. **Completion Check:** Verify the workbook's completion counter reads **`50 / 50`** (`0` incomplete rows) before returning your workbook (`Pilot_Annotator_A.xlsx` or `Pilot_Annotator_B.xlsx`) to the coordinator.
