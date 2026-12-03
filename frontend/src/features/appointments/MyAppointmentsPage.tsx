import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { CalendarDays, CalendarX, Clock, RefreshCw, Store } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ApiError, errorMessage } from '@/api/client'
import { appointmentsApi, meApi, publicApi } from '@/api/endpoints'
import type { AppointmentView } from '@/api/types'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Badge, Card, EmptyState, ErrorNotice, PageHeader, Skeleton, Spinner, statusTone } from '@/components/ui/Card'
import { Dialog } from '@/components/ui/Dialog'
import { Textarea } from '@/components/ui/Field'
import { Segmented } from '@/components/ui/Segmented'
import { useToast } from '@/components/ui/Toast'
import { DateStrip } from '@/features/explore/DateStrip'
import { SlotGrid } from '@/features/explore/SlotGrid'
import { addDays, capitalize, formatDateLong, formatMoney, localDate, localTime, STATUS_LABELS, todayIn } from '@/lib/format'

export function MyAppointmentsPage() {
  const [scope, setScope] = useState<'upcoming' | 'past'>('upcoming')
  const [page, setPage] = useState(0)
  const [cancelling, setCancelling] = useState<AppointmentView | null>(null)
  const [rescheduling, setRescheduling] = useState<AppointmentView | null>(null)

  const list = useQuery({
    queryKey: ['my-appointments', scope, page],
    queryFn: () => meApi.appointments(scope, page),
    placeholderData: keepPreviousData,
  })

  return (
    <>
      <PageHeader
        title="Meus agendamentos"
        description="Acompanhe, cancele ou remarque seus horários."
        action={<ButtonLink to="/explorar" icon={<CalendarDays className="size-4" />}>Novo agendamento</ButtonLink>}
      />
      <Segmented
        label="Período"
        value={scope}
        onChange={(v) => { setScope(v); setPage(0) }}
        options={[{ value: 'upcoming', label: 'Próximos' }, { value: 'past', label: 'Anteriores' }]}
        className="mb-6 w-full sm:w-auto"
      />

      {list.isPending && (
        <div className="grid gap-3">
          {[0, 1, 2].map((i) => <Skeleton key={i} className="h-28" />)}
        </div>
      )}
      {list.isError && <ErrorNotice message={errorMessage(list.error)} onRetry={() => list.refetch()} />}
      {list.data && list.data.items.length === 0 && (
        <Card>
          <EmptyState
            icon={<CalendarDays className="size-6" />}
            title={scope === 'upcoming' ? 'Nenhum agendamento futuro' : 'Nenhum agendamento anterior'}
            description="Encontre um estabelecimento e reserve em poucos toques."
            action={<ButtonLink to="/explorar" variant="secondary">Explorar negócios</ButtonLink>}
          />
        </Card>
      )}
      {list.data && list.data.items.length > 0 && (
        <ul className="grid gap-3 lg:grid-cols-2">
          {list.data.items.map((a) => (
            <li key={a.id}>
              <AppointmentCard appointment={a} onCancel={() => setCancelling(a)} onReschedule={() => setRescheduling(a)} />
            </li>
          ))}
        </ul>
      )}
      {list.data && list.data.totalPages > 1 && (
        <div className="mt-6 flex justify-center gap-3">
          <Button variant="secondary" size="sm" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>Anterior</Button>
          <Button variant="secondary" size="sm" disabled={page + 1 >= list.data.totalPages} onClick={() => setPage((p) => p + 1)}>Próxima</Button>
        </div>
      )}

      {cancelling && <CancelDialog appointment={cancelling} onClose={() => setCancelling(null)} />}
      {rescheduling && <RescheduleDialog appointment={rescheduling} onClose={() => setRescheduling(null)} />}
    </>
  )
}

function AppointmentCard({ appointment: a, onCancel, onReschedule }: { appointment: AppointmentView; onCancel: () => void; onReschedule: () => void }) {
  return (
    <Card className="flex h-full flex-col p-5">
      <div className="flex items-start gap-4">
        <div className="flex w-14 shrink-0 flex-col items-center rounded-2xl bg-primary/10 py-2 text-primary">
          <span className="text-[0.65rem] font-semibold uppercase">{new Intl.DateTimeFormat('pt-BR', { month: 'short', timeZone: 'UTC' }).format(new Date(`${localDate(a.startsAt)}T12:00:00Z`)).replace('.', '')}</span>
          <span className="font-display text-xl font-semibold">{localDate(a.startsAt).slice(8, 10)}</span>
        </div>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-2">
            <p className="font-semibold">{a.service.name}</p>
            <Badge tone={statusTone(a.status)}>{STATUS_LABELS[a.status]}</Badge>
          </div>
          <p className="mt-1 flex items-start gap-1.5 text-sm text-muted">
            <Clock className="mt-0.5 size-3.5 shrink-0" aria-hidden="true" />
            <span className="min-w-0">
              {capitalize(formatDateLong(localDate(a.startsAt)))}, {localTime(a.startsAt)} às {localTime(a.endsAt)}
            </span>
          </p>
          <p className="mt-0.5 flex items-start gap-1.5 text-sm text-muted">
            <Store className="mt-0.5 size-3.5 shrink-0" aria-hidden="true" />
            <span className="min-w-0">
              <Link to={`/n/${a.business.slug}`} className="hover:text-fg hover:underline">{a.business.name}</Link> · {a.professional.name}
            </span>
          </p>
        </div>
        <span className="shrink-0 text-sm font-semibold tabular-nums">{formatMoney(a.priceCents)}</span>
      </div>
      {(a.status === 'CONFIRMED' || a.status === 'PENDING') && (
        <div className="mt-4 flex flex-wrap items-center gap-2 border-t border-border pt-4">
          {a.cancellable ? (
            <>
              <Button size="sm" variant="secondary" onClick={onReschedule} icon={<RefreshCw className="size-4" />}>Remarcar</Button>
              <Button size="sm" variant="danger" onClick={onCancel} icon={<CalendarX className="size-4" />}>Cancelar</Button>
              <span className="text-xs text-subtle sm:ml-auto">
                Até {localTime(a.cancelDeadline)} de {localDate(a.cancelDeadline).split('-').reverse().join('/')}
              </span>
            </>
          ) : (
            <p className="text-xs text-subtle">O prazo para alterar online terminou. Fale com o estabelecimento.</p>
          )}
        </div>
      )}
    </Card>
  )
}

function CancelDialog({ appointment: a, onClose }: { appointment: AppointmentView; onClose: () => void }) {
  const [reason, setReason] = useState('')
  const client = useQueryClient()
  const toast = useToast()
  const cancel = useMutation({
    mutationFn: () => appointmentsApi.cancel(a.id, reason.trim() || undefined),
    onSuccess: () => {
      toast.success('Agendamento cancelado.')
      client.invalidateQueries({ queryKey: ['my-appointments'] })
      client.invalidateQueries({ queryKey: ['availability'] })
      onClose()
    },
  })
  return (
    <Dialog
      open
      onClose={onClose}
      title="Cancelar agendamento?"
      description={`${a.service.name} em ${localDate(a.startsAt).split('-').reverse().join('/')} às ${localTime(a.startsAt)}`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>Manter</Button>
          <Button variant="danger" loading={cancel.isPending} onClick={() => cancel.mutate()}>Cancelar agendamento</Button>
        </>
      }
    >
      <div className="space-y-4">
        {cancel.isError && <ErrorNotice message={errorMessage(cancel.error)} />}
        <Textarea label="Motivo (opcional)" maxLength={300} rows={3} value={reason} onChange={(e) => setReason(e.target.value)} />
      </div>
    </Dialog>
  )
}

function RescheduleDialog({ appointment: a, onClose }: { appointment: AppointmentView; onClose: () => void }) {
  const today = todayIn(a.business.timezone)
  const [date, setDate] = useState(localDate(a.startsAt) < today ? today : localDate(a.startsAt))
  const [stripStart, setStripStart] = useState(today)
  const [selected, setSelected] = useState<string | null>(null)
  const client = useQueryClient()
  const toast = useToast()

  const slots = useQuery({
    queryKey: ['availability', a.business.slug, a.service.id, a.professional.id, date],
    queryFn: () => publicApi.availability(a.business.slug, a.service.id, date, a.professional.id),
  })
  const reschedule = useMutation({
    mutationFn: () => appointmentsApi.reschedule(a.id, selected!),
    onSuccess: () => {
      toast.success('Agendamento remarcado.')
      client.invalidateQueries({ queryKey: ['my-appointments'] })
      client.invalidateQueries({ queryKey: ['availability'] })
      onClose()
    },
    onError: () => client.invalidateQueries({ queryKey: ['availability', a.business.slug] }),
  })

  return (
    <Dialog
      open
      onClose={onClose}
      size="lg"
      title="Remarcar"
      description={`${a.service.name} com ${a.professional.name}`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>Voltar</Button>
          <Button disabled={!selected} loading={reschedule.isPending} onClick={() => reschedule.mutate()}>
            Confirmar {selected ? localTime(selected) : ''}
          </Button>
        </>
      }
    >
      <div className="space-y-5">
        <DateStrip start={stripStart} value={date} canGoBack={stripStart > today} onShift={(d) => setStripStart((s) => (addDays(s, d) < today ? today : addDays(s, d)))} onChange={(d) => { setDate(d); setSelected(null) }} />
        <p className="text-sm text-muted first-letter:uppercase">{formatDateLong(date)}</p>
        {reschedule.isError && (
          <ErrorNotice message={reschedule.error instanceof ApiError && reschedule.error.code === 'SLOT_UNAVAILABLE' ? 'Este horário acabou de ser ocupado. Escolha outro.' : errorMessage(reschedule.error)} />
        )}
        {slots.isPending && <Spinner className="py-6" />}
        {slots.data && slots.data.slots.length === 0 && <p className="py-6 text-center text-sm text-muted">Nenhum horário livre nesta data.</p>}
        {slots.data && slots.data.slots.length > 0 && <SlotGrid slots={slots.data.slots} selected={selected} onSelect={(s) => setSelected(s.startsAt)} />}
      </div>
    </Dialog>
  )
}
