# Test Documents Cheat Sheet

All PDFs in these folders have been verified end-to-end against the live backend (`http://localhost:8080`). Simply copy the **Citizen Need** below into `http://localhost:8443/dashboard`, select the scheme, and drag-and-drop the PDFs from the matching folder.

| Folder | Citizen Need Input | Scheme to Select | Expected Result |
| :--- | :--- | :--- | :--- |
| **`TC1_Eligible_Student`** | `I am a student from Tamil Nadu and need financial help for my college education` | National Scholarship Scheme | **`ELIGIBLE`** |
| **`TC2_Eligible_Farmer_TN`** | `I am a farmer in Tamil Nadu looking for crop insurance and agriculture support` | Crop Insurance Scheme (PMFBY) - Tamil Nadu | **`ELIGIBLE`** |
| **`TC3_Identity_Conflict_ManualReview`** | `I need a student scholarship` | National Scholarship Scheme | **`MANUAL_REVIEW`** *(Name conflict: Mahitha K vs Ananya Testperson)* |
| **`TC4_Income_Exceeds_Cap_Ineligible`** | `Freeship for UG students in Uttarakhand` | Freeship less than ₹1,00,000 (UG students only) | **`INELIGIBLE`** *(Income 450,000 > 100,000 limit)* |
| **`TC5_Missing_Student_Doc_InsufficientInfo`** | `I need a student scholarship` | National Scholarship Scheme | **`INSUFFICIENT_INFORMATION`** *(Missing: `student`)* |
| **`TC6_Caste_Category_Check`** | `SC scholarship for higher education` | Any SC-targeted scholarship (e.g., Ambedkar International Scholarship - SC) | Use `3_caste_cert_SC_PASS.pdf` for **`ELIGIBLE`**, or `3_caste_cert_GENERAL_FAIL.pdf` for **`INELIGIBLE`** |
| **`TC7_Invalid_Junk_Document`** | *(Any active workflow)* | *(Any selected scheme)* | **`HTTP 422 Error`** *(Unrecognized document type)* |
