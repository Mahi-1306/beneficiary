# Smart Benefit AI — Full-Catalog Retrieval Smoke Test Report (Phase 4)

**Document:** `FULL_CATALOG_RETRIEVAL_SMOKE_TEST.md`  
**Date:** 2026-12-12  
**Script:** [run_hybrid_experiments.py](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/run_hybrid_experiments.py#L327-L469) (`run_phase4_full_catalog_smoke_tests`)  
**Raw JSON Output:** [full_catalog_smoke_results.json](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/remediation/v2/human_annotation/coordinator/full_catalog_smoke_results.json)  
**Catalog Size Tested:** `4,703` government schemes ([schemes_cache.csv](file:///c:/Users/kmahi/OneDrive/Desktop/new%20project/ml-engine/data/schemes_cache.csv))

> [!NOTE]
> **Evaluation Caveat:** These are **qualitative smoke tests** over real `4,703`-scheme catalog queries using the experimental pipeline (`top30` semantic union `top30` lexical, then explicit jurisdiction + domain mismatch filtering, ranked by `RRF(k=60)` + `+0.0005` `IN_STATE_MATCH` tie-breaker). They verify runtime behavior, latency, duplicate suppression, and jurisdiction safety — they are **NOT** independently labeled accuracy benchmarks.

---

## 1. Summary Across 7 Representative Citizen Domains

| Domain & State | Semantic Latency | Total Hybrid Latency | Merged Unique Candidates | Filtered `OUT_OF_STATE` | Retained `UNKNOWN` | Returned (`<=10`) | Duplicates | OOS Leakage | Top-1 Scheme (`scheme_id`, State) |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **Education scholarships** (`Tamil Nadu`) | `54.76 ms` | `7294.76 ms` | `51` | `31` | `0` | `10` | `0` | `0` | `[3926]` Scholarship (Above VIII Standard) - Tamil Nadu (`Tamil Nadu`) |
| **Healthcare assistance** (`Maharashtra`) | `86.52 ms` | `4323.99 ms` | `50` | `37` | `0` | `10` | `0` | `0` | `[2447]` Medical Assistance for the Treatment of Critical Illness (`Maharashtra`) |
| **Agricultural support** (`Tamil Nadu`) | `18.08 ms` | `8162.17 ms` | `57` | `33` | `0` | `10` | `0` | `0` | `[4699]` Crop Insurance Scheme (PMFBY) - Tamil Nadu (`Tamil Nadu`) |
| **Employment & skill dev** (`Karnataka`) | `62.07 ms` | `5892.86 ms` | `48` | `39` | `0` | **`9`** | `0` | `0` | `[4082]` Skill Development Training Karnataka (`Karnataka`) |
| **Housing assistance** (`Uttar Pradesh`) | `69.31 ms` | `4227.78 ms` | `50` | `45` | `0` | **`5`** | `0` | `0` | `[849]` Credit Linked Subsidy Scheme for Middle Income Group (`All India`) |
| **Pension & social welfare** (`Gujarat`) | `62.65 ms` | `6154.24 ms` | `41` | `37` | `0` | **`4`** | `0` | `0` | `[2939]` NSAP - Indira Gandhi National Old Age Pension Scheme (`All India`) |
| **Entrepreneurship support** (`Rajasthan`) | `20.81 ms` | `6231.67 ms` | `55` | `48` | `0` | **`7`** | `0` | `0` | `[2739]` Mukhyamantri Vishesh Yogyajan Swaraozgar Yojana (`Rajasthan`) |

---

## 2. Inspected Top-10 Retrieved Schemes Per Domain

### Domain 1: Education scholarships (`Tamil Nadu`)
Query: *"I am an undergraduate college student in Tamil Nadu looking for scholarship for tuition fees"*

| Rank | ID | Scheme Name | Sem | Lex | Cat | Jurisdiction | RRF / Final Score |
| :---: | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| 1 | `3926` | Scholarship (Above VIII Standard) - Tamil Nadu | `0.6661` | `1136.0` | `EXACT` | `IN_STATE_MATCH` | `0.030835` / `0.031335` |
| 2 | `1472` | Free Education Scholarship for Professional Courses (Engineering, Medical, Agriculture, Veterinary, and Law) | `0.6918` | `949.0` | `EXACT` | `IN_STATE_MATCH` | `0.027673` / `0.028173` |
| 3 | `1430` | Financial Support To The Students Of N.E.R For Higher Professional Courses (NEC Merit Scholarship) | `0.6635` | `959.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.026481` / `0.026481` |
| 4 | `4693` | National Scholarship Scheme | `0.6346` | `1008.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.025894` / `0.025894` |
| 5 | `3771` | Scheme for Meritorious Students to Pursue Higher Secondary Education in the Best Schools of Tamil Nadu | `0.5429` | `1245.0` | `EXACT` | `IN_STATE_MATCH` | `0.016393` / `0.016893` |
| 6 | `3963` | Scholarships to Students Studying in Central Government Institution like IIT, IIM, IIIT, NIT and Central Universities | `0.7387` | `913.0` | `EXACT` | `IN_STATE_MATCH` | `0.016393` / `0.016893` |
| 7 | `1473` | Free Education Scholarship for Three-Year Diploma (Polytechnic Courses) | `0.7127` | `713.0` | `EXACT` | `IN_STATE_MATCH` | `0.015873` / `0.016373` |
| 8 | `2864` | National Scholarship For Post Graduate Studies | `0.7376` | `524.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.016129` / `0.016129` |
| 9 | `3278` | Pradhan Mantri Uchchatar Shiksha Protsahan (PM-USP) Central Sector Scheme of Scholarship for College and University students | `0.5678` | `1091.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.014925` / `0.014925` |
| 10 | `1847` | Indian Agricultural Research Institute - Scholarship | `0.6641` | `654.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.014493` / `0.014493` |

### Domain 2: Healthcare assistance (`Maharashtra`)
Query: *"Need financial assistance for major hospital surgery and medical treatment in Maharashtra"*

| Rank | ID | Scheme Name | Sem | Lex | Cat | Jurisdiction | RRF / Final Score |
| :---: | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| 1 | `2447` | Medical Assistance for the Treatment of Critical Illness | `0.6680` | `564.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.030798` / `0.031298` |
| 2 | `1139` | Educational Assistance for Medical and Engineering Courses | `0.6616` | `532.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.029670` / `0.030170` |
| 3 | `3557` | RMEWF-Financial Assistance For Medical Treatment Of Ex-Servicemen | `0.6306` | `619.0` | `DISJOINT` | `CENTRAL_ALL_INDIA` | `0.029040` / `0.029040` |
| 4 | `204` | AFFDF-Financial Assistance For Treatment Of Serious Diseases To Non Pensioner Ex-Servicemen (All Ranks)/Widows | `0.6582` | `450.0` | `DISJOINT` | `CENTRAL_ALL_INDIA` | `0.027200` / `0.027200` |
| 5 | `1287` | Financial Assistance for Normal Delivery and Surgical Delivery | `0.7203` | `351.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.016393` / `0.016893` |
| 6 | `4293` | Support for Marginalized Individuals for Livelihood and Enterprise (SMILE): Composite Medical Health for Transgender Persons | `0.4143` | `625.0` | `DISJOINT` | `CENTRAL_ALL_INDIA` | `0.015625` / `0.015625` |
| 7 | `1347` | Financial Assistance To Disabled For Self Employment | `0.6352` | `251.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.014286` / `0.014786` |
| 8 | `4319` | Swarnima | `0.6253` | `51.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.013514` / `0.014014` |
| 9 | `1393` | Financial Assistance To Self-Employment For Trained Disabled Persons | `0.6153` | `251.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.013333` / `0.013833` |
| 10 | `1285` | Financial Assistance for Natural Death | `0.6060` | `251.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.012821` / `0.013321` |

*(Finding: `cat_relevance` marked every healthcare scheme `DISJOINT` because `DeterministicIntentService` outputs category `"Healthcare"`, while catalog schemes use `"Health & Wellness"`. Also `#2` `[1139]` is an education scholarship mistakenly boosted by `"Medical"`.)*

### Domain 3: Agricultural support (`Tamil Nadu`)
Query: *"Heavy rain destroyed my paddy crop in Tamil Nadu and I need financial relief"*

| Rank | ID | Scheme Name | Sem | Lex | Cat | Jurisdiction | RRF / Final Score |
| :---: | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| 1 | `4699` | Crop Insurance Scheme (PMFBY) - Tamil Nadu | `0.5291` | `1216.0` | `EXACT` | `IN_STATE_MATCH` | `0.029380` / `0.029880` |
| 2 | `1226` | Farmers Training | `0.5324` | `665.0` | `EXACT` | `IN_STATE_MATCH` | `0.025992` / `0.026492` |
| 3 | `4697` | Tamil Nadu Mission for Sustainable Dry Land Development (TNMSDD) | `0.4914` | `964.0` | `EXACT` | `IN_STATE_MATCH` | `0.016129` / `0.016629` |
| 4 | `4698` | Collective Farming - Tamil Nadu | `0.4102` | `834.0` | `EXACT` | `IN_STATE_MATCH` | `0.015873` / `0.016373` |
| 5 | `2754` | Multimedia Training - Tamil Nadu | `0.2474` | `823.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.015625` / `0.016125` |
| 6 | `4696` | Chief Minister's Uzhavar Pathukappu Thittam - Tamil Nadu | `0.4035` | `804.0` | `EXACT` | `IN_STATE_MATCH` | `0.015152` / `0.015652` |
| 7 | `3774` | Scheme for Plantation Development (New planting & Replanting) under Medium Term Framework Plan (MTFP)... | `0.4123` | `811.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.015385` / `0.015385` |
| 8 | `1854` | Indira Gandhi National Disability Pension Scheme - Tamil Nadu | `0.3829` | `742.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.014706` / `0.015206` |
| 9 | `1862` | Indira Gandhi National Old Age Pension Scheme -Tamil Nadu | `0.3461` | `742.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.014493` / `0.014993` |
| 10 | `3445` | Quality Paddy Seed Distribution | `0.5678` | `490.0` | `EXACT` | `IN_STATE_MATCH` | `0.014493` / `0.014993` |

*(Finding: Lexically inflated off-domain state schemes like `2754` `"Multimedia Training - Tamil Nadu"` (`lex=823.0`, `sem=0.2474`) entered Top 5 because lexical term matching rewards generic state + beneficiary-independent tokens while `3445` `"Quality Paddy Seed Distribution"` (`sem=0.5678`) was pushed to `#10`.)*

### Domain 4: Employment and skill development (`Karnataka`, 9 results)
Query: *"Unemployed youth seeking free vocational skill training and job placement in Karnataka"*

| Rank | ID | Scheme Name | Sem | Lex | Cat | Jurisdiction | RRF / Final Score |
| :---: | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| 1 | `4082` | Skill Development Training Karnataka | `0.6148` | `925.0` | `EXACT` | `IN_STATE_MATCH` | `0.032002` / `0.032502` |
| 2 | `4096` | SMILE - Comprehensive Rehabilitation For Welfare Of Transgender Persons – Skill Development And Training | `0.5102` | `811.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.015152` / `0.015152` |
| 3 | `796` | Community Based Training Scheme | `0.5790` | `581.0` | `EXACT` | `IN_STATE_MATCH` | `0.014286` / `0.014786` |
| 4 | `4600` | Vocational Education and Training Loan Scheme | `0.4325` | `811.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.014706` / `0.014706` |
| 5 | `3126` | PM SETU (Pradhan Mantri Skilling and Employability Transformation through Upgraded ITIs)... | `0.3869` | `805.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.014493` / `0.014493` |
| 6 | `4087` | Skill Upgradation Program Karnataka | `0.5655` | `650.0` | `EXACT` | `IN_STATE_MATCH` | `0.012987` / `0.013487` |
| 7 | `4603` | Vocational Training in Tribal Areas | `0.5104` | `711.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.012346` / `0.012346` |
| 8 | `200` | Advanced Vocational Training Scheme | `0.4877` | `705.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.012195` / `0.012195` |
| 9 | `3558` | RMEWF-Financial Assistance For Vocational Training Of Widows Of ESM | `0.4234` | `705.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.011628` / `0.011628` |

### Domain 5: Housing assistance (`Uttar Pradesh`, 5 results)
Query: *"Low income rural family needing financial subsidy to build a concrete pucca house in Uttar Pradesh"*

| Rank | ID | Scheme Name | Sem | Lex | Cat | Jurisdiction | RRF / Final Score |
| :---: | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| 1 | `849` | Credit Linked Subsidy Scheme for Middle Income Group | `0.5596` | `542.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.026389` / `0.026389` |
| 2 | `2809` | National Family Benefit Scheme - Uttar Pradesh | `0.4560` | `690.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.015873` / `0.016373` |
| 3 | `3124` | PM Janjati Adivasi Nyaya Maha Abhiyan (PM JANMAN) | `0.5940` | `255.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.014286` / `0.014286` |
| 4 | `3224` | Pradhan Mantri Awas Yojana - Urban | `0.5716` | `234.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.013333` / `0.013333` |
| 5 | `3346` | Prime Minister’s Rural Development Fellows Scheme | `0.3808` | `513.0` | `OVERLAP` | `CENTRAL_ALL_INDIA` | `0.012987` / `0.012987` |

*(Finding: Because `45/50` merged `top30` candidates were `OUT_OF_STATE`, only `5` candidates remained after post-retrieval jurisdiction filtering.)*

### Domain 6: Pension and social welfare (`Gujarat`, 4 results)
Query: *"Senior citizen above 65 years looking for monthly old age pension assistance in Gujarat"*

| Rank | ID | Scheme Name | Sem | Lex | Cat | Jurisdiction | RRF / Final Score |
| :---: | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| 1 | `2939` | NSAP - Indira Gandhi National Old Age Pension Scheme | `0.6733` | `817.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.026316` / `0.026316` |
| 2 | `1344` | Financial Assistance to Destitute Elderly and Disabled Person | `0.7509` | `376.0` | `EXACT` | `IN_STATE_MATCH` | `0.016393` / `0.016893` |
| 3 | `448` | AVYAY - National Action Plan for Senior Citizens: Health and Shelter for Senior Citizens | `0.5896` | `711.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.011111` / `0.011111` |
| 4 | `3240` | Pradhan Mantri Kisan Maandhan Yojana | `0.6231` | `180.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.011111` / `0.011111` |

*(Finding: Only `4/41` merged candidates remained after `37` `OUT_OF_STATE` schemes were discarded post-merge.)*

### Domain 7: Entrepreneurship support (`Rajasthan`, 7 results)
Query: *"Small retail shop owner needing collateral free working capital business loan in Rajasthan"*

| Rank | ID | Scheme Name | Sem | Lex | Cat | Jurisdiction | RRF / Final Score |
| :---: | :---: | :--- | :---: | :---: | :---: | :--- | :---: |
| 1 | `2739` | Mukhyamantri Vishesh Yogyajan Swaraozgar Yojana | `0.5658` | `249.0` | `EXACT` | `IN_STATE_MATCH` | `0.014286` / `0.014786` |
| 2 | `4157` | Stand-Up India | `0.5571` | `316.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.013158` / `0.013158` |
| 3 | `518` | Bank Loan Processing Fee Reimbursement Scheme | `0.4657` | `560.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.012821` / `0.012821` |
| 4 | `350` | Assistance for Digitization of Business Processes and Adoption of eCommerce | `0.4274` | `524.0` | `EXACT` | `IN_STATE_MATCH` | `0.012195` / `0.012695` |
| 5 | `1882` | Indira Gandhi Shehri Credit Card Yojana | `0.5467` | `181.0` | `DISJOINT` | `IN_STATE_MATCH` | `0.011905` / `0.012405` |
| 6 | `2646` | Mukhyamantri Hunar Vikas Yojana- Self-Employment/Business | `0.4848` | `524.0` | `EXACT` | `IN_STATE_MATCH` | `0.011905` / `0.012405` |
| 7 | `3128` | PM Vishwakarma | `0.5457` | `222.0` | `EXACT` | `CENTRAL_ALL_INDIA` | `0.011765` / `0.011765` |

---

## 3. Edge-Case Smoke Checks & Key Failure Modes Exposed

| Edge Case Check | Observed Result | Diagnostic Takeaway |
| :--- | :--- | :--- |
| **Empty / whitespace query** (`""`, `"   "`) | Rejected cleanly before embedding (`empty_query_rejected_gracefully = true`). | FastAPI `POST /api/v1/retrieve` already enforces `min_length=1` after stripping. |
| **Gibberish / out-of-domain query** (`"quantum spaceship propulsion blueprint xyzzy"`) | `max_semantic_similarity = 0.2417`; **`lexical_positive_hits = 119`**! | Substring `in` matching inside `java_lexical_score` matches `"ship"` inside `"scholarship"` / `"entrepreneurship"`. A minimum semantic threshold or word-boundary lexical guard is needed. |
| **`UNKNOWN` jurisdiction record** (`scheme_state = ""`, `scheme_level = "State"`) | Classified as **`UNKNOWN`** (`tier = 1`), ranked below `IN_STATE`/`CENTRAL` (`0`) and strictly separate from `OUT_OF_STATE` (`2`). | Confirms explicit non-conflation of missing metadata with out-of-state exclusion. |
| **Post-retrieval jurisdiction starvation** | Housing (`5`), Pension (`4`), Entrepreneurship (`7`), Employment (`9`) dropped below `10` candidates because `31`–`48` of the unfiltered `top30` pool were `OUT_OF_STATE`. | Production must either filter jurisdiction **before** final Top-K selection or increase semantic `topK` (e.g., `50`–`100`) and run lexical retrieval strictly over accessible schemes. |
| **Execution Latency** | Semantic matrix dot-product across `4,703` schemes took `18.08`–`86.52 ms` in Python; full Python row-by-row `iterrows()` lexical scan took `4,228`–`8,162 ms`. | Production lexical filtering belongs in indexed Java stream / SQL over the pre-filtered accessible catalog (`~800`–`1,000` schemes per state+Central), not Python DataFrame scans. |
