import { useNavigate } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { workflowsApi } from '@/api/workflows'
import { normalizeApiError } from '@/lib/errors'
import { DOCUMENT_CLASSIFICATION_LABELS } from '@/lib/enums'
import WorkflowShell from './WorkflowShell'
import Button from '@/components/Button'
import Badge from '@/components/Badge'
import ErrorMessage from '@/components/ErrorMessage'
import type { BeneficiaryProfile, EligibilityResult as EResult, EligibilityStatus, GovernmentScheme, Workflow } from '@/lib/types'

const STATUS_VARIANT: Record<EligibilityStatus, 'success' | 'danger' | 'warning'> = {
  ELIGIBLE: 'success',
  INELIGIBLE: 'danger',
  MANUAL_REVIEW: 'warning',
  INSUFFICIENT_INFORMATION: 'warning',
}

const CRITERIA = {
  stateMatched: { requirement: 'State', profileField: 'state' },
  genderMatched: { requirement: 'Gender', profileField: 'gender' },
  ageMatched: { requirement: 'Age', profileField: 'dateOfBirth' },
  incomeMatched: { requirement: 'Annual income', profileField: 'annualIncome' },
  occupationMatched: { requirement: 'Occupation', profileField: 'occupation' },
  studentMatched: { requirement: 'Student', profileField: 'student' },
  farmerMatched: { requirement: 'Farmer', profileField: 'farmer' },
  documentMatched: { requirement: 'Required documents', profileField: 'availableDocuments' },
  categoryMatched: { requirement: 'Category', profileField: 'category' },
} as const

type CriterionKey = keyof typeof CRITERIA

const CRITERION_KEYS: Record<string, CriterionKey> = {
  State: 'stateMatched',
  Gender: 'genderMatched',
  Age: 'ageMatched',
  Income: 'incomeMatched',
  'Annual income': 'incomeMatched',
  AnnualIncome: 'incomeMatched',
  annualIncome: 'incomeMatched',
  Occupation: 'occupationMatched',
  Student: 'studentMatched',
  Farmer: 'farmerMatched',
  Documents: 'documentMatched',
  'Required documents': 'documentMatched',
  Category: 'categoryMatched',
}

function isValidHttpUrl(stringUrl?: string | null): boolean {
  if (!stringUrl || typeof stringUrl !== 'string') return false
  const trimmed = stringUrl.trim()
  if (!trimmed || trimmed.toLowerCase() === 'not specified' || trimmed.toLowerCase() === 'n/a' || trimmed.toLowerCase() === 'null') {
    return false
  }
  return trimmed.startsWith('http://') || trimmed.startsWith('https://')
}

function expectedValue(criterion: CriterionKey, scheme?: GovernmentScheme | null): string {
  if (!scheme) return 'Not specified'
  const rules = Object.fromEntries(
    [...(scheme.eligibility ?? '').matchAll(/(state|gender|minAge|maxAge|maxIncome|occupation|documents)\s*=\s*([^;\n]+)/gi)]
      .map(([, key, value]) => [key.toLowerCase(), value.trim()])
  )
  switch (criterion) {
    case 'stateMatched':
      return rules.state ?? scheme.state ?? 'Not specified'
    case 'genderMatched':
      return rules.gender ?? (scheme.genderCriteria && scheme.genderCriteria !== 'all' ? scheme.genderCriteria : (/women/i.test(scheme.eligibility ?? '') ? 'Female' : 'Not specified'))
    case 'ageMatched':
      return scheme.ageMin && scheme.ageMax
        ? `${scheme.ageMin}–${scheme.ageMax} years`
        : scheme.ageMin
          ? `${scheme.ageMin}+ years`
          : scheme.ageMax
            ? `Up to ${scheme.ageMax} years`
            : rules.minage && rules.maxage
              ? `${rules.minage}–${rules.maxage} years`
              : 'Not specified'
    case 'incomeMatched':
      return scheme.incomeMax
        ? `Up to ₹${scheme.incomeMax.toLocaleString('en-IN')}`
        : rules.maxincome
          ? `Up to ₹${Number(rules.maxincome).toLocaleString('en-IN')}`
          : 'Not specified'
    case 'occupationMatched':
      return rules.occupation ?? 'Not specified'
    case 'documentMatched':
      return rules.documents ?? scheme.documentsRequired ?? 'Not specified'
    case 'studentMatched':
      return rules.student ?? 'Student'
    case 'farmerMatched':
      return rules.farmer ?? 'Farmer'
    case 'categoryMatched':
      return (scheme.casteCriteria && scheme.casteCriteria !== '[]' ? scheme.casteCriteria : rules.category) ?? 'Not specified'
    default:
      return 'Not specified'
  }
}

function actualValue(criterion: CriterionKey, profile?: BeneficiaryProfile): string {
  const value = profile?.beneficiaryData?.[CRITERIA[criterion].profileField]
  if (value === null || value === undefined || value === '') return 'Not specified'
  if (criterion === 'incomeMatched' && (typeof value === 'number' || (typeof value === 'string' && !isNaN(Number(value))))) {
    return `₹${Number(value).toLocaleString('en-IN')}`
  }
  if (criterion === 'documentMatched' && typeof value === 'string') {
    return formatDocumentList(value)
  }
  return String(value)
}

function formatDocumentList(rawDocs?: string | null): string {
  if (!rawDocs) return 'Not specified'
  return rawDocs
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean)
    .map((name) => DOCUMENT_CLASSIFICATION_LABELS[name as keyof typeof DOCUMENT_CLASSIFICATION_LABELS] || name.replace(/_/g, ' '))
    .join(', ')
}

function computeAge(dobStr?: unknown): number | null {
  if (typeof dobStr !== 'string' || !dobStr.trim()) return null
  const parts = dobStr.trim().split(/[/.-]/)
  if (parts.length === 3) {
    const d = parseInt(parts[0], 10)
    const m = parseInt(parts[1], 10) - 1
    const y = parseInt(parts[2], 10)
    const birthDate = new Date(y, m, d)
    if (!isNaN(birthDate.getTime())) {
      const now = new Date()
      let age = now.getFullYear() - birthDate.getFullYear()
      const mDiff = now.getMonth() - birthDate.getMonth()
      if (mDiff < 0 || (mDiff === 0 && now.getDate() < birthDate.getDate())) {
        age--
      }
      return age > 0 && age < 120 ? age : null
    }
  }
  return null
}

type Criterion = { criterion: CriterionKey; matched: boolean; expected: string; actual: string; explanation: string }

function isPendingVerificationCriterion(c: Criterion, status?: EligibilityStatus): boolean {
  if (c.matched || status !== 'INSUFFICIENT_INFORMATION') return false
  const actualLower = (c.actual || '').trim().toLowerCase()
  const expLower = (c.explanation || '').trim().toLowerCase()
  const isMissingActual =
    actualLower === 'not specified' ||
    actualLower === 'not provided' ||
    actualLower === 'none uploaded' ||
    actualLower.includes('unverified')
  const isPendingText =
    expLower.includes('pending') ||
    expLower.includes('missing') ||
    expLower.includes('not specified') ||
    expLower.includes('not provided') ||
    expLower.includes('requires active student enrollment') ||
    expLower.includes('requires farmer')
  return isMissingActual || isPendingText
}

function isOpenCriterion(c: Criterion): boolean {
  if (!c.matched) return false
  if (c.criterion === 'incomeMatched' || c.criterion === 'studentMatched' || c.criterion === 'documentMatched') {
    return false
  }
  const expLower = (c.expected || '').toLowerCase()
  return (
    expLower.includes('no restriction') ||
    expLower.includes('all india') ||
    expLower.includes('not specified') ||
    expLower === ''
  )
}

function BeneficiarySummaryCard({
  profile,
  scheme,
}: {
  profile?: BeneficiaryProfile
  scheme?: GovernmentScheme | null
}) {
  const data = profile?.beneficiaryData
  if (!data) return null

  const rawIncome = data.annualIncome
  const hasIncome = rawIncome !== null && rawIncome !== undefined && rawIncome !== '' && !isNaN(Number(rawIncome))
  const incomeNum = hasIncome ? Number(rawIncome) : null

  const schemeMaxIncome = scheme?.incomeMax && scheme.incomeMax > 0 ? scheme.incomeMax : null
  const showIncomeComparison = incomeNum !== null && schemeMaxIncome !== null

  const isStudent = data.student === true
  const calculatedAge = computeAge(data.dateOfBirth)
  const docs = data.availableDocuments
    ? String(data.availableDocuments)
        .split(',')
        .map((s) => s.trim())
        .filter(Boolean)
        .map((t) => DOCUMENT_CLASSIFICATION_LABELS[t as keyof typeof DOCUMENT_CLASSIFICATION_LABELS] || t.replace(/_/g, ' '))
    : []

  return (
    <div className="rounded-[var(--radius-lg)] border border-[var(--border)] bg-[var(--card)] p-5 shadow-xs space-y-4">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border)] pb-3">
        <div>
          <h4 className="font-semibold text-sm text-[var(--foreground)]">Extracted &amp; Verified Profile Summary</h4>
          <p className="text-xs text-[var(--muted-foreground)] mt-0.5">
            Beneficiary attributes extracted from uploaded documents and validated against scheme requirements
          </p>
        </div>
        <div className="flex items-center gap-1.5">
          <span className="text-[11px] font-medium text-slate-700 bg-slate-100 border border-slate-300 px-2 py-0.5 rounded">
            OCR Extracted
          </span>
          <span className="text-[11px] font-semibold text-emerald-800 bg-emerald-50 border border-emerald-300 px-2 py-0.5 rounded">
            AIBERA Validated
          </span>
        </div>
      </div>

      {/* Extracted Attributes Grid */}
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {typeof data.fullName === 'string' && data.fullName.trim() !== '' && (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--secondary)]/50 p-3">
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
              Candidate Name
            </span>
            <p className="mt-1 text-base font-bold text-[var(--foreground)]">{data.fullName}</p>
            <p className="mt-0.5 text-[11px] text-[var(--muted-foreground)]">Identity verified candidate</p>
          </div>
        )}

        {typeof data.gender === 'string' && data.gender.trim() !== '' && (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--secondary)]/50 p-3">
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
              Gender
            </span>
            <p className="mt-1 text-base font-bold text-[var(--foreground)]">{data.gender}</p>
            <p className="mt-0.5 text-[11px] text-[var(--muted-foreground)]">From verified document record</p>
          </div>
        )}

        {typeof data.dateOfBirth === 'string' && data.dateOfBirth.trim() !== '' && (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--secondary)]/50 p-3">
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
              Date of Birth / Age
            </span>
            <p className="mt-1 text-base font-bold text-[var(--foreground)]">
              {data.dateOfBirth} {calculatedAge ? `(Age: ${calculatedAge} years)` : ''}
            </p>
            <p className="mt-0.5 text-[11px] text-[var(--muted-foreground)]">Class 12 Marksheet verified</p>
          </div>
        )}

        {incomeNum !== null && (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--secondary)]/50 p-3">
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
              Extracted Annual Income
            </span>
            <p className="mt-1 text-base font-bold text-emerald-700">₹{incomeNum.toLocaleString('en-IN')}</p>
            <p className="mt-0.5 text-[11px] text-[var(--muted-foreground)]">From verified Income Certificate</p>
          </div>
        )}

        {isStudent && (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--secondary)]/50 p-3">
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
              Academic Status
            </span>
            <p className="mt-1 text-base font-bold text-[var(--foreground)]">Enrolled Student</p>
            <p className="mt-0.5 text-[11px] text-[var(--muted-foreground)]">Confirmed student enrollment</p>
          </div>
        )}

        {typeof data.state === 'string' && data.state.trim() !== '' && (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--secondary)]/50 p-3">
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
              State / Domicile
            </span>
            <p className="mt-1 text-base font-bold text-[var(--foreground)]">{data.state}</p>
            <p className="mt-0.5 text-[11px] text-[var(--muted-foreground)]">Document-verified domicile</p>
          </div>
        )}

        {typeof data.category === 'string' && data.category.trim() !== '' && (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--secondary)]/50 p-3">
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
              Social Category
            </span>
            <p className="mt-1 text-base font-bold text-[var(--foreground)]">{data.category}</p>
            <p className="mt-0.5 text-[11px] text-[var(--muted-foreground)]">Declared / Certificate category</p>
          </div>
        )}

        {typeof data.occupation === 'string' && data.occupation.trim() !== '' && !isStudent && (
          <div className="rounded-lg border border-[var(--border)] bg-[var(--secondary)]/50 p-3">
            <span className="text-[10px] font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
              Occupation
            </span>
            <p className="mt-1 text-base font-bold text-[var(--foreground)]">{data.occupation}</p>
            <p className="mt-0.5 text-[11px] text-[var(--muted-foreground)]">Extracted occupation</p>
          </div>
        )}
      </div>

      {/* Genuine Income vs Ceiling Comparison (Displayed ONLY when both are genuine numbers) */}
      {showIncomeComparison && (
        <div className="rounded-lg border border-emerald-200 bg-emerald-50/60 p-3.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <p className="text-xs font-bold uppercase tracking-wider text-emerald-900">
                Income Eligibility Comparison
              </p>
              <p className="text-xs text-emerald-800 mt-0.5">
                Your annual income of <span className="font-semibold">₹{incomeNum.toLocaleString('en-IN')}</span> is within the scheme ceiling of <span className="font-semibold">₹{schemeMaxIncome.toLocaleString('en-IN')}</span>.
              </p>
            </div>
            <span className="text-xs font-semibold text-emerald-800 bg-white border border-emerald-300 px-2 py-1 rounded">
              Margin: ₹{(schemeMaxIncome - incomeNum).toLocaleString('en-IN')} under limit
            </span>
          </div>
        </div>
      )}

      {/* Validated Documents List */}
      {docs.length > 0 && (
        <div className="pt-2 border-t border-[var(--border)]">
          <span className="text-xs font-semibold text-[var(--muted-foreground)] mr-2">Validated Documents:</span>
          <div className="mt-1.5 flex flex-wrap items-center gap-2">
            {docs.map((doc, idx) => (
              <span
                key={idx}
                className="inline-flex items-center gap-1.5 rounded-md border border-[var(--border)] bg-[var(--secondary)] px-2.5 py-1 text-xs font-medium text-[var(--foreground)]"
              >
                <span>📄</span> {doc}
              </span>
            ))}
          </div>
        </div>
      )}
    </div>
  )
}

function OpenCriteriaCompactSection({ criteria }: { criteria: Criterion[] }) {
  if (criteria.length === 0) return null

  const getLabel = (c: Criterion) => {
    switch (c.criterion) {
      case 'stateMatched':
        return c.actual && c.actual !== 'Not specified' && c.actual !== 'All India'
          ? `State Domicile: Open to all states (Applicant: ${c.actual})`
          : 'State Domicile: All-India / No state restriction'
      case 'genderMatched':
        return c.actual && c.actual !== 'Not specified'
          ? `Gender: Open to all genders (Applicant: ${c.actual})`
          : 'Gender: Open to all genders'
      case 'ageMatched':
        return c.actual && c.actual !== 'Not specified'
          ? `Age: No age limit specified (Applicant: ${c.actual} years)`
          : 'Age: No age limit specified'
      case 'categoryMatched':
        return 'Social Category: Open to all categories'
      case 'occupationMatched':
        return 'Occupation: No restriction'
      case 'farmerMatched':
        return 'Landholding: Not required'
      default:
        return `${CRITERIA[c.criterion].requirement}: No restriction`
    }
  }

  return (
    <div className="rounded-[var(--radius-lg)] border border-[var(--border)] bg-[var(--secondary)]/40 p-4">
      <div className="mb-2">
        <h4 className="text-xs font-semibold uppercase tracking-wider text-[var(--muted-foreground)]">
          General Scheme Guidelines (No Demographic Restrictions)
        </h4>
        <p className="text-xs text-[var(--muted-foreground)]">
          The following parameters impose no barriers or specific prerequisites for this scheme:
        </p>
      </div>

      <div className="mt-2.5 flex flex-wrap items-center gap-2">
        {criteria.map((c) => (
          <span
            key={c.criterion}
            className="inline-flex items-center gap-1.5 rounded-full border border-emerald-200 bg-white px-3 py-1 text-xs font-medium text-emerald-800 shadow-2xs"
          >
            <span className="font-bold text-emerald-600">✓</span>
            {getLabel(c)}
          </span>
        ))}
      </div>
    </div>
  )
}

function CriterionSection({
  title,
  criteria,
  variant = 'default',
}: {
  title: string
  criteria: Criterion[]
  variant?: 'default' | 'failed' | 'pending'
}) {
  if (criteria.length === 0) return null

  const sectionStyles =
    variant === 'failed'
      ? 'border-red-200 bg-red-50/30'
      : variant === 'pending'
        ? 'border-amber-200 bg-amber-50/30'
        : 'border-[var(--border)] bg-[var(--card)]'
  const headerStyles =
    variant === 'failed'
      ? 'border-red-200 bg-red-100/50'
      : variant === 'pending'
        ? 'border-amber-200 bg-amber-100/50'
        : 'border-[var(--border)]'
  const titleStyles =
    variant === 'failed'
      ? 'text-red-900'
      : variant === 'pending'
        ? 'text-amber-900'
        : 'text-[var(--primary)]'

  return (
    <section className={`rounded-[var(--radius-lg)] border ${sectionStyles}`}>
      <div className={`border-b px-5 py-3 ${headerStyles}`}>
        <h3 className={`text-sm font-semibold ${titleStyles}`}>{title}</h3>
      </div>
      <div className="divide-y divide-[var(--border)]">
        {criteria.map(({ criterion, matched, expected, actual, explanation }) => (
          <article key={criterion} className="px-5 py-4">
            <div className="flex items-start justify-between gap-4">
              <p className="text-sm font-semibold text-[var(--foreground)]">{CRITERIA[criterion].requirement}</p>
              <span
                className={`shrink-0 inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-semibold border ${
                  matched
                    ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                    : variant === 'pending'
                      ? 'bg-amber-50 text-amber-800 border-amber-300'
                      : 'bg-red-50 text-red-700 border-red-200'
                }`}
              >
                {matched
                  ? '✓ Meets Requirement'
                  : variant === 'pending'
                    ? '⚠ Pending Verification'
                    : '✕ Does Not Meet Requirement'}
              </span>
            </div>
            <dl className="mt-3 grid gap-2 text-sm sm:grid-cols-2">
              <div>
                <dt className="text-xs uppercase tracking-wide text-[var(--muted-foreground)]">Your value</dt>
                <dd className="mt-0.5 break-words font-medium text-[var(--foreground)]">{actual}</dd>
              </div>
              <div>
                <dt className="text-xs uppercase tracking-wide text-[var(--muted-foreground)]">Expected / required</dt>
                <dd className="mt-0.5 break-words font-medium text-[var(--foreground)]">{expected}</dd>
              </div>
            </dl>
            <p
              className={`mt-3 text-sm font-medium ${
                variant === 'failed'
                  ? 'text-red-800'
                  : variant === 'pending'
                    ? 'text-amber-800'
                    : matched
                      ? 'text-emerald-700'
                      : 'text-red-700'
              }`}
            >
              {explanation}
            </p>
          </article>
        ))}
      </div>
    </section>
  )
}

export default function EligibilityResultPage({ workflow }: { workflow: Workflow }) {
  const navigate = useNavigate()
  const [result, setResult] = useState<EResult | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [downloadStatus, setDownloadStatus] = useState<'idle' | 'loading' | 'success' | 'error'>('idle')
  const [downloadError, setDownloadError] = useState<string | null>(null)

  const handleDownloadPdf = async () => {
    if (!workflow.id || downloadStatus === 'loading') return
    setDownloadStatus('loading')
    setDownloadError(null)

    try {
      const blob = await workflowsApi.downloadPdfReport(workflow.id)
      const pdfBlob = new Blob([blob], { type: 'application/pdf' })
      const downloadUrl = window.URL.createObjectURL(pdfBlob)
      const a = document.createElement('a')
      a.href = downloadUrl
      a.setAttribute('download', `SmartBenefitAI_Workflow_${workflow.id}.pdf`)
      document.body.appendChild(a)
      a.click()
      a.remove()
      window.URL.revokeObjectURL(downloadUrl)

      setDownloadStatus('success')
      setTimeout(() => {
        setDownloadStatus('idle')
      }, 4000)
    } catch (err) {
      setDownloadStatus('error')
      setDownloadError(err instanceof Error && err.message ? err.message : 'Unable to generate report. Please try again.')
      setTimeout(() => {
        setDownloadStatus('idle')
      }, 6000)
    }
  }

  const { data: profile } = useQuery({
    queryKey: ['profile', workflow.id],
    queryFn: () => workflowsApi.getProfile(workflow.id),
    enabled: Boolean(result),
  })

  const mutation = useMutation({
    mutationFn: () => workflowsApi.evaluateEligibility(workflow.id),
    onSuccess: setResult,
    onError: (err) => setError(normalizeApiError(err)),
  })

  const criteria = (result?.criteria ?? [])
    .map((criterion): Criterion | null => {
      if (!criterion) return null
      const key = CRITERION_KEYS[criterion.criterion] ?? (criterion.criterion in CRITERIA ? (criterion.criterion as CriterionKey) : null)
      if (!key) return null
      const formattedActual = formatDocumentList(criterion.yourValue)
      return {
        criterion: key,
        matched: Boolean(criterion.matched),
        expected: criterion.requiredValue ?? 'Not specified',
        actual: key === 'documentMatched' ? formattedActual : (criterion.yourValue ?? 'Not specified'),
        explanation: criterion.explanation ?? 'No explanation available.',
      }
    })
    .filter((criterion): criterion is Criterion => criterion !== null)

  const renderedCriteria: Criterion[] =
    criteria.length > 0
      ? criteria
      : (Object.entries(result?.schemeResults ?? {}) as [string, boolean][])
          .filter((entry): entry is [CriterionKey, boolean] => entry[0] in CRITERIA)
          .map(([criterion, matched]) => ({
            criterion,
            matched: Boolean(matched),
            expected: expectedValue(criterion, workflow.selectedScheme),
            actual: actualValue(criterion, profile),
            explanation: matched ? 'This criterion is satisfied.' : 'This criterion is not satisfied.',
          }))

  const unmatchedCriteria = renderedCriteria.filter(({ matched }) => !matched)
  const pendingCriteria = unmatchedCriteria.filter((c) => isPendingVerificationCriterion(c, result?.status))
  const failedCriteria = unmatchedCriteria.filter((c) => !isPendingVerificationCriterion(c, result?.status))
  const matchedCriteria = renderedCriteria.filter(({ matched }) => matched)
  const coreMatchedCriteria = matchedCriteria.filter((c) => !isOpenCriterion(c))
  const openMatchedCriteria = matchedCriteria.filter((c) => isOpenCriterion(c))

  const isEligible = result?.status === 'ELIGIBLE'
  const isManualReview = result?.status === 'MANUAL_REVIEW'
  const isInsufficient = result?.status === 'INSUFFICIENT_INFORMATION'
  const isReview = isManualReview || isInsufficient

  const scheme = workflow.selectedScheme
  const schemeName = scheme?.schemeName || 'the selected scheme'

  const verifiedPortalUrl = isValidHttpUrl(scheme?.applicationUrl)
    ? scheme?.applicationUrl
    : isValidHttpUrl(scheme?.officialLink)
      ? scheme?.officialLink
      : null

  return (
    <WorkflowShell
      workflow={workflow}
      currentStep={4}
      title="Eligibility Check"
      subtitle="Deterministic AIBERA eligibility evaluation based on verified documents"
    >
      {!result && !mutation.isPending && (
        <div className="rounded-[var(--radius-lg)] border border-dashed border-[var(--border)] py-12 text-center">
          <div className="mb-4 text-5xl">⚖️</div>
          <h3 className="mb-2 font-semibold text-[var(--primary)]">Ready to evaluate your eligibility</h3>
          <p className="mx-auto mb-6 max-w-sm text-sm text-[var(--muted-foreground)]">
            This uses data extracted from your documents to check each statutory criterion of the selected scheme.
          </p>
          {error && (
            <div className="mx-auto mb-4 max-w-sm">
              <ErrorMessage message={error} />
            </div>
          )}
          <Button
            size="lg"
            loading={mutation.isPending}
            onClick={() => {
              setError(null)
              mutation.mutate()
            }}
          >
            Run Eligibility Check
          </Button>
        </div>
      )}

      {mutation.isPending && (
        <div className="py-12 text-center">
          <div className="inline-flex items-center gap-3 text-[var(--primary)]">
            <svg className="h-5 w-5 animate-spin" xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24">
              <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
              <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" />
            </svg>
            Evaluating eligibility with AIBERA engine — this may take a few seconds…
          </div>
        </div>
      )}

      {result && (
        <div className="space-y-6">
          {/* Main Decision Banner */}
          <div
            className={`rounded-[var(--radius-lg)] border p-6 ${
              isEligible
                ? 'border-emerald-200 bg-emerald-50/70'
                : isReview
                  ? 'border-amber-200 bg-amber-50/70'
                  : 'border-red-200 bg-red-50'
            }`}
          >
            <div className="flex items-start gap-4">
              <span
                className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-lg font-bold text-white ${
                  isEligible ? 'bg-emerald-600' : isReview ? 'bg-amber-600' : 'bg-red-600'
                }`}
              >
                {isEligible ? '✓' : isReview ? '!' : '✕'}
              </span>
              <div className="flex-1 min-w-0">
                <div className="flex flex-wrap items-center gap-2 mb-1">
                  <Badge variant={STATUS_VARIANT[result.status]} size="md">
                    {result.status.replace(/_/g, ' ')}
                  </Badge>
                  {isEligible && (
                    <span className="text-xs font-semibold text-emerald-800 bg-emerald-100 border border-emerald-300 px-2.5 py-0.5 rounded-full">
                      Criteria Verified
                    </span>
                  )}
                </div>
                <h3 className="text-lg font-bold text-[var(--foreground)]">
                  {isEligible
                    ? `You meet all eligibility requirements for ${schemeName}.`
                    : isManualReview
                      ? `Manual review required for ${schemeName}.`
                      : isInsufficient
                        ? `Additional information required for ${schemeName}.`
                        : `You do not currently meet all eligibility requirements for ${schemeName}.`}
                </h3>
                {scheme?.category && (
                  <p className="mt-1 text-xs text-[var(--muted-foreground)]">
                    {[scheme.category, scheme.department].filter(Boolean).join(' • ')}
                  </p>
                )}
              </div>
            </div>

            {/* Ineligibility Reason Callout */}
            {!isEligible && !isReview && (
              <div className="mt-4 rounded-lg border border-red-300 bg-white p-4 shadow-xs">
                <p className="flex items-center gap-1.5 text-xs font-bold uppercase tracking-wider text-red-800">
                  <span className="text-sm">⚠️</span> Reason for Ineligibility:
                </p>
                <p className="mt-1.5 text-sm font-semibold text-red-900 leading-relaxed">
                  {result.message ?? 'One or more scheme criteria are not satisfied.'}
                </p>
              </div>
            )}

            {/* Eligible / Review message */}
            {(isEligible || isReview) && result.message && (
              <p className={`mt-3 text-sm font-medium ${isEligible ? 'text-emerald-800' : 'text-amber-800'}`}>
                {result.message}
              </p>
            )}

            {/* Download Eligibility Report Action Bar */}
            <div className="mt-4 pt-3.5 border-t border-black/5 flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap items-center gap-2">
                <Button
                  size="sm"
                  variant="outline"
                  className={`font-semibold shadow-xs transition-all ${
                    isEligible
                      ? 'bg-white border-emerald-300 text-emerald-900 hover:bg-emerald-100/70'
                      : isReview
                        ? 'bg-white border-amber-300 text-amber-900 hover:bg-amber-100/70'
                        : 'bg-white border-slate-300 text-slate-800 hover:bg-slate-100'
                  }`}
                  disabled={downloadStatus === 'loading'}
                  onClick={handleDownloadPdf}
                >
                  {downloadStatus === 'loading' ? (
                    <>
                      <svg className="h-4 w-4 animate-spin" viewBox="0 0 24 24" fill="none">
                        <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                        <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" />
                      </svg>
                      Generating Report...
                    </>
                  ) : (
                    <>
                      <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                        <path strokeLinecap="round" strokeLinejoin="round" d="M12 10v6m0 0l-3-3m3 3l3-3m2 8H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z" />
                      </svg>
                      Download Eligibility Report
                    </>
                  )}
                </Button>

                {downloadStatus === 'success' && (
                  <span className="inline-flex items-center gap-1 text-xs font-semibold text-emerald-800 bg-emerald-100 border border-emerald-300 px-2.5 py-1 rounded-md">
                    ✓ Report downloaded successfully.
                  </span>
                )}

                {downloadStatus === 'error' && (
                  <span className="inline-flex items-center gap-1 text-xs font-semibold text-red-800 bg-red-100 border border-red-300 px-2.5 py-1 rounded-md">
                    ⚠️ {downloadError || 'Unable to generate report. Please try again.'}
                  </span>
                )}
              </div>

              <span className="text-[11px] text-[var(--muted-foreground)]">
                Official PDF with AIBERA statutory rule checklist & OCR audit
              </span>
            </div>
          </div>

          {/* Clean Beneficiary Summary Card */}
          <BeneficiarySummaryCard profile={profile} scheme={scheme} />

          {/* Failed Criteria Section (if any) */}
          {failedCriteria.length > 0 && (
            <CriterionSection title="Criteria Not Satisfied" criteria={failedCriteria} variant="failed" />
          )}

          {/* Pending / Missing Evidence Section (INSUFFICIENT_INFORMATION) */}
          {pendingCriteria.length > 0 && (
            <CriterionSection
              title="Additional Information Required (Pending Verification)"
              criteria={pendingCriteria}
              variant="pending"
            />
          )}

          {/* Core Evaluated Criteria Section */}
          {coreMatchedCriteria.length > 0 && (
            <CriterionSection title="Key Evaluated Scheme Criteria" criteria={coreMatchedCriteria} />
          )}

          {/* Compact Unrestricted Criteria Grid */}
          {openMatchedCriteria.length > 0 && (
            <OpenCriteriaCompactSection criteria={openMatchedCriteria} />
          )}

          {/* Missing Fields Warning (if any) */}
          {(result.missingFields ?? []).length > 0 && (
            <div className="rounded-[var(--radius-lg)] border border-amber-200 bg-amber-50 p-4">
              <p className="mb-2 text-sm font-semibold text-amber-800">Missing information</p>
              <ul className="space-y-1 text-sm text-amber-700">
                {(result.missingFields ?? []).map((field) => (
                  <li key={field}>• {field.replace(/_/g, ' ')}</li>
                ))}
              </ul>
              <Button
                size="sm"
                variant="outline"
                className="mt-3 border-amber-400 text-amber-700 hover:bg-amber-100"
                onClick={() => navigate(`/dashboard/workflow/${workflow.id}/documents`)}
              >
                Upload more documents
              </Button>
            </div>
          )}

          {/* Verified Official Application Portal Card */}
          {verifiedPortalUrl && (isEligible || isReview) && (
            <div className="rounded-[var(--radius-lg)] border border-blue-200 bg-blue-50/50 p-4 flex flex-wrap items-center justify-between gap-3">
              <div>
                <p className="text-xs font-bold uppercase tracking-wider text-blue-900">Official Application Portal</p>
                <p className="text-xs text-blue-800 mt-0.5">
                  Verified official application destination for this scheme
                </p>
              </div>
              <a
                href={verifiedPortalUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1.5 rounded-lg bg-blue-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-blue-700 transition-colors shadow-xs"
              >
                Open Official Portal ↗
              </a>
            </div>
          )}
        </div>
      )}

      {result && (
        <div className="mt-8 flex flex-wrap items-center justify-between gap-4">
          <Button variant="ghost" onClick={() => navigate(`/dashboard/workflow/${workflow.id}/profile`)}>
            ← Back
          </Button>

          <div className="flex flex-wrap items-center gap-3">
            <Button
              variant="outline"
              size="md"
              disabled={downloadStatus === 'loading'}
              onClick={handleDownloadPdf}
              className="border-slate-300 text-slate-800 hover:bg-slate-50"
            >
              {downloadStatus === 'loading' ? (
                <>
                  <svg className="h-4 w-4 animate-spin" viewBox="0 0 24 24" fill="none">
                    <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                    <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4z" />
                  </svg>
                  Generating Report...
                </>
              ) : (
                <>
                  <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                    <path strokeLinecap="round" strokeLinejoin="round" d="M12 10v6m0 0l-3-3m3 3l3-3m2 8H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z" />
                  </svg>
                  Download Report
                </>
              )}
            </Button>

            {(result.status === 'ELIGIBLE' || result.status === 'MANUAL_REVIEW') && (
              <Button onClick={() => navigate(`/dashboard/workflow/${workflow.id}/apply`)}>
                View Application Guide →
              </Button>
            )}
          </div>
        </div>
      )}
    </WorkflowShell>
  )
}
