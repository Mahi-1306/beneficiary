-- Rollback Smart Benefit AI Catalog Migration: V3 -> V2 (4,703 baseline)
-- Preserves beneficiary workflow foreign keys safely.

UPDATE government_schemes
SET
  active = b'1',
  status = 'OPEN',
  availability_status = NULL,
  verified = b'0',
  verification_date = NULL,
  verification_source = NULL
WHERE id = 3011;

UPDATE government_schemes
SET
  availability_status = NULL,
  verified = b'0',
  verification_date = NULL,
  verification_source = NULL
WHERE id IN (2850, 2851, 2852, 1031, 3959);

DELETE FROM government_schemes
WHERE LOWER(scheme_name) = 'annal ambedkar overseas higher education scholarship'
  AND id NOT IN (SELECT DISTINCT scheme_id FROM workflow_schemes);
