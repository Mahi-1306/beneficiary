import urllib.request
import json

# 1. Profile
req = urllib.request.Request('http://localhost:8080/api/workflows/59/profile')
with urllib.request.urlopen(req) as resp:
    profile = json.loads(resp.read().decode('utf-8'))
print('=== FUSED PROFILE WORKFLOW 59 ===')
print('Conflict detected:', profile.get('conflictDetected'))
print('Beneficiary Data:', json.dumps(profile.get('beneficiaryData'), indent=2))

# 2. Eligibility evaluation
req = urllib.request.Request('http://localhost:8080/api/workflows/59/eligibility/evaluate', data=b'', headers={'Content-Type': 'application/json'})
with urllib.request.urlopen(req) as resp:
    elig = json.loads(resp.read().decode('utf-8'))
print('\n=== ELIGIBILITY EVALUATION WORKFLOW 59 ===')
print('Status:', elig.get('status'))
print('Message:', elig.get('message'))
print('Criteria:')
for c in elig.get('criteria', []):
    print(f"  {c['criterion']}: your={c['yourValue']}, req={c['requiredValue']}, matched={c['matched']}")
print('Explanations:')
for e in elig.get('explanation', []):
    print(f"  {e}")

# 3. PDF Report
req = urllib.request.Request('http://localhost:8080/api/workflows/59/report/pdf')
with urllib.request.urlopen(req) as resp:
    pdf_bytes = resp.read()
print('\n=== PDF REPORT WORKFLOW 59 ===')
print('HTTP Status:', resp.status)
print('PDF Length:', len(pdf_bytes), 'bytes')
with open('scratch/SmartBenefitAI_Workflow_59.pdf', 'wb') as f:
    f.write(pdf_bytes)
print('Saved to scratch/SmartBenefitAI_Workflow_59.pdf')
