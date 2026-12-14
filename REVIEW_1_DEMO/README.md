# Smart Benefit AI — Review 1 Verified Demonstration Folder

All files inside `REVIEW_1_DEMO/` are strictly **synthetic test PDFs** (`DEMO TEST DOCUMENT - FOR SOFTWARE TESTING ONLY`, placeholder Aadhaar `1234 5678 9012`, synthetic entities). No real personal identity numbers are included.

> **Important:** Open **`http://localhost:8443/dashboard`** for each scenario below. Using `"I need a student scholarship"` guarantees **National Scholarship Scheme** appears at **Rank #1** in both default mode (`app.ml.enabled=false`) and hybrid semantic mode (`--app.ml.enabled=true`).

---

## Scenario 1 — Eligible Beneficiary (`ELIGIBLE`)

- **Folder:** `1_Eligible_Student/`
- **Citizen Need Query:** `I need a student scholarship` *(alternative in default mode: `I am a student from Tamil Nadu and need financial help for my college education`)*
- **Selected Scheme:** `National Scholarship Scheme` (`All India`)
- **Upload Sequence (upload all 3 PDFs only):**
  1. `1_aadhaar.pdf`
  2. `2_income_certificate.pdf`
  3. `3_student_certificate.pdf`
- **Expected Result:**
  - Profile Fusion: `Ananya Testperson`, `Tamil Nadu`, Annual Income `₹1,20,000`, Student `true`, `conflictDetected = false`
  - AIBERA Eligibility Decision: **`ELIGIBLE`**
  - Output Actions: Application guidance (`https://scholarships.gov.in/`) + downloadable 2-page PDF (`SmartBenefitAI_Workflow_{id}.pdf`)

---

## Scenario 2 — Conflicting Documents (`MANUAL_REVIEW`)

- **Folder:** `2_Identity_Conflict/`
- **Citizen Need Query:** `I need a student scholarship`
- **Selected Scheme:** `National Scholarship Scheme`
- **Upload Sequence:**
  1. `1_aadhaar_mahitha.pdf` (`Mahitha K`)
  2. `2_student_cert_ananya.pdf` (`Ananya Testperson`)
- **Expected Result:**
  - Profile Fusion: **`conflictDetected = true`** on field `fullName`
  - AIBERA Eligibility Decision: **`MANUAL_REVIEW`** (`Conflicting beneficiary data requires manual review.`)
  - UI Display: Manual review required banner + conflict audit summary + downloadable PDF report

---

## Scenario 3 — Missing Information (`INSUFFICIENT_INFORMATION`)

- **Folder:** `3_Missing_Student_Evidence/`
- **Citizen Need Query:** `I need a student scholarship`
- **Selected Scheme:** `National Scholarship Scheme`
- **Upload Sequence:**
  1. `1_aadhaar_only.pdf`
- **Expected Result:**
  - Profile Fusion: `Ananya Testperson` extracted; Income and Student enrollment missing
  - AIBERA Eligibility Decision: **`INSUFFICIENT_INFORMATION`** (`missingFields: ["student", "documents"]`)
  - UI Display: Amber `Additional Information Required (Pending Verification)` badges (never labeled `Does Not Meet Requirement`) + missing `Family Income Certificate` & `Student / Bonafide Certificate` guidance + downloadable PDF report

---

## Scenario 4 — Invalid / Junk Document Rejection (`HTTP 422`)

- **Folder:** `4_Invalid_Supermarket_Receipt/`
- **Prerequisite:** Any active workflow with a selected scheme (for example, right inside Scenario 3 before proceeding)
- **Upload File:** `supermarket_receipt_invalid.pdf`
- **Expected Result:** Rejected cleanly during upload with **`HTTP 422`** (`We couldn't recognize this document. Please ensure it's a valid ID or certificate and re-upload.`)
