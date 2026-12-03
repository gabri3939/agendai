import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarCheck, CalendarSearch, CircleCheck, Sparkles } from 'lucide-react'
import { useMemo, useState } from 'react'
import { useLocation, useSearchParams } from 'react-router-dom'
import { ApiError, errorMessage } from '@/api/client'
import { appointmentsApi, newIdempotencyKey, publicApi } from '@/api/endpoints'
import type { AppointmentView, BusinessDetail, Slot } from '@/api/types'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Card, ErrorNotice, Spinner } from '@/components/ui/Card'
import { Textarea } from '@/components/ui/Field'
import { useMe } from '@/features/auth/session'
import { cn } from '@/lib/cn'
import { addDays, formatDateLong, formatDuration, formatMoney, localDate, localTime, todayIn } from '@/lib/format'
import { DateStrip } from './DateStrip'
import { SlotGrid } from './SlotGrid'

const ANY = 'qualquer'

/**
 * Fluxo de agendamento: serviço → profissional → data → horário → confirmação.
 * As escolhas ficam na URL (?servico=&profissional=&data=&horario=) para
 * sobreviver ao login e permitir compartilhar o link.
 *
 * O horário exibido vem do backend, mas só a confirmação garante a reserva:
 * se outra pessoa reservar antes, a API responde 409 com alternativas reais.
 */
export function BookingFlow({ business }: { business: BusinessDetail }) {
  const [params, setParams] = useSearchParams()
  const location = useLocation()
  const { data: me } = useMe()
  const client = useQueryClient()

  const today = todayIn(business.timezone)
  const serviceId = params.get('servico')
  const professionalParam = params.get('profissional') ?? ANY
  const date = params.get('data') ?? today
  const startsAt = params.get('horario')
  const [stripStart, setStripStart] = useState(() => (date > today ? date : today))
  const [notes, setNotes] = useState('')
  const [booked, setBooked] = useState<AppointmentView | null>(null)

  const service = business.services.find((s) => s.id === serviceId) ?? null
  const eligible = business.professionals.filter((p) => service?.professionalIds.includes(p.id))
  const professionalId = professionalParam !== ANY && eligible.some((p) => p.id === professionalParam) ? professionalParam : undefined

  const update = (changes: Record<string, string | null>) =>
    setParams(
      (p) => {
        const n = new URLSearchParams(p)
        for (const [k, v] of Object.entries(changes)) {
          if (v) n.set(k, v)
          else n.delete(k)
        }
        return n
      },
      { replace: true },
    )

  const availability = useQuery({
    queryKey: ['availability', business.slug, serviceId, professionalId ?? ANY, date],
    queryFn: () => publicApi.availability(business.slug, serviceId!, date, professionalId),
    enabled: !!service,
  })

  const next = useMutation({
    mutationFn: () => publicApi.next(business.slug, serviceId!, professionalId, addDays(date, 1)),
    onSuccess: (slots) => {
      if (slots.length > 0) {
        const d = localDate(slots[0].startsAt)
        setStripStart(d)
        update({ data: d, horario: null })
      }
    },
  })

  // Uma chave de idempotência por intenção de reserva: reenvios (ex.: duplo clique,
  // queda de rede) reaproveitam a mesma chave e não duplicam a reserva.
  const intent = `${serviceId}|${professionalId ?? ANY}|${startsAt}|${notes}`
  const idempotencyKey = useMemo(() => newIdempotencyKey(), [intent]) // eslint-disable-line react-hooks/exhaustive-deps

  const book = useMutation({
    mutationFn: () =>
      appointmentsApi.book(
        {
          businessId: business.id,
          serviceId: serviceId!,
          professionalId,
          startsAt: startsAt!,
          notes: notes.trim() || undefined,
        },
        idempotencyKey,
      ),
    onSuccess: (a) => {
      setBooked(a)
      client.invalidateQueries({ queryKey: ['availability', business.slug] })
      client.invalidateQueries({ queryKey: ['my-appointments'] })
    },
    onError: () => client.invalidateQueries({ queryKey: ['availability', business.slug] }),
  })

  const selectedSlot = availability.data?.slots.find((s) => s.startsAt === startsAt) ?? null
  const alternatives = book.error instanceof ApiError ? book.error.problem.alternatives ?? [] : []

  if (booked) return <BookingSuccess appointment={booked} onAgain={() => { setBooked(null); book.reset(); update({ horario: null }) }} />

  return (
    <Card className="overflow-hidden">
      <div className="border-b border-border bg-gradient-to-r from-deep-600/8 to-violet-600/10 px-5 py-4">
        <h2 className="flex items-center gap-2 font-semibold">
          <CalendarCheck className="size-5 text-primary" aria-hidden="true" /> Agendar horário
        </h2>
      </div>

      <div className="space-y-6 p-5">
        {!service ? (
          <div className="space-y-3">
            <p className="text-sm text-muted">Escolha um serviço para ver os horários disponíveis.</p>
            <ul className="space-y-2">
              {business.services.filter((s) => s.professionalIds.length > 0).map((s) => (
                <li key={s.id}>
                  <button
                    type="button"
                    onClick={() => update({ servico: s.id, horario: null })}
                    className="flex w-full items-center justify-between gap-3 rounded-xl border border-border px-4 py-3 text-left text-sm hover:border-primary"
                  >
                    <span className="font-medium">{s.name}</span>
                    <span className="text-muted tabular-nums">{formatMoney(s.priceCents)}</span>
                  </button>
                </li>
              ))}
            </ul>
          </div>
        ) : (
          <>
            <Step n={1} title="Serviço">
              <div className="flex items-center justify-between gap-3 rounded-xl bg-surface-2 px-4 py-3 text-sm">
                <div className="min-w-0">
                  <p className="truncate font-medium">{service.name}</p>
                  <p className="text-muted">
                    {formatDuration(service.durationMinutes)} · {formatMoney(service.priceCents)}
                  </p>
                </div>
                <button type="button" className="shrink-0 font-medium text-primary hover:underline" onClick={() => update({ servico: null, horario: null, profissional: null })}>
                  Trocar
                </button>
              </div>
            </Step>

            <Step n={2} title="Profissional">
              <div className="scroll-strip -mx-1 flex gap-2 overflow-x-auto px-1 pb-1" role="radiogroup" aria-label="Profissional">
                {[{ id: ANY, name: 'Primeiro disponível' }, ...eligible].map((p) => {
                  const active = (professionalId ?? ANY) === p.id
                  return (
                    <button
                      key={p.id}
                      type="button"
                      role="radio"
                      aria-checked={active}
                      onClick={() => update({ profissional: p.id === ANY ? null : p.id, horario: null })}
                      className={cn(
                        'flex shrink-0 items-center gap-2 rounded-full border px-3.5 py-2 text-sm font-medium transition-colors',
                        active ? 'border-primary bg-primary/10 text-primary' : 'border-border text-muted hover:text-fg',
                      )}
                    >
                      {p.id === ANY && <Sparkles className="size-3.5" aria-hidden="true" />}
                      {p.name}
                    </button>
                  )
                })}
              </div>
            </Step>

            <Step n={3} title="Data">
              <DateStrip
                start={stripStart}
                value={date}
                canGoBack={stripStart > today}
                onShift={(d) => setStripStart((s) => (addDays(s, d) < today ? today : addDays(s, d)))}
                onChange={(d) => update({ data: d, horario: null })}
              />
              <p className="mt-2 text-sm text-muted first-letter:uppercase">{formatDateLong(date)}</p>
            </Step>

            <Step n={4} title="Horário">
              {availability.isPending && <Spinner label="Buscando horários livres…" className="py-6" />}
              {availability.isError && <ErrorNotice message={errorMessage(availability.error)} onRetry={() => availability.refetch()} />}
              {availability.data && availability.data.slots.length === 0 && (
                <div className="space-y-3 rounded-xl bg-surface-2 px-4 py-5 text-center text-sm">
                  <p className="text-muted">Nenhum horário livre nesta data.</p>
                  <Button variant="secondary" size="sm" loading={next.isPending} onClick={() => next.mutate()} icon={<CalendarSearch className="size-4" />}>
                    Buscar próximo horário disponível
                  </Button>
                  {next.isSuccess && next.data.length === 0 && <p className="text-muted">Não há horários livres nos próximos dias.</p>}
                </div>
              )}
              {availability.data && availability.data.slots.length > 0 && (
                <SlotGrid slots={availability.data.slots} selected={startsAt} onSelect={(s: Slot) => { book.reset(); update({ horario: s.startsAt }) }} />
              )}
            </Step>

            {startsAt && (
              <Step n={5} title="Confirmação">
                <div className="space-y-4">
                  <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1.5 rounded-xl border border-border p-4 text-sm">
                    <dt className="text-muted">Serviço</dt>
                    <dd className="font-medium">{service.name}</dd>
                    <dt className="text-muted">Quando</dt>
                    <dd className="font-medium first-letter:uppercase">
                      {formatDateLong(localDate(startsAt))}, {localTime(startsAt)}
                    </dd>
                    <dt className="text-muted">Profissional</dt>
                    <dd className="font-medium">
                      {professionalId ? eligible.find((p) => p.id === professionalId)?.name : selectedSlot?.professionals.length === 1 ? selectedSlot.professionals[0].name : 'Primeiro disponível'}
                    </dd>
                    <dt className="text-muted">Valor</dt>
                    <dd className="font-medium">{formatMoney(service.priceCents)}</dd>
                  </dl>

                  {book.isError && (
                    <div className="space-y-3">
                      <ErrorNotice message={book.error instanceof ApiError && book.error.code === 'SLOT_UNAVAILABLE' ? 'Este horário acabou de ser reservado por outra pessoa.' : errorMessage(book.error)} />
                      {alternatives.length > 0 && (
                        <div>
                          <p className="mb-2 text-sm font-medium">Horários livres mais próximos:</p>
                          <div className="flex flex-wrap gap-2">
                            {alternatives.map((a) => (
                              <button
                                key={a.startsAt + a.professionalId}
                                type="button"
                                onClick={() => {
                                  book.reset()
                                  setStripStart(localDate(a.startsAt) < today ? today : localDate(a.startsAt))
                                  update({ data: localDate(a.startsAt), horario: a.startsAt })
                                }}
                                className="rounded-lg border border-primary/40 px-3 py-1.5 text-sm text-primary hover:bg-primary/10"
                              >
                                {localDate(a.startsAt) === date ? '' : `${localDate(a.startsAt).slice(8, 10)}/${localDate(a.startsAt).slice(5, 7)} `}
                                {localTime(a.startsAt)} · {a.professionalName}
                              </button>
                            ))}
                          </div>
                        </div>
                      )}
                    </div>
                  )}

                  {me ? (
                    <>
                      <Textarea label="Observações (opcional)" maxLength={500} rows={2} value={notes} onChange={(e) => setNotes(e.target.value)} placeholder="Ex.: prefiro degradê baixo" />
                      <Button size="lg" variant="accent" className="w-full" loading={book.isPending} onClick={() => book.mutate()}>
                        Confirmar agendamento
                      </Button>
                    </>
                  ) : (
                    <ButtonLink to={`/entrar?next=${encodeURIComponent(location.pathname + location.search)}`} size="lg" className="w-full">
                      Entrar para confirmar
                    </ButtonLink>
                  )}
                </div>
              </Step>
            )}
          </>
        )}
      </div>
    </Card>
  )
}

function Step({ n, title, children }: { n: number; title: string; children: React.ReactNode }) {
  return (
    <section aria-label={title}>
      <h3 className="mb-3 flex items-center gap-2 text-sm font-semibold">
        <span className="grid size-6 place-items-center rounded-full bg-primary/12 text-xs text-primary">{n}</span>
        {title}
      </h3>
      {children}
    </section>
  )
}

function BookingSuccess({ appointment: a, onAgain }: { appointment: AppointmentView; onAgain: () => void }) {
  return (
    <Card className="animate-rise p-6 text-center">
      <span className="mx-auto grid size-14 place-items-center rounded-2xl bg-success-soft text-success">
        <CircleCheck className="size-7" aria-hidden="true" />
      </span>
      <h2 className="mt-4 text-xl font-semibold" role="status">
        Agendamento confirmado!
      </h2>
      <p className="mt-2 text-sm text-muted first-letter:uppercase">
        {a.service.name} com {a.professional.name}
        <br />
        {formatDateLong(localDate(a.startsAt))}, às {localTime(a.startsAt)}
      </p>
      <p className="mt-3 text-xs text-subtle">Você pode cancelar ou remarcar até {localTime(a.cancelDeadline)} de {localDate(a.cancelDeadline).split('-').reverse().join('/')}.</p>
      <div className="mt-6 grid gap-2">
        <ButtonLink to="/app/agendamentos">Ver meus agendamentos</ButtonLink>
        <Button variant="ghost" onClick={onAgain}>
          Agendar outro horário
        </Button>
      </div>
    </Card>
  )
}
