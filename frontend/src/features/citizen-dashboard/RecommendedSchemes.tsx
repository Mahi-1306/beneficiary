import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { motion } from 'framer-motion'
import { workflowsApi } from '@/api/workflows'
import { normalizeApiError } from '@/lib/errors'
import { updateWorkflowStatus } from '@/lib/storage'
import WorkflowShell from './WorkflowShell'
import Badge from '@/components/Badge'
import Button from '@/components/Button'
import ErrorMessage from '@/components/ErrorMessage'
import type { Workflow, GovernmentScheme, RecommendationExplanation } from '@/lib/types'

function SchemeCard({
  scheme,
  explanation,
  onSelect,
  selecting,
}: {
  scheme: GovernmentScheme
  explanation?: RecommendationExplanation
  onSelect: () => void
  selecting: boolean
}) {
  const docs = scheme.documentsRequired
    ?.split(/[;,]/)
    .map((doc) => doc.trim())
    .filter(Boolean)
    .slice(0, 3) ?? []

  const benefits = scheme.benefits
    ?.split(/\n|•|\r\n/)
    .map((item) => item.trim())
    .filter(Boolean)
    .slice(0, 3) ?? []

  return (
    <motion.div
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.3 }}
      className="h-full"
    >
      <div className="group flex h-full flex-col rounded-[var(--radius-lg)] border border-[var(--border)] bg-[var(--card)] p-4 shadow-[0_8px_24px_rgba(10,20,60,0.06)] transition-all duration-200 hover:-translate-y-1 hover:border-[var(--primary)] hover:shadow-[0_12px_28px_rgba(15,23,42,0.12)] md:p-5">
        <div className="mb-4 flex items-start justify-between gap-3">
          <div className="min-w-0">
            <p className="text-[10px] font-medium uppercase tracking-[0.16em] text-[var(--muted-foreground)]">
              {scheme.department}
            </p>
            <h3 className="mt-1 text-base font-semibold leading-snug text-[var(--primary)] md:text-lg">
              {scheme.schemeName}
            </h3>
          </div>
          <div className="flex shrink-0 flex-col items-end gap-1.5">
            <Badge variant={scheme.status === 'OPEN' ? 'success' : 'muted'} size="sm">
              {scheme.status}
            </Badge>
            {scheme.eligibilityScore != null && scheme.eligibilityScore > 0 && (
              <span className="text-[10px] font-medium text-[var(--muted-foreground)]">
                Match {scheme.eligibilityScore}
              </span>
            )}
          </div>
        </div>

        <div className="mb-4 flex flex-wrap gap-2">
          <Badge variant="default" size="sm">{scheme.category}</Badge>
          {scheme.level && <Badge variant="accent" size="sm">{scheme.level}</Badge>}
          {scheme.state && <Badge variant="muted" size="sm">{scheme.state}</Badge>}
        </div>

        <p className="mb-4 line-clamp-3 max-h-[72px] overflow-hidden text-sm leading-relaxed text-[var(--muted-foreground)]">
          {scheme.description}
        </p>

        {explanation && (
          <div className="mb-4 rounded-[var(--radius)] border border-[var(--border)] bg-[var(--secondary)] p-3 text-xs space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-1.5">
              <p className="font-semibold text-[var(--primary)]">Why recommended</p>
              <div className="flex flex-wrap gap-1">
                {explanation.recommendationTier === 'ALTERNATIVE' && (
                  <Badge variant="muted" size="sm">
                    {explanation.tierLabel || 'Alternative Assistance'}
                  </Badge>
                )}
                {explanation.verificationStatus && (
                  <Badge variant={explanation.verificationStatus === 'VERIFIED' ? 'success' : 'muted'} size="sm">
                    {explanation.verificationStatus === 'VERIFIED' ? 'Verified Record' : 'Unverified Source Record'}
                  </Badge>
                )}
                {explanation.availabilityStatus && explanation.availabilityStatus !== 'ACTIVE_OPEN' && (
                  <Badge variant="muted" size="sm">
                    {explanation.availabilityStatus.replace(/_/g, ' ')}
                  </Badge>
                )}
              </div>
            </div>
            <p className="leading-relaxed text-[var(--muted-foreground)]">{explanation.matchReason}</p>
            {explanation.matchedAttributes.length > 0 && (
              <div className="flex flex-wrap gap-1">
                {explanation.matchedAttributes.map((attr) => (
                  <Badge key={attr} variant="accent" size="sm">{attr}</Badge>
                ))}
              </div>
            )}
            {explanation.keyConditions.length > 0 && (
              <div>
                <p className="font-medium text-[var(--foreground)]">Key eligibility conditions:</p>
                <ul className="mt-1 list-disc pl-4 space-y-0.5 text-[var(--muted-foreground)]">
                  {explanation.keyConditions.slice(0, 3).map((cond) => (
                    <li key={cond}>{cond}</li>
                  ))}
                </ul>
              </div>
            )}
            {explanation.unknownAttributesRequiringVerification.length > 0 && (
              <div>
                <p className="font-medium text-amber-800">Unverified (AIBERA check needed):</p>
                <ul className="mt-1 list-disc pl-4 space-y-0.5 text-amber-900">
                  {explanation.unknownAttributesRequiringVerification.slice(0, 4).map((item) => (
                    <li key={item}>{item}</li>
                  ))}
                </ul>
              </div>
            )}
            {explanation.officialSourceUrl && (
              <p className="pt-0.5">
                <a
                  href={explanation.officialSourceUrl}
                  target="_blank"
                  rel="noreferrer"
                  className="font-medium text-[var(--primary)] underline hover:opacity-80"
                >
                  Official scheme source →
                </a>
              </p>
            )}
          </div>
        )}

        <div className="mt-auto space-y-3">
          <details className="rounded-[var(--radius)] border border-[var(--border)] bg-[var(--secondary)]">
            <summary className="flex cursor-pointer list-none items-center justify-between gap-2 px-3 py-2 text-xs font-semibold uppercase tracking-[0.08em] text-[var(--primary)]">
              <span>Benefits</span>
              <span className="text-[var(--muted-foreground)]">+</span>
            </summary>
            <div className="border-t border-[var(--border)] px-3 py-2 text-xs leading-relaxed text-[var(--muted-foreground)]">
              {benefits.length > 0 ? (
                <ul className="space-y-1.5">
                  {benefits.map((benefit, index) => (
                    <li key={`${benefit}-${index}`} className="flex gap-2">
                      <span className="mt-1 h-1.5 w-1.5 shrink-0 rounded-full bg-[var(--primary)]" />
                      <span>{benefit}</span>
                    </li>
                  ))}
                </ul>
              ) : (
                <p>{scheme.benefits || 'No benefit details available yet.'}</p>
              )}
            </div>
          </details>

          <details className="rounded-[var(--radius)] border border-[var(--border)] bg-[var(--secondary)]">
            <summary className="flex cursor-pointer list-none items-center justify-between gap-2 px-3 py-2 text-xs font-semibold uppercase tracking-[0.08em] text-[var(--primary)]">
              <span>Eligibility</span>
              <span className="text-[var(--muted-foreground)]">+</span>
            </summary>
            <div className="border-t border-[var(--border)] px-3 py-2 text-xs leading-relaxed text-[var(--muted-foreground)] whitespace-pre-line">
              {scheme.eligibility || 'No eligibility details available yet.'}
            </div>
          </details>

          <details className="rounded-[var(--radius)] border border-[var(--border)] bg-[var(--secondary)]">
            <summary className="flex cursor-pointer list-none items-center justify-between gap-2 px-3 py-2 text-xs font-semibold uppercase tracking-[0.08em] text-[var(--primary)]">
              <span>Documents</span>
              <span className="text-[var(--muted-foreground)]">+</span>
            </summary>
            <div className="border-t border-[var(--border)] px-3 py-2">
              <div className="flex flex-wrap gap-1.5">
                {docs.length > 0 ? (
                  docs.map((doc) => (
                    <Badge key={doc} variant="muted" size="sm">
                      {doc.replace(/_/g, ' ')}
                    </Badge>
                  ))
                ) : (
                  <span className="text-xs text-[var(--muted-foreground)]">No document list provided.</span>
                )}
              </div>
            </div>
          </details>
        </div>

        <div className="mt-5">
          <Button size="sm" loading={selecting} onClick={onSelect} className="w-full justify-center">
            Select This Scheme →
          </Button>
        </div>
      </div>
    </motion.div>
  )
}

export default function RecommendedSchemes({ workflow }: { workflow: Workflow }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [selectingId, setSelectingId] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [search, setSearch] = useState('')

  const selectMutation = useMutation({
    mutationFn: (schemeId: number) => workflowsApi.selectScheme(workflow.id, schemeId),
    onSuccess: (updated) => {
      updateWorkflowStatus(workflow.id, updated.status)
      queryClient.setQueryData<Workflow>(['workflow', workflow.id], (prev) => {
        if (!prev) return prev
        const chosen = (prev.recommendedSchemes ?? []).find((s) => s.id === updated.schemeId) ?? prev.selectedScheme
        return {
          ...prev,
          status: updated.status as Workflow['status'],
          selectedScheme: chosen ?? prev.selectedScheme,
        }
      })
      queryClient.invalidateQueries({ queryKey: ['workflow', workflow.id] })
      queryClient.invalidateQueries({ queryKey: ['requirements', workflow.id] })
      navigate(`/dashboard/workflow/${workflow.id}/documents`)
    },
    onError: (err) => setError(normalizeApiError(err)),
    onSettled: () => setSelectingId(null),
  })

  const schemes = workflow.recommendedSchemes ?? []
  const explanationById = useMemo(() => {
    const map = new Map<number, RecommendationExplanation>()
    for (const item of workflow.recommendationExplanations ?? []) {
      map.set(item.schemeId, item)
    }
    return map
  }, [workflow.recommendationExplanations])
  const filteredSchemes = useMemo(() => {
    const query = search.trim().toLowerCase()
    if (!query) return schemes

    return schemes.filter((scheme) => [
      scheme.schemeName,
      scheme.description,
      scheme.category,
      scheme.department,
      scheme.state,
      scheme.keywords,
      scheme.benefits,
    ].some((value) => value?.toLowerCase().includes(query)))
  }, [schemes, search])

  const { primaryList, alternativeList } = useMemo(() => {
    if (workflow.primarySchemes || workflow.alternativeSchemes) {
      const visibleIds = new Set(filteredSchemes.map((s) => s.id))
      return {
        primaryList: (workflow.primarySchemes ?? []).filter((s) => visibleIds.has(s.id)),
        alternativeList: (workflow.alternativeSchemes ?? []).filter((s) => visibleIds.has(s.id)),
      }
    }
    const prim: GovernmentScheme[] = []
    const alt: GovernmentScheme[] = []
    for (const s of filteredSchemes) {
      if (explanationById.get(s.id)?.recommendationTier === 'ALTERNATIVE') {
        alt.push(s)
      } else {
        prim.push(s)
      }
    }
    return { primaryList: prim, alternativeList: alt }
  }, [filteredSchemes, workflow.primarySchemes, workflow.alternativeSchemes, explanationById])

  const isInsufficientInfo = workflow.retrievalStatus === 'INSUFFICIENT_QUERY_INFO'
  const clarifications = workflow.clarificationQuestions ?? []

  return (
    <WorkflowShell
      workflow={workflow}
      currentStep={1}
      title="Recommended Schemes"
      subtitle={`Based on your need: "${workflow.need}"`}
    >
      {error && <ErrorMessage message={error} onRetry={() => setError(null)} />}

      {schemes.length === 0 ? (
        <div className="text-center py-14 px-6 border border-dashed border-[var(--border)] rounded-[var(--radius-lg)] space-y-4">
          <div className="text-4xl">{isInsufficientInfo ? '💬' : '🔍'}</div>
          <p className="font-semibold text-[var(--primary)]">
            {isInsufficientInfo
              ? 'More details are needed to recommend the right schemes'
              : 'No sufficiently relevant schemes matched all of your requirements'}
          </p>
          <p className="mx-auto max-w-xl text-sm text-[var(--muted-foreground)]">
            {isInsufficientInfo
              ? 'Please clarify what kind of welfare support you are looking for, who is applying, and your home state so Smart Benefit AI can match verified schemes accurately.'
              : 'No accessible scheme in the active catalog satisfied your specific domain, applicant-type, and jurisdiction constraints without conflicts.'}
          </p>
          {clarifications.length > 0 && (
            <div className="mx-auto max-w-xl rounded-[var(--radius)] border border-[var(--border)] bg-[var(--secondary)] p-4 text-left text-sm">
              <p className="font-medium text-[var(--primary)] mb-2">
                {isInsufficientInfo ? 'Please tell us:' : 'Suggestions to refine your search:'}
              </p>
              <ul className="list-disc pl-5 space-y-1 text-[var(--muted-foreground)]">
                {clarifications.map((q) => (
                  <li key={q}>{q}</li>
                ))}
              </ul>
            </div>
          )}
          <Button variant="outline" onClick={() => navigate('/dashboard')}>Modify Need & Try Again</Button>
        </div>
      ) : (
        <div className="space-y-5">
          <div className="relative">
            <svg aria-hidden="true" className="pointer-events-none absolute left-4 top-1/2 h-5 w-5 -translate-y-1/2 text-[var(--muted-foreground)]" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth="2">
              <circle cx="11" cy="11" r="6" />
              <path d="m16 16 4 4" />
            </svg>
            <input
              type="search"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              placeholder="Search recommended schemes…"
              className="w-full rounded-[var(--radius)] border border-[var(--border)] bg-[var(--card)] py-3 pl-11 pr-11 text-sm text-[var(--foreground)] shadow-[0_4px_12px_rgba(10,20,60,0.04)] outline-none transition focus:border-[var(--accent)] focus:ring-2 focus:ring-[var(--ring)]"
            />
            {search && (
              <button
                type="button"
                onClick={() => setSearch('')}
                aria-label="Clear search"
                className="absolute right-3 top-1/2 inline-flex h-7 w-7 -translate-y-1/2 items-center justify-center rounded-full text-[var(--muted-foreground)] transition hover:bg-[var(--secondary)] hover:text-[var(--primary)] focus:outline-none focus:ring-2 focus:ring-[var(--ring)]"
              >
                <svg aria-hidden="true" className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth="2"><path d="m6 6 12 12M18 6 6 18" /></svg>
              </button>
            )}
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 rounded-[var(--radius)] border border-[var(--border)] bg-[var(--secondary)] px-4 py-3">
            <div>
              <p className="mt-1 text-sm font-medium text-[var(--primary)]">
                {primaryList.length} primary scheme{primaryList.length !== 1 ? 's' : ''}
                {alternativeList.length > 0
                  ? ` · ${alternativeList.length} alternative assistance option${alternativeList.length !== 1 ? 's' : ''}`
                  : ''}
              </p>
            </div>
            <Badge variant="accent" size="md">{filteredSchemes.length} total</Badge>
          </div>

          {filteredSchemes.length === 0 ? (
            <div className="rounded-[var(--radius-lg)] border border-dashed border-[var(--border)] py-14 text-center">
              <div className="mb-3 text-3xl">🔍</div>
              <p className="font-medium text-[var(--primary)]">No schemes found</p>
              <p className="mt-1 text-sm text-[var(--muted-foreground)]">Try a different keyword.</p>
            </div>
          ) : (
            <div className="space-y-8">
              {primaryList.length > 0 && (
                <section aria-label="Primary Recommendations" className="space-y-3">
                  <div className="flex items-center justify-between">
                    <h2 className="text-sm font-semibold uppercase tracking-[0.08em] text-[var(--primary)]">
                      Primary Direct Recommendations
                    </h2>
                    <Badge variant="success" size="sm">{primaryList.length}</Badge>
                  </div>
                  <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
                    {primaryList.map((scheme) => (
                      <SchemeCard
                        key={scheme.id}
                        scheme={scheme}
                        explanation={explanationById.get(scheme.id)}
                        onSelect={() => {
                          setSelectingId(scheme.id)
                          selectMutation.mutate(scheme.id)
                        }}
                        selecting={selectingId === scheme.id && selectMutation.isPending}
                      />
                    ))}
                  </div>
                </section>
              )}

              {alternativeList.length > 0 && (
                <section aria-label="Alternative Financial Assistance" className="space-y-3 border-t border-[var(--border)] pt-6">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <h2 className="text-sm font-semibold uppercase tracking-[0.08em] text-[var(--muted-foreground)]">
                        Alternative Financial Assistance &amp; Related Support
                      </h2>
                      <p className="text-xs text-[var(--muted-foreground)]">
                        Includes loans, interest subsidies, or complementary assistance rather than direct grants.
                      </p>
                    </div>
                    <Badge variant="muted" size="sm">{alternativeList.length}</Badge>
                  </div>
                  <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
                    {alternativeList.map((scheme) => (
                      <SchemeCard
                        key={scheme.id}
                        scheme={scheme}
                        explanation={explanationById.get(scheme.id)}
                        onSelect={() => {
                          setSelectingId(scheme.id)
                          selectMutation.mutate(scheme.id)
                        }}
                        selecting={selectingId === scheme.id && selectMutation.isPending}
                      />
                    ))}
                  </div>
                </section>
              )}
            </div>
          )}
        </div>
      )}
    </WorkflowShell>
  )
}
