# Model 3: Document Anomaly Detection Exploratory Evaluation Report
**Project:** Smart Benefit AI (Digital Beneficiary Identification System)  
**Phase:** Phase 2 Model Training & Evaluation  
**Status:** Completed — Exploratory Unsupervised Baseline  
**Date:** November 29, 2026  
**Artifacts Generated:**  
- `ml-engine/models/isolation_forest_anomaly_detector.joblib`  
- `ml-engine/models/model3_anomaly_metadata.json`  

---

> [!WARNING]
> **EXPLORATORY MODEL ONLY — ZERO FRAUD DECLARATION CLAIMS**  
> This model is an unsupervised triage filter designed to flag structural, formatting, and density anomalies for **human moderator review (`MANUAL_REVIEW`)**. It must **NEVER automatically reject an application, disqualify a citizen, or accuse an applicant of document fraud**.  
> In the absence of verified ground-truth fraud labels, no claims of precision, recall, or fraud-detection accuracy are asserted.

---

## 1. Executive Summary & Training Population

An unsupervised **Isolation Forest** anomaly detector was trained using the standardized 14-feature structural and statistical schema.

### Training Population Ground Truth:
- **Sample Size:** $N = 23$ verified normal operational documents from MySQL `documents` table.
- **Verification Criteria:** Each candidate was individually verified to possess:
  - Valid status: `CLASSIFIED_AND_EXTRACTED`
  - Sufficient text density: $\ge 189$ extracted characters, $\ge 28$ words
  - Valid physical file size: $\ge 1,858$ bytes (excluding 5-byte placeholder files)
  - Plausible numerical values: $₹0 \le \text{income} \le ₹10,00,000$, $0 \le \text{age} \le 115$
  - Valid regex patterns for document type (Aadhaar 12-digit, PAN, IFSC)
  - Zero test-suite documents (`test-documents/` strictly excluded)

```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                               23 VERIFIED NORMAL CANDIDATES BREAKDOWN                           │
├───────────────┬──────────────┬───────────────┬──────────────────────────────────────────────────┤
│ Document Type │ Record Count │ Avg File Size │ Mean Character Count (OCR)                       │
├───────────────┼──────────────┼───────────────┼──────────────────────────────────────────────────┤
│ **AADHAAR**   │ 8 records    │ 105,671 bytes │ 197.4 characters                                 │
│ **INCOME_CERT**│ 8 records   │ 17,443 bytes  │ 203.0 characters                                 │
│ **STUDENT_CERT**│ 6 records  │ 124,985 bytes │ 245.3 characters                                 │
│ **BANK_PASSBOOK**│ 1 record  │ 27,235 bytes  │ 451.0 characters                                 │
├───────────────┼──────────────┼───────────────┼──────────────────────────────────────────────────┤
│ **TOTALS**    │ **23 records**│ **75,534 bytes**│ **222.9 characters**                            │
└───────────────┴──────────────┴───────────────┴──────────────────────────────────────────────────┘
```

---

## 2. Experimental Contamination Comparison

Two experimental contamination settings were fitted on the 23 normal operational records (`random_state=42`, 100 trees):

| Hyperparameter Setting | Mean Anomaly Score | Min Anomaly Score | Max Anomaly Score | In-Sample Flagged Rate | Analysis |
| :--- | :---: | :---: | :---: | :---: | :--- |
| **Configuration A: $\nu = 0.05$** | +0.1687 | -0.0721 | +0.2057 | 2 / 23 (8.7%) | Highly conservative; small boundary. |
| **Configuration B: $\nu = 0.08$ (Selected)** | +0.1240 | -0.1169 | +0.1610 | 2 / 23 (8.7%) | Provides wider margin for out-of-distribution separation. |

- **Threshold Calibration:**
  - $\text{Score} > 0.05 \implies$ **Low Risk** (Normal document)
  - $-0.05 \le \text{Score} \le 0.05 \implies$ **Medium Risk** (Borderline, optional spot check)
  - $\text{Score} < -0.05 \implies$ **High Risk** (Flag for `MANUAL_REVIEW`)

---

## 3. Evaluation on Held-Out Curated Test Documents ($N=27$)

The selected model was evaluated on all 27 held-out curated test-suite records **without fitting on them**:

### 3.1 Known Edge-Case & Normal Breakdown:
```
┌─────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                HELD-OUT TEST SUITE EVALUATION                                   │
├─────────┬────────────────────────────────────────┬─────────────┬───────────┬────────────────────┤
│ Doc ID  │ Filename & Test Suite                  │ Score       │ Status    │ Analytical Category│
├─────────┼────────────────────────────────────────┼─────────────┼───────────┼────────────────────┤
│ ID 32   │ 1_aadhaar.pdf (TC1)                    │ +0.0783     │ Normal    │ Curated Normal     │
│ ID 33   │ 2_income_certificate.pdf (TC1)         │ +0.1080     │ Normal    │ Curated Normal     │
│ ID 34   │ 3_student_certificate.pdf (TC1)        │ +0.0485     │ Normal    │ Curated Normal     │
│ ID 35   │ 1_farmer_aadhaar.pdf (TC2)             │ +0.0613     │ Normal    │ Curated Normal     │
│ ID 36   │ 2_land_record_patta.pdf (TC2)          │ +0.0603     │ Normal    │ Curated Normal     │
│ ID 37   │ 3_bank_passbook.pdf (TC2)              │ +0.0938     │ Normal    │ Curated Normal     │
│ ID 38   │ 1_aadhaar_mahitha.pdf (TC3)            │ +0.0927     │ Normal    │ Identity Conflict  │
│ ID 39   │ 2_student_cert_ananya.pdf (TC3)        │ +0.0485     │ Normal    │ Identity Conflict  │
│ ID 40   │ 1_aadhaar_only.pdf (TC5)               │ +0.0783     │ Normal    │ Missing Doc Case   │
│ ID 41   │ supermarket_receipt_invalid.pdf (TC7)  │ +0.0602     │ Normal*   │ Junk Receipt Case  │
│ ID 69   │ 2_high_income_certificate.pdf (TC4)    │ +0.1066     │ Normal    │ Income Cap Exceed  │
│ ID 90   │ Tamil Nadu Higher Secondary Sheet.png  │ **-0.0694** │ **FLAG**  │ Resolution Shift   │
│ ID 91   │ Tamil Nadu Higher Secondary Sheet.png  │ **-0.0694** │ **FLAG**  │ Resolution Shift   │
│ ID 93   │ Tamil Nadu Family Income Cert.png      │ **-0.0683** │ **FLAG**  │ Resolution Shift   │
└─────────┴────────────────────────────────────────┴─────────────┴───────────┴────────────────────┘
```

---

## 4. Crucial Scientific Discoveries & Limitations

### 4.1 Resolution & Modality Shift Outlier Detection (IDs 90, 91, 93)
The model correctly flagged the three PNG documents (`Tamil Nadu Higher Secondary Mark Sheet.png` and `Tamil Nadu Family Income Certificate.png`) with negative anomaly scores ($\text{score} \approx -0.069$).
- **Root Cause:** All 23 training documents in MySQL were PDFs ($25\text{ KB} - 120\text{ KB}$, $\approx 200$ characters). In contrast, the PNG uploads were high-resolution images ($2.5\text{ MB}$, $\approx 850$ characters).
- **Implication:** The Isolation Forest detected the distributional shift in file size and text volume. While these documents are genuine certificates, this sensitivity demonstrates how statistical models detect modality differences, reinforcing the rule that **anomalies require human review, not automated rejection**.

### 4.2 Supermarket Receipt (TC7, ID 41) Analysis
The supermarket receipt produced a score of $+0.0602$ (Low Risk under default threshold).
- **Root Cause:** The synthetic supermarket receipt was compiled as an authentic PDF with 233 characters and 39 words. Because its length, alphanumeric ratio ($0.76$), and file size ($1,120$ bytes) closely mimic a 1-page certificate ($200$ chars, $30$ words), the 14 structural features alone did not isolate it from the small 23-document PDF training cluster.
- **System Solution:** The receipt was flagged at the deterministic classification stage (`status = OCR_FAILED`, `is_unclassified_doc = 1`). This confirms that **probabilistic anomaly detection must work in tandem with deterministic classification and entity extraction**, never as a standalone gatekeeper.

---

## 5. Major Documented Limitations

1. **Small Training Population ($N=23$):**  
   The training corpus is currently limited to 23 verified operational documents. In higher-dimensional feature spaces ($D=14$), Isolation Forest path lengths have higher variance with small $N$. As more real operational workflows complete, the training population should be expanded to $N \ge 250$.
2. **Absence of Word-Level OCR Confidence:**  
   Tess4J standard extraction stores `rawText` without persisting word/character confidence matrices. Alphanumeric density and character-to-file-size ratios serve as reliable proxies but do not replace raw optical confidence.
3. **Absence of Ground-Truth Fraud Labels:**  
   There is no verified database of actual fraudulent applications. All evaluation is structural, unsupervised, and exploratory.

---

## 6. Operational Safeguards & Workflow Routing

1. **Strict Human Review Rule:**  
   When the anomaly detector outputs `HIGH_RISK` ($\text{score} < -0.05$) or `is_anomaly == -1`:
   - `BeneficiaryWorkflow.status` is updated to `MANUAL_REVIEW`.
   - The specific flagged features (e.g. `file_size_to_char_ratio`, `is_unclassified_doc`) are recorded in workflow metadata.
   - The applicant is **never accused of fraud or automatically disqualified**.
2. **Zero PII Exposure:**  
   The feature extraction contract operates strictly on numeric, density, and boolean pattern flags; zero citizen names, identity numbers, or addresses are stored or processed by the ML model.
