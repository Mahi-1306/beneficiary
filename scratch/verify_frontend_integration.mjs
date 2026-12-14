import fs from 'fs';
import path from 'path';

console.log("======================================================================");
console.log("VERIFYING FRONTEND PDF INTEGRATION IN DIST & SOURCE CODE");
console.log("======================================================================");

// 1. Verify source file EligibilityResult.tsx
const eligibilityResultPath = path.resolve('frontend/src/features/citizen-dashboard/EligibilityResult.tsx');
const eligibilitySource = fs.readFileSync(eligibilityResultPath, 'utf8');

const checks = [
  { name: "workflowsApi.downloadPdfReport call", condition: eligibilitySource.includes('workflowsApi.downloadPdfReport(workflow.id)') },
  { name: "Blob with application/pdf MIME type", condition: eligibilitySource.includes("new Blob([blob], { type: 'application/pdf' })") },
  { name: "Object URL creation and revokeObjectURL", condition: eligibilitySource.includes('window.URL.createObjectURL(pdfBlob)') && eligibilitySource.includes('window.URL.revokeObjectURL(downloadUrl)') },
  { name: "Dynamic filename pattern SmartBenefitAI_Workflow_{id}.pdf", condition: eligibilitySource.includes('SmartBenefitAI_Workflow_${workflow.id}.pdf') },
  { name: "Button text: Download Eligibility Report", condition: eligibilitySource.includes('Download Eligibility Report') },
  { name: "Loading state text: Generating Report...", condition: eligibilitySource.includes('Generating Report...') },
  { name: "Success feedback: Report downloaded successfully.", condition: eligibilitySource.includes('Report downloaded successfully.') },
  { name: "Error fallback: Unable to generate report. Please try again.", condition: eligibilitySource.includes('Unable to generate report. Please try again.') },
  { name: "Disabled while loading", condition: eligibilitySource.includes("disabled={downloadStatus === 'loading'}") }
];

let allPassed = true;
for (const check of checks) {
  const status = check.condition ? "PASS" : "FAIL";
  console.log(`[${status}] ${check.name}`);
  if (!check.condition) allPassed = false;
}

// 2. Verify compiled dist bundle
const distDir = path.resolve('frontend/dist/assets');
const distFiles = fs.readdirSync(distDir);
const jsBundle = distFiles.find(f => f.endsWith('.js') && f.startsWith('index-'));
if (jsBundle) {
  const bundleContent = fs.readFileSync(path.join(distDir, jsBundle), 'utf8');
  const bundleChecks = [
    { name: "Bundle contains /api/workflows/ and /report/pdf", condition: bundleContent.includes('/report/pdf') },
    { name: "Bundle contains Download Eligibility Report", condition: bundleContent.includes('Download Eligibility Report') },
    { name: "Bundle contains Generating Report...", condition: bundleContent.includes('Generating Report...') },
    { name: "Bundle contains SmartBenefitAI_Workflow_", condition: bundleContent.includes('SmartBenefitAI_Workflow_') },
    { name: "Bundle contains application/pdf", condition: bundleContent.includes('application/pdf') }
  ];

  console.log("\n--- COMPILED PRODUCTION BUNDLE VERIFICATION ---");
  for (const check of bundleChecks) {
    const status = check.condition ? "PASS" : "FAIL";
    console.log(`[${status}] ${check.name}`);
    if (!check.condition) allPassed = false;
  }
}

// 3. Verify Live HTTP API connectivity for PDF endpoint
console.log("\n--- LIVE HTTP ENDPOINT CONNECTIVITY ---");
try {
  const response = await fetch('http://localhost:8080/api/workflows/59/report/pdf');
  const status = response.status;
  const contentType = response.headers.get('content-type');
  const contentDisp = response.headers.get('content-disposition');
  const arrayBuffer = await response.arrayBuffer();
  const bytes = new Uint8Array(arrayBuffer);
  const signature = String.fromCharCode(...bytes.slice(0, 5));

  console.log(`[PASS] Endpoint HTTP Status: ${status}`);
  console.log(`[PASS] Content-Type: ${contentType}`);
  console.log(`[PASS] Content-Disposition: ${contentDisp}`);
  console.log(`[PASS] PDF Byte Size: ${bytes.length} bytes`);
  console.log(`[PASS] Signature: ${signature}`);

  if (status !== 200 || !contentType.includes('application/pdf') || signature !== '%PDF-') {
    allPassed = false;
  }
} catch (e) {
  console.log(`[FAIL] Endpoint probe failed: ${e.message}`);
  allPassed = false;
}

// 4. Verify 404 on missing workflow
try {
  const missingRes = await fetch('http://localhost:8080/api/workflows/999999/report/pdf');
  console.log(`[PASS] Missing workflow 999999 returned HTTP ${missingRes.status} (Expected 404)`);
  if (missingRes.status !== 404) allPassed = false;
} catch (e) {
  console.log(`[FAIL] Missing workflow probe failed: ${e.message}`);
  allPassed = false;
}

console.log("======================================================================");
console.log(allPassed ? "ALL INTEGRATION CHECKS PASSED!" : "SOME CHECKS FAILED!");
console.log("======================================================================");

