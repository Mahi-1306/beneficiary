# Official Human Gold Benchmark Annotation Guidelines
# Smart Benefit AI – Recommendation Engine Evaluation Protocol
**Document:** `remediation/annotation/ANNOTATION_GUIDELINES.md`  
**Date:** November 2026  
**Status:** Official Binding Annotation Guidelines for Human Reviewers  
**Target Sheets:** `annotator_A_sheet.csv` & `annotator_B_sheet.csv`  

---

## 1. Purpose & Core Evaluative Question

Welcome to the **Smart Benefit AI Human Gold Benchmark Annotation Project**. 

You are evaluating public welfare scheme recommendations for Indian citizens. Your expert judgments will establish the immutable **Gold Standard Ground Truth** against which all machine learning recommendation models will be independently benchmarked.

### The Primary Evaluative Question
For every citizen-scheme candidate pair, you must answer one central question:

> **"Based on the citizen's stated need, life situation, and the official scheme's objectives, intended beneficiaries, and assistance, how relevant and valuable is this scheme for addressing the citizen's problem?"**

---

## 2. The 5-Level Relevance Scoring Rubric

You will assign exactly one relevance rating to each candidate pair:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                             OFFICIAL RELEVANCE SCORING RUBRIC                                   │
├─────────┬───────────────────────────┬───────────────────────────────────────────────────────────┤
│ Grade   │ Level Name                │ Definitive Operational Criteria                           │
├─────────┼───────────────────────────┼───────────────────────────────────────────────────────────┤
│ **0**   │ **Irrelevant**            │ • Does not meaningfully address the stated need.          │
│         │                           │ • Scheme belongs to an unrelated welfare sector.          │
│         │                           │ • Intended beneficiary group strictly conflicts with the  │
│         │                           │   citizen's persona (e.g. commercial industry vs student).│
│         │                           │ • Provides zero practical utility for the stated crisis.  │
├─────────┼───────────────────────────┼───────────────────────────────────────────────────────────┤
│ **1**   │ **Marginally Relevant**   │ • Broadly related to the sector, but provides weak,       │
│         │                           │   indirect, or peripheral assistance.                     │
│         │                           │ • Universal or community program that does not solve the  │
│         │                           │   specific individual crisis (e.g. general digital literacy│
│         │                           │   camp for someone asking for university tuition fees).   │
├─────────┼───────────────────────────┼───────────────────────────────────────────────────────────┤
│ **2**   │ **Moderately Relevant**   │ • Provides substantial assistance in the correct area, but│
│         │                           │   does not directly solve the main stated need.           │
│         │                           │ • Substantial partial or complementary aid (e.g. textbook │
│         │                           │   grant or laptop when tuition fees were requested; seed  │
│         │                           │   grant when crop loss insurance indemnity was asked).    │
│         │                           │ • Strong general welfare program for this demographic.    │
├─────────┼───────────────────────────┼───────────────────────────────────────────────────────────┤
│ **3**   │ **Highly Relevant /       │ • Directly and specifically addresses the citizen's stated│
│         │   Direct Match**          │   need and situation.                                     │
│         │                           │ • Intended beneficiary matches citizen persona exactly.   │
│         │                           │ • Provides the primary statutory benefit sought.          │
├─────────┼───────────────────────────┼───────────────────────────────────────────────────────────┤
│ **?**   │ **INSUFFICIENT_           │ • The official scheme information provided is inadequate, │
│         │   INFORMATION**           │   truncated, or ambiguous enough that a reliable,         │
│         │                           │   objective relevance judgment cannot be made.            │
│         │                           │ • Marks the pair for senior expert adjudication.          │
└─────────┴───────────────────────────┴───────────────────────────────────────────────────────────┘
```

---

## 3. Seven Binding Rules for Human Annotators

To ensure scientific consistency and prevent cognitive biases, you must strictly observe the following seven rules:

### Rule 1: Judge Topical Relevance Independently of Statutory Eligibility
* You are evaluating whether the scheme **topically addresses the citizen's need**.
* You are **NOT** making the final legal entitlement or statutory verification decision.
* **Do NOT penalize a scheme's relevance score because the citizen lives in another state or exceeds an income ceiling.**
  * *Example:* A student in Madhya Pradesh asks for college tuition fee support. A scheme from Tamil Nadu provides 100% college tuition fee freeships for undergraduate students.
  * *Verdict:* This scheme is **Grade 3 (Highly Relevant)**. It directly matches the stated problem. The fact that the citizen lives in MP rather than TN is a geographic jurisdiction filter that the AIBERA rule engine evaluates separately downstream.

### Rule 2: Do Not Treat Nationwide Geographic Scope as Proof of Eligibility
* Central Government schemes marked `"All India"` have nationwide geographic scope.
* This means they are geographically accessible everywhere, but it does **NOT** mean they are automatically relevant to every citizen.
* You must judge whether the scheme's actual benefits match the citizen's crisis, regardless of whether it is a Central or State scheme.

### Rule 3: Distinguish Individual Beneficiaries from Institutional Grants
* Look carefully at who the scheme actually funds.
* A scheme may operate in the correct policy area but fund **Gram Panchayats, Cooperative Societies, NGOs, Schools, or Commercial Factories** rather than individual citizens.
* *Guideline:* A scheme that provides capital subsidies to a dairy cooperative is **NOT** a direct loan for an individual smallholder farmer. Do not automatically grade every institutional scheme as 0; evaluate whether an individual citizen derives direct, actionable assistance from it. If the citizen cannot apply or receive aid, it is at most **Grade 1 or 0**.

### Rule 4: Do Not Infer Missing Scheme Conditions
* Base your judgment **solely on the information provided in the sheet** (scheme name, category, description, benefits, and eligibility).
* Do not invent assumed restrictions (e.g., do not assume an unstated income cap exists if none is mentioned in the text).

### Rule 5: No Grade Quotas or Forced Distributions
* Grade each pair strictly on its own merits.
* Do not attempt to force a quota (e.g. do not feel you must assign 50% Grade 0 or only one Grade 3 per query).
* If a candidate pool contains 4 excellent direct schemes, grade all 4 as Grade 3. If a pool contains zero direct schemes, assign no Grade 3s.

### Rule 6: Use `INSUFFICIENT_INFORMATION` Rather than Guessing
* If the description or benefits text is so truncated, corrupted, or vague that you cannot determine whether it is an individual pension, a group loan, or an institutional seminar, enter `INSUFFICIENT_INFORMATION` in `relevance_grade` and set `insufficient_information_flag` to `1`.
* Explain what is missing in `reasoning_note`.

### Rule 7: Strict Reviewer Independence
* You must work **completely independently**.
* Do **NOT** consult, discuss, or share your ratings with the other annotator until both submissions have been formally collected by the project coordinator.

---

## 4. Multi-Domain Annotation Walkthrough Examples

### 4.1 Sector: Education & Higher Studies
* **Citizen:** 19-year-old undergraduate student in Tamil Nadu.
* **Stated Need:** *"Need freeship and financial scholarship for undergraduate degree college tuition fees."*

| Scheme Evaluated | Description & Scope Summary | Grade | Detailed Justification |
| :--- | :--- | :---: | :--- |
| **Post-Matric Scholarship Scheme for College Students** | 100% tuition fee waiver and maintenance allowance for enrolled undergraduate college students. | **3** | Direct match. Specifically addresses university tuition freeship for undergraduate students. |
| **Free Laptop Distribution Scheme for College Students** | Free laptop provided to enrolled undergraduate students to support digital education coursework. | **2** | Substantial assistance in the correct area. Directly helps the student, but does not pay tuition fees. |
| **National Digital Literacy Awareness Camp** | Basic 10-hour computer literacy training for citizens aged 14 to 60. | **1** | Broadly related to education, but provides negligible utility for someone facing an urgent college fee deadline. |
| **Mechanized Powerloom Capital Subsidy Scheme** | 20% capital subsidy for installing commercial textile powerlooms. | **0** | Completely irrelevant. Industrial manufacturing grant with zero connection to student tuition. |

---

### 4.2 Sector: Agriculture & Farmer Welfare
* **Citizen:** 48-year-old farmer in Maharashtra.
* **Stated Need:** *"Heavy rain and drought damaged my standing soybean crop need crop insurance compensation."*

| Scheme Evaluated | Description & Scope Summary | Grade | Detailed Justification |
| :--- | :--- | :---: | :--- |
| **PM Fasal Bima Yojana (Crop Insurance Scheme)** | Financial indemnity and damage compensation for localized weather-induced crop destruction. | **3** | Perfect direct match. Specifically compensates weather-induced standing crop loss. |
| **Subsidized Certified Seed Distribution Scheme** | 50% price subsidy on high-yield certified seeds for the upcoming sowing season. | **2** | Substantial agricultural recovery assistance, but does not provide immediate financial disaster indemnity. |
| **Solar Irrigation Pump Installation Subsidy** | Capital grant to install solar pumps on farm borewells for irrigation. | **1** | Legitimate farm infrastructure, but unrelated to compensating current standing crop destruction. |
| **Hostel Mess Allowance for Minority School Students** | Monthly food grant for students residing in government welfare hostels. | **0** | Completely irrelevant. School hostel program with zero agricultural utility. |

---

### 4.3 Sector: Women & Child Welfare
* **Citizen:** 36-year-old rural woman in West Bengal.
* **Stated Need:** *"Revolving fund and subsidized bank credit loan for rural women self help group SHG."*

| Scheme Evaluated | Description & Scope Summary | Grade | Detailed Justification |
| :--- | :--- | :---: | :--- |
| **Deendayal Antyodaya Yojana - NRLM (SHG Bank Credit Linkage)** | Low-interest subsidized working capital bank loans and revolving fund grants for women self-help groups. | **3** | Direct match. Specifically provides revolving fund and subsidized credit to women SHGs. |
| **Free Sewing Machine Scheme for Poor Women** | Distribution of free sewing machines to indigent women for home tailoring livelihoods. | **2** | Substantial livelihood support for a woman, but is an individual asset grant rather than SHG group credit. |
| **Maternity Benefit Cash Incentive Scheme** | Direct financial incentive for pregnant mothers undergoing institutional delivery. | **1** | Women welfare domain, but unrelated to micro-credit or SHG business loans. |
| **Export Promotion Freight Subsidy for Granite Units** | Freight subsidy for commercial granite stone export companies. | **0** | Completely irrelevant industrial incentive. |

---

### 4.4 Sector: Social Welfare & Housing
* **Citizen:** 44-year-old head of rural household in Uttar Pradesh.
* **Stated Need:** *"Financial subsidy grant for constructing rural pucca concrete house under housing scheme."*

| Scheme Evaluated | Description & Scope Summary | Grade | Detailed Justification |
| :--- | :--- | :---: | :--- |
| **Pradhan Mantri Awaas Yojana - Gramin (PMAY-G)** | Direct financial grant of ₹1,20,000 to construct a permanent pucca house for rural homeless/kutcha households. | **3** | Direct match. Specifically funds rural pucca house construction. |
| **Rural Sanitation & Individual Toilet Construction Grant** | Financial grant of ₹12,000 to construct an individual household sanitary latrine. | **2** | Substantial housing infrastructure aid, but covers only sanitation rather than building the house itself. |
| **Community Hall Construction Grant for Gram Panchayats** | Grants to local village councils to construct public village community centers. | **1** | Housing/infrastructure domain, but funds a village council asset, not an individual family home. |
| **Seed Capital for Biotech Startups** | Grants for early-stage biotechnology research enterprises. | **0** | Completely irrelevant. Commercial biotechnology R&D grant. |

---

### 4.5 Sector: Employment, Skills & Micro-Enterprise
* **Citizen:** 33-year-old small grocery shopkeeper in Maharashtra.
* **Stated Need:** *"Collateral free business loan under Mudra scheme for working capital of small retail shop."*

| Scheme Evaluated | Description & Scope Summary | Grade | Detailed Justification |
| :--- | :--- | :---: | :--- |
| **Pradhan Mantri Mudra Yojana (Shishu / Kishore Loan)** | Collateral-free institutional micro-loans up to ₹5,00,000 for retail trade and small business working capital. | **3** | Direct match. Specifically provides Mudra micro-loans for retail shop working capital. |
| **Prime Minister's Employment Generation Programme (PMEGP)** | Credit-linked capital subsidy for establishing new micro-enterprises. | **2** | Substantial business finance, but primarily geared toward capital subsidies for new units rather than retail working capital. |
| **Vocational Tailoring Training for Unemployed Youth** | Free 3-month basic vocational training in garment tailoring. | **1** | Enterprise/skills domain, but offers classroom training rather than commercial credit. |
| **National Sports Talent Contest Scholarship** | Sports stipend for school students excelling in track and field athletics. | **0** | Completely irrelevant sports youth grant. |

---

## 5. Sheet Structure & Submission Format

Your assigned CSV file contains 500 rows. You must fill in the four rightmost columns:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               COLUMNS TO COMPLETE IN CSV                                        │
├───────────────────────────────────┬──────────────┬──────────────────────────────────────────────┤
│ Column Header                     │ Expected Val │ Description & Instructions                   │
├───────────────────────────────────┼──────────────┼──────────────────────────────────────────────┤
│ `relevance_grade`                 │ `0`, `1`,    │ Your definitive relevance grade.             │
│                                   │ `2`, `3`, or │ Enter exactly one of these five values.      │
│                                   │ `INSUFFICIENT│                                              │
│                                   │ _INFORMATION`│                                              │
├───────────────────────────────────┼──────────────┼──────────────────────────────────────────────┤
│ `insufficient_information_flag`   │ `0` or `1`   │ Enter **1** if you selected INSUFFICIENT_    │
│                                   │              │ INFORMATION; enter **0** otherwise.          │
├───────────────────────────────────┼──────────────┼──────────────────────────────────────────────┤
│ `reasoning_note`                  │ Text string  │ Brief 1-sentence justification explaining    │
│                                   │              │ your rating (e.g. "Direct tuition freeship"). │
├───────────────────────────────────┼──────────────┼──────────────────────────────────────────────┤
│ `uncertainty_note`                │ Text string  │ (Optional) Note any specific ambiguity or    │
│                                   │              │ hesitation between adjacent grades.          │
└───────────────────────────────────┴──────────────┴──────────────────────────────────────────────┘
```

### Submission Protocol:
1. Save your completed file as `remediation/annotation/annotator_A_submission.csv` (or `annotator_B_submission.csv`).
2. Verify that all 500 rows have non-empty `relevance_grade` and `reasoning_note`.
3. Submit the file directly to the project coordinator without discussing your choices with the other reviewer.
