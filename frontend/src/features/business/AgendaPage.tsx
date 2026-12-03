import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Ban, CalendarDays, ChevronLeft, ChevronRight, Phone } from 'lucide-react'
import { useMemo, useState } from 'react'
import { errorMessage } from '@/api/client'
import { agendaApi, appointmentsApi, catalogApi } from '@/api/endpoints'
import type { AgendaAppointment, AgendaBlock, Professional } from '@/api/types'
import { Button } from '@/components/ui/Button'
import { Badge, Card, EmptyState, ErrorNotice, Spinner, statusTone } from '@/components/ui/Card'
import { Dialog } from '@/components/ui/Dialog'
import { Input, Select } from '@/components/ui/Field'
import { Segmented } from '@/components/ui/Segmented'
import { useToast } from '@/components/ui/Toast'
import { cn } from '@/lib/cn'
import {
  addDays,
  dayOfMonth,
  formatDateLong,
  formatDateShort,
  formatMoney,
  localDate,
  localMinutes,
  localTime,
  offsetOf,
  startOfWeek,
  STATUS_LABELS,
  todayIn,
  weekdayShort,
} from '@/lib/format'
import { useNow } from '@/lib/useNow'
import { useBusinessContext } from './BusinessPages'

type View = 'day' | 'week'
const HOUR_PX = 64

export function AgendaPage() {
  const { business, isAdmin } = useBusinessContext()
  const tz = business.timezone
  const today = todayIn(tz)
  const [view, setView] = useState<View>('day')
  const [anchor, setAnchor] = useState(today)
  const [proFilter, setProFilter] = useState('')
  const [selected, setSelected] = useState<AgendaAppointment | null>(null)
  const [selectedBlock, setSelectedBlock] = useState<AgendaBlock | null>(null)
  const [blocking, setBlocking] = useState(false)

  const start = view === 'day' ? anchor : startOfWeek(anchor)
  const days = view === 'day' ? 1 : 7
  const end = addDays(start, days)
  const from = `${start}T00:00:00${offsetOf(tz, start)}`
  const to = `${end}T00:00:00${offsetOf(tz, end)}`

  const pros = useQuery({ queryKey: ['professionals', business.id], queryFn: () => catalogApi.professionals(business.id) })
  const agenda = useQuery({
    queryKey: ['agenda', business.id, from, to, proFilter],
    queryFn: () => agendaApi.get(business.id, from, to, proFilter || undefined),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  })

  const visibleAppointments = (agenda.data?.appointments ?? []).filter((a) => a.status !== 'CANCELLED')
  const myPro = pros.data?.find((p) => p.isMe)
  const columns: Professional[] = useMemo(() => {
    const all = (pros.data ?? []).filter((p) => p.active)
    if (!isAdmin) return myPro ? [myPro] : []
    return proFilter ? all.filter((p) => p.id === proFilter) : all
  }, [pros.data, isAdmin, myPro, proFilter])

  const label = view === 'day' ? formatDateLong(anchor) : `${formatDateShort(start)} a ${formatDateShort(addDays(start, 6))}`
  const step = view === 'day' ? 1 : 7

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <Segmented label="Visualização" value={view} onChange={setView} options={[{ value: 'day', label: 'Dia' }, { value: 'week', label: 'Semana' }]} />
        <div className="flex items-center gap-1">
          <button type="button" onClick={() => setAnchor(addDays(anchor, -step))} className="grid size-10 place-items-center rounded-xl text-muted hover:bg-surface-2" aria-label="Anterior">
            <ChevronLeft className="size-5" />
          </button>
          <Button size="sm" variant="secondary" onClick={() => setAnchor(today)} disabled={anchor === today}>Hoje</Button>
          <button type="button" onClick={() => setAnchor(addDays(anchor, step))} className="grid size-10 place-items-center rounded-xl text-muted hover:bg-surface-2" aria-label="Próximo">
            <ChevronRight className="size-5" />
          </button>
        </div>
        <p className="text-sm font-medium first-letter:uppercase" aria-live="polite">{label}</p>
        <div className="flex w-full items-center gap-2 sm:ml-auto sm:w-auto">
          {isAdmin && (
            <label className="flex-1 sm:w-48 sm:flex-none">
              <span className="sr-only">Profissional</span>
              <select value={proFilter} onChange={(e) => setProFilter(e.target.value)} className="h-10 w-full rounded-xl border border-border bg-surface px-3 text-sm">
                <option value="">Todos os profissionais</option>
                {(pros.data ?? []).map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
              </select>
            </label>
          )}
          <Button size="sm" variant="secondary" icon={<Ban className="size-4" />} onClick={() => setBlocking(true)} disabled={columns.length === 0 && !isAdmin}>
            Bloquear horário
          </Button>
        </div>
      </div>

      {agenda.isError && <ErrorNotice message={errorMessage(agenda.error)} onRetry={() => agenda.refetch()} />}
      {(agenda.isPending || pros.isPending) && <Spinner />}

      {agenda.data && pros.data && (
        view === 'day' ? (
          <>
            <div className="hidden md:block">
              <DayTimeline
                date={anchor}
                isToday={anchor === today}
                tz={tz}
                columns={columns}
                appointments={visibleAppointments}
                blocks={agenda.data.blocks}
                onSelect={setSelected}
                onSelectBlock={setSelectedBlock}
              />
            </div>
            <div className="md:hidden">
              <AgendaList days={[anchor]} appointments={visibleAppointments} blocks={agenda.data.blocks} onSelect={setSelected} onSelectBlock={setSelectedBlock} showPro={isAdmin} />
            </div>
          </>
        ) : (
          <>
            <div className="hidden lg:block">
              <WeekGrid start={start} today={today} appointments={visibleAppointments} blocks={agenda.data.blocks} onSelect={setSelected} onSelectBlock={setSelectedBlock} showPro={isAdmin} onOpenDay={(d) => { setAnchor(d); setView('day') }} />
            </div>
            <div className="lg:hidden">
              <AgendaList days={Array.from({ length: 7 }, (_, i) => addDays(start, i))} appointments={visibleAppointments} blocks={agenda.data.blocks} onSelect={setSelected} onSelectBlock={setSelectedBlock} showPro={isAdmin} />
            </div>
          </>
        )
      )}

      {agenda.data && (
        <p className="text-xs text-subtle">
          {visibleAppointments.length} atendimento(s) · faturamento previsto {formatMoney(visibleAppointments.reduce((s, a) => s + (a.status === 'NO_SHOW' ? 0 : a.priceCents), 0))}
        </p>
      )}

      {selected && <AppointmentDialog businessId={business.id} appointment={selected} onClose={() => setSelected(null)} />}
      {selectedBlock && <BlockDialog businessId={business.id} block={selectedBlock} onClose={() => setSelectedBlock(null)} />}
      {blocking && <NewBlockDialog businessId={business.id} tz={tz} date={anchor} professionals={isAdmin ? (pros.data ?? []) : myPro ? [myPro] : []} onClose={() => setBlocking(false)} />}
    </div>
  )
}

// ----------------------------------------------------------- dia (desktop)

function DayTimeline({ date, isToday, tz, columns, appointments, blocks, onSelect, onSelectBlock }: {
  date: string; isToday: boolean; tz: string; columns: Professional[]; appointments: AgendaAppointment[]; blocks: AgendaBlock[]
  onSelect: (a: AgendaAppointment) => void; onSelectBlock: (b: AgendaBlock) => void
}) {
  const dayItems = appointments.filter((a) => localDate(a.startsAt) === date)
  const dayBlocks = blocks.filter((b) => localDate(b.startsAt) <= date && localDate(b.endsAt) >= date)
  const minutesOf = (iso: string, isEnd = false) => (localDate(iso) < date ? 0 : localDate(iso) > date || (isEnd && localMinutes(iso) === 0) ? 24 * 60 : localMinutes(iso))

  const times = [...dayItems.flatMap((a) => [minutesOf(a.startsAt), minutesOf(a.endsAt, true)])]
  const startHour = Math.min(7, ...times.map((m) => Math.floor(m / 60)))
  const endHour = Math.max(21, ...times.map((m) => Math.ceil(m / 60)))
  const hours = Array.from({ length: endHour - startHour }, (_, i) => startHour + i)
  const top = (m: number) => ((m - startHour * 60) / 60) * HOUR_PX
  const now = useNow()
  const nowParts = new Intl.DateTimeFormat('en-GB', { timeZone: tz, hour: '2-digit', minute: '2-digit', hour12: false }).format(now)
  const nowMinutes = Number(nowParts.slice(0, 2)) * 60 + Number(nowParts.slice(3, 5))

  if (columns.length === 0) {
    return <Card><EmptyState icon={<CalendarDays className="size-6" />} title="Nenhum profissional ativo" description="Cadastre profissionais para ver a agenda." /></Card>
  }

  return (
    <Card className="overflow-x-auto">
      <div className="min-w-fit" style={{ ['--cols' as string]: columns.length }}>
        <div className="sticky top-0 z-10 grid grid-cols-[4rem_repeat(var(--cols),minmax(11rem,1fr))] border-b border-border bg-surface">
          <div />
          {columns.map((p) => (
            <div key={p.id} className="border-l border-border px-3 py-3 text-sm font-semibold">{p.name}</div>
          ))}
        </div>
        <div className="relative grid grid-cols-[4rem_repeat(var(--cols),minmax(11rem,1fr))]" style={{ height: hours.length * HOUR_PX }}>
          <div className="relative">
            {hours.map((h) => (
              <span key={h} className={cn('absolute right-2 text-xs text-subtle tabular-nums', h === startHour ? 'translate-y-1' : '-translate-y-1/2')} style={{ top: top(h * 60) }}>
                {String(h).padStart(2, '0')}:00
              </span>
            ))}
          </div>
          {columns.map((p) => (
            <div key={p.id} className="relative border-l border-border">
              {hours.map((h) => <div key={h} className="absolute inset-x-0 border-t border-border/60" style={{ top: top(h * 60) }} />)}
              {dayBlocks.filter((b) => b.professional.id === p.id).map((b) => (
                <button
                  key={b.id}
                  type="button"
                  onClick={() => onSelectBlock(b)}
                  className="absolute inset-x-1 overflow-hidden rounded-lg border border-dashed border-border bg-[repeating-linear-gradient(45deg,var(--color-surface-2),var(--color-surface-2)_6px,transparent_6px,transparent_12px)] px-2 py-1 text-left text-xs text-muted"
                  style={{ top: top(minutesOf(b.startsAt)), height: Math.max(20, top(minutesOf(b.endsAt, true)) - top(minutesOf(b.startsAt))) }}
                >
                  <Ban className="mr-1 inline size-3" aria-hidden="true" />Bloqueado{b.reason ? ` · ${b.reason}` : ''}
                </button>
              ))}
              {dayItems.filter((a) => a.professional.id === p.id).map((a) => {
                const h = top(minutesOf(a.endsAt, true)) - top(minutesOf(a.startsAt))
                return (
                  <button
                    key={a.id}
                    type="button"
                    onClick={() => onSelect(a)}
                    className={cn(
                      'absolute inset-x-1 overflow-hidden rounded-lg border-l-4 px-2 py-1 text-left text-xs shadow-[var(--shadow-soft)] transition-transform hover:z-10 hover:scale-[1.02]',
                      a.status === 'COMPLETED' ? 'border-success bg-success-soft' : a.status === 'NO_SHOW' ? 'border-danger bg-danger-soft' : 'border-primary bg-primary/12',
                    )}
                    style={{ top: top(minutesOf(a.startsAt)), height: Math.max(24, h) }}
                    aria-label={`${localTime(a.startsAt)}, ${a.serviceName}, ${a.customerName ?? 'cliente'}`}
                  >
                    {h > 50 ? (
                      <>
                        <p className="font-semibold tabular-nums">{localTime(a.startsAt)} às {localTime(a.endsAt)}</p>
                        <p className="truncate">{a.serviceName}</p>
                        <p className="truncate text-muted">{a.customerName}</p>
                      </>
                    ) : (
                      // Atendimentos curtos: tudo em uma linha.
                      <p className="truncate">
                        <span className="font-semibold tabular-nums">{localTime(a.startsAt)}</span> · {a.serviceName}
                        {a.customerName && <span className="text-muted"> · {a.customerName}</span>}
                      </p>
                    )}
                  </button>
                )
              })}
            </div>
          ))}
          {isToday && nowMinutes >= startHour * 60 && nowMinutes <= endHour * 60 && (
            <div className="pointer-events-none absolute right-0 left-16 z-20 border-t-2 border-accent" style={{ top: top(nowMinutes) }} aria-hidden="true">
              <span className="absolute -top-1.5 -left-1.5 size-3 rounded-full bg-accent" />
            </div>
          )}
        </div>
      </div>
    </Card>
  )
}

// ------------------------------------------------------- semana (desktop)

function WeekGrid({ start, today, appointments, blocks, onSelect, onSelectBlock, showPro, onOpenDay }: {
  start: string; today: string; appointments: AgendaAppointment[]; blocks: AgendaBlock[]; showPro: boolean
  onSelect: (a: AgendaAppointment) => void; onSelectBlock: (b: AgendaBlock) => void; onOpenDay: (d: string) => void
}) {
  const days = Array.from({ length: 7 }, (_, i) => addDays(start, i))
  return (
    <Card className="grid grid-cols-7 divide-x divide-border overflow-hidden">
      {days.map((d) => {
        const items = appointments.filter((a) => localDate(a.startsAt) === d)
        const dayBlocks = blocks.filter((b) => localDate(b.startsAt) <= d && localDate(b.endsAt) >= d)
        return (
          <div key={d} className="flex min-h-80 flex-col">
            <button type="button" onClick={() => onOpenDay(d)} className={cn('border-b border-border px-3 py-2.5 text-left hover:bg-surface-2', d === today && 'bg-primary/8')}>
              <span className="block text-xs text-subtle uppercase">{weekdayShort(d)}</span>
              <span className={cn('font-display text-lg font-semibold', d === today && 'text-primary')}>{dayOfMonth(d)}</span>
              {items.length > 0 && <span className="ml-2 text-xs text-muted">{items.length}</span>}
            </button>
            <div className="flex flex-col gap-1.5 p-2">
              {dayBlocks.map((b) => (
                <button key={b.id} type="button" onClick={() => onSelectBlock(b)} className="rounded-lg border border-dashed border-border px-2 py-1 text-left text-[0.7rem] text-muted">
                  <Ban className="mr-1 inline size-3" aria-hidden="true" />{b.professional.name}
                </button>
              ))}
              {items.map((a) => (
                <button key={a.id} type="button" onClick={() => onSelect(a)} className="rounded-lg border-l-4 border-primary bg-primary/10 px-2 py-1.5 text-left text-xs hover:bg-primary/15">
                  <span className="font-semibold tabular-nums">{localTime(a.startsAt)}</span> {a.serviceName}
                  {showPro && <span className="block truncate text-muted">{a.professional.name}</span>}
                </button>
              ))}
            </div>
          </div>
        )
      })}
    </Card>
  )
}

// ---------------------------------------------------------- lista (celular)

function AgendaList({ days, appointments, blocks, onSelect, onSelectBlock, showPro }: {
  days: string[]; appointments: AgendaAppointment[]; blocks: AgendaBlock[]; showPro: boolean
  onSelect: (a: AgendaAppointment) => void; onSelectBlock: (b: AgendaBlock) => void
}) {
  const hasAny = days.some((d) => appointments.some((a) => localDate(a.startsAt) === d) || blocks.some((b) => localDate(b.startsAt) <= d && localDate(b.endsAt) >= d))
  if (!hasAny) {
    return <Card><EmptyState icon={<CalendarDays className="size-6" />} title="Agenda livre" description="Nenhum atendimento neste período." /></Card>
  }
  return (
    <div className="space-y-5">
      {days.map((d) => {
        const items = appointments.filter((a) => localDate(a.startsAt) === d)
        const dayBlocks = blocks.filter((b) => localDate(b.startsAt) <= d && localDate(b.endsAt) >= d)
        if (items.length === 0 && dayBlocks.length === 0 && days.length > 1) return null
        return (
          <section key={d} aria-label={formatDateLong(d)}>
            {days.length > 1 && <h3 className="mb-2 text-sm font-semibold first-letter:uppercase">{formatDateLong(d)}</h3>}
            <ul className="space-y-2">
              {dayBlocks.map((b) => (
                <li key={b.id}>
                  <button type="button" onClick={() => onSelectBlock(b)} className="flex w-full items-center gap-3 rounded-2xl border border-dashed border-border px-4 py-3 text-left text-sm text-muted">
                    <Ban className="size-4" aria-hidden="true" /> Bloqueado das {localTime(b.startsAt)} às {localTime(b.endsAt)} · {b.professional.name}
                  </button>
                </li>
              ))}
              {items.map((a) => (
                <li key={a.id}>
                  <button type="button" onClick={() => onSelect(a)} className="flex w-full items-center gap-4 rounded-2xl border border-border bg-surface px-4 py-3 text-left shadow-[var(--shadow-soft)]">
                    <div className="w-12 shrink-0 text-center">
                      <p className="font-display font-semibold tabular-nums">{localTime(a.startsAt)}</p>
                      <p className="text-xs text-subtle tabular-nums">{localTime(a.endsAt)}</p>
                    </div>
                    <div className="min-w-0 flex-1 border-l border-border pl-4">
                      <p className="truncate font-medium">{a.serviceName}</p>
                      <p className="truncate text-sm text-muted">{a.customerName}{showPro ? ` · ${a.professional.name}` : ''}</p>
                    </div>
                    <Badge tone={statusTone(a.status)}>{STATUS_LABELS[a.status]}</Badge>
                  </button>
                </li>
              ))}
            </ul>
          </section>
        )
      })}
    </div>
  )
}

// ------------------------------------------------------------- diálogos

function useAgendaRefresh(businessId: string) {
  const client = useQueryClient()
  return () => {
    client.invalidateQueries({ queryKey: ['agenda', businessId] })
    client.invalidateQueries({ queryKey: ['availability'] })
  }
}

function AppointmentDialog({ businessId, appointment: a, onClose }: { businessId: string; appointment: AgendaAppointment; onClose: () => void }) {
  const toast = useToast()
  const refresh = useAgendaRefresh(businessId)
  const now = useNow()
  const started = new Date(a.startsAt).getTime() <= now
  const active = a.status === 'CONFIRMED' || a.status === 'PENDING'
  const cancel = useMutation({
    mutationFn: () => appointmentsApi.cancel(a.id, 'Cancelado pelo estabelecimento'),
    onSuccess: () => { toast.success('Agendamento cancelado.'); refresh(); onClose() },
  })
  const outcome = useMutation({
    mutationFn: (s: 'COMPLETED' | 'NO_SHOW') => agendaApi.outcome(businessId, a.id, s),
    onSuccess: () => { toast.success('Atendimento atualizado.'); refresh(); onClose() },
  })
  const error = cancel.error ?? outcome.error

  return (
    <Dialog
      open
      onClose={onClose}
      title={a.serviceName}
      description={<span className="first-letter:uppercase">{formatDateLong(localDate(a.startsAt))}, {localTime(a.startsAt)} às {localTime(a.endsAt)}</span>}
      footer={active && (
        started ? (
          <>
            <Button variant="danger" loading={outcome.isPending && outcome.variables === 'NO_SHOW'} onClick={() => outcome.mutate('NO_SHOW')}>Não compareceu</Button>
            <Button loading={outcome.isPending && outcome.variables === 'COMPLETED'} onClick={() => outcome.mutate('COMPLETED')}>Concluir atendimento</Button>
          </>
        ) : (
          <Button variant="danger" loading={cancel.isPending} onClick={() => cancel.mutate()}>Cancelar agendamento</Button>
        )
      )}
    >
      <div className="space-y-4">
        {error && <ErrorNotice message={errorMessage(error)} />}
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
          <dt className="text-muted">Cliente</dt><dd className="font-medium">{a.customerName ?? 'Não informado'}</dd>
          <dt className="text-muted">Telefone</dt>
          <dd>{a.customerPhone ? <a href={`tel:${a.customerPhone}`} className="inline-flex items-center gap-1.5 font-medium text-primary"><Phone className="size-3.5" aria-hidden="true" />{a.customerPhone}</a> : 'Não informado'}</dd>
          <dt className="text-muted">Profissional</dt><dd>{a.professional.name}</dd>
          <dt className="text-muted">Valor</dt><dd>{formatMoney(a.priceCents)}</dd>
          <dt className="text-muted">Status</dt><dd><Badge tone={statusTone(a.status)}>{STATUS_LABELS[a.status]}</Badge></dd>
          {a.notes && (<><dt className="text-muted">Observações</dt><dd className="whitespace-pre-line">{a.notes}</dd></>)}
        </dl>
      </div>
    </Dialog>
  )
}

function BlockDialog({ businessId, block: b, onClose }: { businessId: string; block: AgendaBlock; onClose: () => void }) {
  const toast = useToast()
  const refresh = useAgendaRefresh(businessId)
  const remove = useMutation({
    mutationFn: () => agendaApi.deleteBlock(businessId, b.id),
    onSuccess: () => { toast.success('Bloqueio removido.'); refresh(); onClose() },
  })
  return (
    <Dialog open size="sm" onClose={onClose} title="Horário bloqueado"
      description={`${b.professional.name} · ${localDate(b.startsAt).split('-').reverse().join('/')} ${localTime(b.startsAt)} até ${localDate(b.endsAt).split('-').reverse().join('/')} ${localTime(b.endsAt)}`}
      footer={<><Button variant="secondary" onClick={onClose}>Fechar</Button><Button variant="danger" loading={remove.isPending} onClick={() => remove.mutate()}>Remover bloqueio</Button></>}>
      {remove.isError ? <ErrorNotice message={errorMessage(remove.error)} /> : <p className="text-sm text-muted">{b.reason ?? 'Sem motivo informado.'}</p>}
    </Dialog>
  )
}

function NewBlockDialog({ businessId, tz, date, professionals, onClose }: { businessId: string; tz: string; date: string; professionals: Professional[]; onClose: () => void }) {
  const toast = useToast()
  const refresh = useAgendaRefresh(businessId)
  const [pro, setPro] = useState(professionals[0]?.id ?? '')
  const [day, setDay] = useState(date)
  const [endDay, setEndDay] = useState(date)
  const [start, setStart] = useState('12:00')
  const [end, setEnd] = useState('13:00')
  const [reason, setReason] = useState('')
  const startsAt = `${day}T${start}:00${offsetOf(tz, day)}`
  const endsAt = `${endDay}T${end}:00${offsetOf(tz, endDay)}`
  // Datas e horas locais no mesmo formato: a comparação lexicográfica é cronológica.
  const invalid = `${endDay}T${end}` <= `${day}T${start}`
  const create = useMutation({
    mutationFn: () => agendaApi.createBlock(businessId, pro, { startsAt, endsAt, reason: reason.trim() || undefined }),
    onSuccess: () => { toast.success('Horário bloqueado.'); refresh(); onClose() },
  })
  return (
    <Dialog open onClose={onClose} title="Bloquear horário" description="Folga, compromisso ou manutenção: o período deixa de aparecer para agendamento."
      footer={<><Button variant="secondary" onClick={onClose}>Cancelar</Button><Button disabled={!pro || !!invalid} loading={create.isPending} onClick={() => create.mutate()}>Bloquear</Button></>}>
      <div className="grid gap-4 sm:grid-cols-2">
        {create.isError && <div className="sm:col-span-2"><ErrorNotice message={errorMessage(create.error)} /></div>}
        <Select label="Profissional" value={pro} onChange={(e) => setPro(e.target.value)} wrapperClassName="sm:col-span-2">
          {professionals.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
        </Select>
        <Input label="De (data)" type="date" value={day} onChange={(e) => { setDay(e.target.value); if (e.target.value > endDay) setEndDay(e.target.value) }} />
        <Input label="Hora inicial" type="time" step={300} value={start} onChange={(e) => setStart(e.target.value)} />
        <Input label="Até (data)" type="date" value={endDay} min={day} onChange={(e) => setEndDay(e.target.value)} />
        <Input label="Hora final" type="time" step={300} value={end} onChange={(e) => setEnd(e.target.value)} error={invalid ? 'O fim deve ser depois do início.' : undefined} />
        <Input label="Motivo (opcional)" maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} wrapperClassName="sm:col-span-2" />
      </div>
    </Dialog>
  )
}
