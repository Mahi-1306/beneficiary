import { useParams, useNavigate, Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { schemesApi } from '@/api/schemes'
import Badge from '@/components/Badge'
import Button from '@/components/Button'
import { Skeleton } from '@/components/Skeleton'

export default function SchemeDetail() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()

  const { data: schemes, isLoading } = useQuery({
    queryKey: ['schemes'],
    queryFn: schemesApi.list,
  })

  const scheme = schemes?.find((s) => s.id === Number(id))

  if (isLoading) {
    return (
      <div className="max-w-4xl mx-auto px-4 py-12 space-y-4">
        <Skeleton className="h-8 w-2/3" />
        <Skeleton className="h-4 w-full" />
        <Skeleton className="h-4 w-5/6" />
      </div>
    )
  }

  if (!scheme) {
    return (
      <div className="max-w-4xl mx-auto px-4 py-20 text-center">
        <p className="text-[var(--muted-foreground)] mb-4">Scheme not found.</p>
        <Link to="/schemes" className="text-[var(--primary)] underline">Back to Schemes</Link>
      </div>
    )
  }

  const docs = scheme.documentsRequired?.split(/[\n,;]+/).map((s) => s.trim()).filter(Boolean) ?? []

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-10">
      <button onClick={() => navigate(-1)} className="flex items-center gap-2 text-sm text-[var(--muted-foreground)] hover:text-[var(--primary)] mb-6 transition-colors">
        ← Back
      </button>

      <div className="bg-[var(--card)] border border-[var(--border)] rounded-[var(--radius-lg)] overflow-hidden shadow-sm">
        <div className="bg-gradient-to-r from-[var(--primary)] to-[#2a3a7a] px-8 py-8 text-white">
          <div className="flex flex-wrap gap-2 mb-4">
            <Badge variant="accent" size="md">{scheme.category}</Badge>
            <Badge variant={scheme.status === 'OPEN' || scheme.status === 'ACTIVE' ? 'success' : 'muted'} size="md">{scheme.status}</Badge>
            {scheme.verified && <Badge variant="success" size="md">✓ Verified</Badge>}
            {scheme.beneficiaryType && <Badge variant="muted" size="md">{scheme.beneficiaryType}</Badge>}
          </div>
          <h1 className="font-display text-3xl mb-2">{scheme.schemeName}</h1>
          <p className="text-white/60 text-sm">
            {scheme.department || scheme.ministry || 'Government of India'} · {scheme.state || 'All India'}
          </p>
        </div>

        <div className="p-8 space-y-8">
          {/* Structured Criteria Highlights if available */}
          {(scheme.ageMin || scheme.ageMax || scheme.incomeMax || scheme.genderCriteria || scheme.casteCriteria) && (
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-4 p-4 bg-[var(--secondary)] rounded-[var(--radius)] text-sm">
              <div>
                <span className="block text-xs text-[var(--muted-foreground)]">Age Criteria</span>
                <span className="font-semibold text-[var(--foreground)]">
                  {scheme.ageMin && scheme.ageMax ? `${scheme.ageMin} - ${scheme.ageMax} yrs` :
                   scheme.ageMin ? `${scheme.ageMin}+ yrs` :
                   scheme.ageMax ? `Up to ${scheme.ageMax} yrs` : 'No age limit'}
                </span>
              </div>
              <div>
                <span className="block text-xs text-[var(--muted-foreground)]">Max Annual Income</span>
                <span className="font-semibold text-[var(--foreground)]">
                  {scheme.incomeMax ? `₹${scheme.incomeMax.toLocaleString('en-IN')}` : 'No income cap'}
                </span>
              </div>
              <div>
                <span className="block text-xs text-[var(--muted-foreground)]">Eligible Gender</span>
                <span className="font-semibold text-[var(--foreground)] capitalize">
                  {scheme.genderCriteria || 'All genders'}
                </span>
              </div>
              <div>
                <span className="block text-xs text-[var(--muted-foreground)]">Target Category</span>
                <span className="font-semibold text-[var(--foreground)]">
                  {scheme.casteCriteria && scheme.casteCriteria !== '[]' ? scheme.casteCriteria.replace(/[\[\]"]/g, '') : 'All Categories'}
                </span>
              </div>
            </div>
          )}

          <Section title="About this Scheme">
            <p className="text-[var(--muted-foreground)] leading-relaxed whitespace-pre-line">{scheme.description}</p>
          </Section>

          <Section title="Benefits">
            <p className="text-[var(--muted-foreground)] leading-relaxed whitespace-pre-line">{scheme.benefits}</p>
          </Section>

          <Section title="Eligibility">
            <p className="text-[var(--muted-foreground)] leading-relaxed whitespace-pre-line">{scheme.eligibility}</p>
          </Section>

          {docs.length > 0 && (
            <Section title="Documents Required">
              <ul className="flex flex-wrap gap-2">
                {docs.map((doc) => (
                  <Badge key={doc} variant="muted" size="md">{doc.replace(/^[-•*]\s*/, '').replace(/_/g, ' ')}</Badge>
                ))}
              </ul>
            </Section>
          )}

          {scheme.application && (
            <Section title="How to Apply">
              <p className="text-[var(--muted-foreground)] leading-relaxed whitespace-pre-line">{scheme.application}</p>
            </Section>
          )}

          <div className="flex flex-col sm:flex-row gap-3 pt-4 border-t border-[var(--border)]">
            <Button
              size="lg"
              onClick={() => navigate('/dashboard')}
            >
              Check My Eligibility
            </Button>
            {scheme.applicationLink && (
              <a
                href={scheme.applicationLink}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center justify-center gap-2 px-6 py-3.5 text-sm font-semibold rounded-[var(--radius)] bg-[var(--primary)] text-white hover:opacity-90 transition-opacity"
              >
                Apply Online ↗
              </a>
            )}
            {scheme.officialLink && (
              <a
                href={scheme.officialLink}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center justify-center gap-2 px-6 py-3.5 text-sm font-medium rounded-[var(--radius)] border border-[var(--primary)] text-[var(--primary)] hover:bg-[var(--secondary)] transition-colors"
              >
                Official Website ↗
                <span className="sr-only">(opens in a new tab)</span>
              </a>
            )}
          </div>
          <p className="text-xs text-[var(--muted-foreground)]">
            ↗ External links redirect to official government department portals.
          </p>
        </div>
      </div>
    </div>
  )
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div>
      <h2 className="font-semibold text-[var(--primary)] mb-2">{title}</h2>
      {children}
    </div>
  )
}
