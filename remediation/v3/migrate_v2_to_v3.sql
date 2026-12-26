-- Smart Benefit AI Catalog Migration: V2 (4,703) -> V3 (4,704)
-- Preserves all existing IDs (1..4703), V2 core text fields (for Benchmark V2 parity), and beneficiary workflow foreign keys.

ALTER TABLE government_schemes
  ADD COLUMN availability_status VARCHAR(64) NULL,
  ADD COLUMN verification_date DATE NULL,
  ADD COLUMN verification_source VARCHAR(512) NULL;

-- 1. Authoritatively mark Padho Pardesh (ID=3011) DISCONTINUED per PIB / Ministry of Minority Affairs (FY 2022-23 onward)
UPDATE government_schemes
SET
  active = b'0',
  status = 'DISCONTINUED',
  availability_status = 'DISCONTINUED',
  verified = b'1',
  verification_date = '2026-12-25',
  verification_source = 'pib.gov.in (Ministry of Minority Affairs discontinuation FY 2022-23 onward)'
WHERE id = 3011;

-- 2. Record verification metadata for audited Central overseas scholarship / subsidy schemes
UPDATE government_schemes
SET
  availability_status = 'ACTIVE_OPEN',
  verified = b'1',
  verification_date = '2026-12-25',
  verification_source = 'socialjustice.gov.in/schemes/28 & nosmsje.gov.in'
WHERE id = 2850;

UPDATE government_schemes
SET
  availability_status = 'ACTIVE_OPEN',
  verified = b'1',
  verification_date = '2026-12-25',
  verification_source = 'tribal.nic.in / myscheme.gov.in/schemes/css-nos-st'
WHERE id = 2851;

UPDATE government_schemes
SET
  availability_status = 'ACTIVE_OPEN',
  verified = b'1',
  verification_date = '2026-12-25',
  verification_source = 'disabilityaffairs.gov.in / myscheme.gov.in/schemes/nos-swd'
WHERE id = 2852;

UPDATE government_schemes
SET
  availability_status = 'ACTIVE_OPEN',
  verified = b'1',
  verification_date = '2026-12-25',
  verification_source = 'socialjustice.gov.in / myscheme.gov.in/schemes/dacssiselosobcebc'
WHERE id = 1031;

UPDATE government_schemes
SET
  availability_status = 'ACTIVE_OPEN',
  verified = b'1',
  verification_date = '2026-12-25',
  verification_source = 'socialjustice.gov.in / myscheme.gov.in/schemes/shreyas'
WHERE id = 3959;

-- 3. Ingest verified Tamil Nadu State Overseas Higher Education Scholarship (if not already present)
INSERT INTO government_schemes (
  scheme_name, category, level, description, benefits, eligibility, documents_required,
  income_max, caste_criteria, official_link, application_link, application_url,
  state, department, beneficiary_type, keywords, status, availability_status,
  verification_date, verification_source, active, verified, source, recommendation_count, last_updated
)
SELECT
  'Annal Ambedkar Overseas Higher Education Scholarship',
  'Education & Learning',
  'State',
  'Tamil Nadu state overseas scholarship supporting Adi Dravidar (SC), Scheduled Tribe (ST), and Adi Dravidar Christian Convert (SCC) students domiciled in Tamil Nadu to pursue Master''s, Ph.D., or Post-Doctoral research programmes at foreign universities ranked within the top 1,000 in the QS World University Rankings.',
  'Slab 1 (annual family income up to Rs. 8,00,000): up to Rs. 36.00 lakh per annum; Slab 2 (annual family income Rs. 8,00,001 to Rs. 12,00,000): up to Rs. 24.00 lakh per annum covering tuition fees, living expenses, visa charges, medical insurance, one-time economy airfare, and equipment allowance.',
  '1. Permanent resident/domicile of Tamil Nadu belonging to Adi Dravidar (SC), Scheduled Tribe (ST), or Adi Dravidar Christian Convert (SCC) community.\n2. Secured admission in Master''s, Ph.D., or Post-Doctoral course at a foreign university ranked in the latest QS World University Rankings Top 1,000.\n3. Annual family income <= Rs. 12,00,000 (Slab 1 <= Rs. 8,00,000; Slab 2 Rs. 8,00,001-12,00,000).\n4. Must apply before proceeding abroad; limited to one beneficiary per family.',
  'Community Certificate; Income Certificate; Foreign University Admission Offer Letter (QS Top 1,000); Proof of QS World University Ranking; Academic Mark Sheets and Degree Certificates; Passport Copy; Bank Account Details; Undertaking / Surety Bond',
  1200000,
  '["SC","ST","SCC"]',
  'https://www.tnadw.tn.gov.in/scholarships/overseas',
  'https://tnadw.tn.gov.in',
  'https://tnadwscholarship.in',
  'Tamil Nadu',
  'Adi Dravidar and Tribal Welfare Department, Government of Tamil Nadu',
  'STUDENT',
  'Tamil Nadu;Annal Ambedkar;overseas;abroad;foreign university;higher education;scholarship;Master;PhD;QS Top 1000;SC;ST;SCC;TNADW',
  'OPEN',
  'SUBJECT_TO_NOTIFICATION',
  '2026-12-25',
  'tn.gov.in (G.O. (Ms) No. 105 & G.O. (Ms) No. 23) / tnadw.tn.gov.in/scholarships/overseas',
  b'1',
  b'1',
  'MANUAL',
  0,
  NOW()
WHERE NOT EXISTS (
  SELECT 1 FROM government_schemes
  WHERE LOWER(scheme_name) = 'annal ambedkar overseas higher education scholarship'
);
