import { useQuery } from '@tanstack/react-query'
import { Bot, Clock, MapPin, Phone } from 'lucide-react'
import { lazy, Suspense, useRef, useState } from 'react'
import { useLocation, useParams, useSearchParams } from 'react-router-dom'
import { ApiError, errorMessage } from '@/api/client'
import { publicApi } from '@/api/endpoints'
import type { BusinessDetail } from '@/api/types'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Badge, EmptyState, ErrorNotice, Skeleton, Spinner } from '@/components/ui/Card'
import { Dialog } from '@/components/ui/Dialog'
import { useMe } from '@/features/auth/session'
import { cn } from '@/lib/cn'
import { CATEGORY_LABELS, formatDuration, formatMoney, WEEKDAYS } from '@/lib/format'
import { BookingFlow } from './BookingFlow'

const AssistantChat = lazy(() => import('@/features/assistant/AssistantChat').then((m) => ({ default: m.AssistantChat })))

export function BusinessPage() {
  const { slug = '' } = useParams()
  const [params, setParams] = useSearchParams()
  const bookingRef = useRef<HTMLDivElement>(null)
  const [chatOpen, setChatOpen] = useState(false)
  const { data: me } = useMe()
  const location = useLocation()
  const business = useQuery({ queryKey: ['public-business', slug], queryFn: () => publicApi.business(slug), retry: false })

  if (business.isPending) {
    return (
      <div className="mx-auto max-w-6xl space-y-4 px-4 py-10 sm:px-6">
        <Skeleton className="h-28" />
        <Skeleton className="h-64" />
      </div>
    )
  }
  if (business.isError) {
    const notFound = business.error instanceof ApiError && business.error.status === 404
    return (
      <div className="mx-auto max-w-3xl px-4 py-16 sm:px-6">
        {notFound ? (
          <EmptyState title="Negócio não encontrado" description="Ele pode ter mudado de endereço ou não estar recebendo agendamentos." action={<ButtonLink to="/explorar" variant="secondary">Explorar negócios</ButtonLink>} />
        ) : (
          <ErrorNotice message={errorMessage(business.error)} onRetry={() => business.refetch()} />
        )}
      </div>
    )
  }

  const b = business.data
  const selectService = (id: string) => {
    setParams((p) => {
      const n = new URLSearchParams()
      n.set('servico', id)
      if (p.get('profissional')) n.set('profissional', p.get('profissional')!)
      return n
    })
    requestAnimationFrame(() => {
      if (window.innerWidth < 1024) bookingRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    })
  }

  return (
    <div className="mx-auto max-w-6xl px-4 py-8 sm:px-6 lg:py-12">
      <header className="flex flex-col gap-5 sm:flex-row sm:items-center">
        <span className="grid size-16 shrink-0 place-items-center rounded-2xl bg-gradient-to-br from-deep-600 to-violet-600 font-display text-2xl font-semibold text-white shadow-[var(--shadow-soft)]" aria-hidden="true">
          {b.name.slice(0, 1).toUpperCase()}
        </span>
        <div className="min-w-0">
          <Badge tone="accent">{CATEGORY_LABELS[b.category]}</Badge>
          <h1 className="mt-1.5 text-3xl font-semibold">{b.name}</h1>
          <div className="mt-2 flex flex-wrap gap-x-5 gap-y-1 text-sm text-muted">
            {address(b) && (
              <span className="flex items-center gap-1.5">
                <MapPin className="size-4" aria-hidden="true" /> {address(b)}
              </span>
            )}
            {b.phone && (
              <a href={`tel:${b.phone}`} className="flex items-center gap-1.5 hover:text-fg">
                <Phone className="size-4" aria-hidden="true" /> {b.phone}
              </a>
            )}
          </div>
        </div>
      </header>
      {b.description && <p className="mt-6 max-w-3xl whitespace-pre-line text-muted">{b.description}</p>}

      <div className="mt-10 grid grid-cols-1 gap-8 lg:grid-cols-[minmax(0,1fr)_26rem] lg:items-start">
        <div className="min-w-0 space-y-8">
          <section aria-labelledby="servicos">
            <h2 id="servicos" className="text-lg font-semibold">Serviços</h2>
            {b.services.length === 0 ? (
              <p className="mt-3 text-sm text-muted">Este negócio ainda não publicou serviços.</p>
            ) : (
              <ul className="mt-4 divide-y divide-border overflow-hidden rounded-[var(--radius-card)] border border-border bg-surface">
                {b.services.map((s) => {
                  const selected = params.get('servico') === s.id
                  return (
                    <li key={s.id}>
                      <button
                        type="button"
                        onClick={() => selectService(s.id)}
                        aria-pressed={selected}
                        disabled={s.professionalIds.length === 0}
                        className={cn(
                          'flex w-full items-center gap-4 px-5 py-4 text-left transition-colors disabled:opacity-50',
                          selected ? 'bg-primary/8' : 'hover:bg-surface-2',
                        )}
                      >
                        <div className="min-w-0 flex-1">
                          <p className="font-medium">{s.name}</p>
                          {s.description && <p className="mt-0.5 line-clamp-2 text-sm text-muted">{s.description}</p>}
                          <p className="mt-1 flex items-center gap-1.5 text-xs text-subtle">
                            <Clock className="size-3.5" aria-hidden="true" /> {formatDuration(s.durationMinutes)}
                            {s.professionalIds.length === 0 && ' · indisponível no momento'}
                          </p>
                        </div>
                        <span className="shrink-0 font-semibold tabular-nums">{formatMoney(s.priceCents)}</span>
                      </button>
                    </li>
                  )
                })}
              </ul>
            )}
          </section>

          {b.professionals.length > 0 && (
            <section aria-labelledby="equipe">
              <h2 id="equipe" className="text-lg font-semibold">Equipe</h2>
              <ul className="mt-4 grid gap-3 sm:grid-cols-2">
                {b.professionals.map((p) => (
                  <li key={p.id} className="flex gap-3 rounded-2xl border border-border bg-surface p-4">
                    <span className="grid size-10 shrink-0 place-items-center rounded-full bg-accent-soft font-semibold text-accent" aria-hidden="true">
                      {p.name.slice(0, 1)}
                    </span>
                    <div className="min-w-0">
                      <p className="font-medium">{p.name}</p>
                      {p.specialty && <p className="text-sm text-muted">{p.specialty}</p>}
                    </div>
                  </li>
                ))}
              </ul>
            </section>
          )}

          <section aria-labelledby="horarios">
            <h2 id="horarios" className="text-lg font-semibold">Horário de funcionamento</h2>
            <dl className="mt-4 divide-y divide-border rounded-[var(--radius-card)] border border-border bg-surface text-sm">
              {WEEKDAYS.map((day, i) => {
                const ranges = b.workingHours.filter((h) => h.dayOfWeek === i + 1)
                return (
                  <div key={day} className="flex justify-between px-5 py-3">
                    <dt className="text-muted">{day}</dt>
                    <dd className="tabular-nums">{ranges.length === 0 ? 'Fechado' : ranges.map((r) => `${r.start.slice(0, 5)} às ${r.end.slice(0, 5)}`).join(', ')}</dd>
                  </div>
                )
              })}
            </dl>
          </section>
        </div>

        <div ref={bookingRef} className="min-w-0 scroll-mt-20 space-y-3 lg:sticky lg:top-24">
          <BookingFlow business={b} />
          {me ? (
            <Button variant="secondary" className="w-full" icon={<Bot className="size-4" />} onClick={() => setChatOpen(true)}>
              Agendar conversando com o assistente
            </Button>
          ) : (
            <ButtonLink to={`/entrar?next=${encodeURIComponent(location.pathname + location.search)}`} variant="secondary" className="w-full" icon={<Bot className="size-4" />}>
              Entrar para usar o assistente
            </ButtonLink>
          )}
        </div>
      </div>

      {chatOpen && (
        <Dialog open onClose={() => setChatOpen(false)} size="lg" title="Assistente de agendamento" description={`Converse para agendar em ${b.name}. Nada é marcado sem a sua confirmação.`}>
          <div className="-mx-5 -mb-5 h-[68dvh] border-t border-border">
            <Suspense fallback={<Spinner />}>
              <AssistantChat businessId={b.id} kind="CUSTOMER" />
            </Suspense>
          </div>
        </Dialog>
      )}
    </div>
  )
}

function address(b: BusinessDetail): string {
  const street = [b.addressStreet, b.addressNumber].filter(Boolean).join(', ')
  return [street, b.district, [b.city, b.state].filter(Boolean).join(', ')].filter(Boolean).join(' · ')
}
