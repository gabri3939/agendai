import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { ArrowDownRight, ArrowUpRight, Minus } from 'lucide-react'
import { useState } from 'react'
import { errorMessage } from '@/api/client'
import { dashboardApi } from '@/api/endpoints'
import type { Dashboard } from '@/api/types'
import { Card, EmptyState, ErrorNotice, Skeleton } from '@/components/ui/Card'
import { Segmented } from '@/components/ui/Segmented'
import { ChartCard, ColumnChart, LineChart, RankBars } from '@/components/charts/charts'
import { cn } from '@/lib/cn'
import { addDays, formatDateShort, formatMoney, todayIn, WEEKDAYS } from '@/lib/format'
import { useBusinessContext } from './BusinessPages'

type Range = '7' | '30' | '90' | 'month'

const COLOR_1 = 'var(--color-chart-1)'
const COLOR_2 = 'var(--color-chart-2)'
const pct = (v: number) => `${(v * 100).toLocaleString('pt-BR', { maximumFractionDigits: 1 })}%`
const nf = new Intl.NumberFormat('pt-BR')

function rangeDates(range: Range, today: string): { from: string; to: string } {
  if (range === 'month') return { from: `${today.slice(0, 8)}01`, to: today }
  return { from: addDays(today, -(Number(range) - 1)), to: today }
}

export function DashboardPage() {
  const { business, isAdmin } = useBusinessContext()
  const today = todayIn(business.timezone)
  const [range, setRange] = useState<Range>('30')
  const { from, to } = rangeDates(range, today)
  const dashboard = useQuery({
    queryKey: ['dashboard', business.id, from, to],
    queryFn: () => dashboardApi.get(business.id, from, to),
    placeholderData: keepPreviousData,
    enabled: isAdmin,
  })

  if (!isAdmin) {
    return <Card><EmptyState title="Acesso restrito" description="Os indicadores do negócio são exclusivos para administradores." /></Card>
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Segmented
          label="Período"
          value={range}
          onChange={setRange}
          options={[
            { value: '7', label: '7 dias' },
            { value: '30', label: '30 dias' },
            { value: '90', label: '90 dias' },
            { value: 'month', label: 'Este mês' },
          ]}
        />
        <p className="text-sm text-muted">
          {formatDateShort(from)} a {formatDateShort(to)}, comparado ao período anterior de mesmo tamanho
        </p>
      </div>

      {dashboard.isError && <ErrorNotice message={errorMessage(dashboard.error)} onRetry={() => dashboard.refetch()} />}
      {dashboard.isPending && (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
          {Array.from({ length: 5 }).map((_, i) => <Skeleton key={i} className="h-28" />)}
        </div>
      )}
      {dashboard.data && <DashboardView data={dashboard.data} />}
    </div>
  )
}

function DashboardView({ data: d }: { data: Dashboard }) {
  const s = d.summary
  const p = d.previous
  return (
    <div className={cn('space-y-5 transition-opacity')}>
      <div className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-5">
        <StatTile label="Agendamentos" value={nf.format(s.total)} current={s.total} previous={p.total} upIsGood hasBase={!p.insufficientData} />
        <StatTile label="Confirmados e concluídos" value={nf.format(s.active + s.completed)} current={s.active + s.completed} previous={p.active + p.completed} upIsGood hasBase={!p.insufficientData} />
        <StatTile label="Cancelamentos" value={nf.format(s.cancelled)} current={s.cancelled} previous={p.cancelled} upIsGood={false} hasBase={!p.insufficientData} hint={s.total ? `${pct(s.cancellationRate)} do total` : undefined} />
        <StatTile label="Faturamento estimado" value={formatMoney(s.revenueCents)} current={s.revenueCents} previous={p.revenueCents} upIsGood hasBase={!p.insufficientData} />
        <OccupancyTile occupancy={d.occupancy} />
      </div>

      {s.insufficientData && (
        <p className="rounded-xl border border-border bg-surface-2 px-4 py-3 text-sm text-muted">
          Ainda não há agendamentos neste período. Os gráficos serão preenchidos conforme as reservas acontecerem.
        </p>
      )}

      <ChartCard
        title="Evolução diária"
        subtitle="Agendamentos ativos e cancelamentos por dia"
        legend={[{ label: 'Agendamentos', color: COLOR_1 }, { label: 'Cancelamentos', color: COLOR_2 }]}
        table={{
          headers: ['Dia', 'Agendamentos', 'Cancelamentos', 'Faturamento'],
          rows: d.daily.map((x) => [formatDateShort(x.date), x.bookings, x.cancelled, formatMoney(x.revenueCents)]),
        }}
      >
        <LineChart
          ariaLabel={`Evolução diária de ${formatDateShort(d.from)} a ${formatDateShort(d.to)}. Use as setas para percorrer os dias.`}
          labels={d.daily.map((x) => formatDateShort(x.date))}
          series={[
            { label: 'Agendamentos', color: COLOR_1, values: d.daily.map((x) => x.bookings) },
            { label: 'Cancelamentos', color: COLOR_2, values: d.daily.map((x) => x.cancelled) },
          ]}
        />
      </ChartCard>

      <div className="grid gap-5 lg:grid-cols-2">
        <ChartCard
          title="Serviços mais procurados"
          subtitle="Agendamentos não cancelados no período"
          table={{ headers: ['Serviço', 'Agendamentos', 'Faturamento'], rows: d.topServices.map((x) => [x.service, x.bookings, formatMoney(x.revenueCents)]) }}
        >
          {d.topServices.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted">Nenhum serviço cadastrado.</p>
          ) : (
            <RankBars
              color={COLOR_1}
              unit="agend."
              items={d.topServices.map((x) => ({ label: x.service, value: x.bookings, detail: `${formatMoney(x.revenueCents)} estimados` }))}
            />
          )}
        </ChartCard>

        <ChartCard
          title="Horários de maior demanda"
          subtitle={`Agendamentos por hora de início (${d.timezone.replace('America/', '').replace('_', ' ')})`}
          table={{ headers: ['Hora', 'Agendamentos'], rows: d.byHour.map((x) => [`${String(x.key).padStart(2, '0')}:00`, x.bookings]) }}
        >
          {d.byHour.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted">Sem agendamentos no período.</p>
          ) : (
            <ColumnChart
              ariaLabel="Agendamentos por hora do dia"
              unit="agendamentos"
              color={COLOR_1}
              items={d.byHour.map((x) => ({ label: `${String(x.key).padStart(2, '0')}h`, value: x.bookings }))}
            />
          )}
        </ChartCard>
      </div>

      <ChartCard
        title="Dias da semana"
        subtitle="Distribuição dos agendamentos não cancelados"
        table={{ headers: ['Dia', 'Agendamentos'], rows: d.byWeekday.map((x) => [WEEKDAYS[x.key - 1], x.bookings]) }}
      >
        <ColumnChart
          ariaLabel="Agendamentos por dia da semana"
          unit="agendamentos"
          color={COLOR_1}
          height={170}
          items={d.byWeekday.map((x) => ({ label: WEEKDAYS[x.key - 1].slice(0, 3), value: x.bookings }))}
        />
      </ChartCard>
    </div>
  )
}

/** Indicador com variação vs. período anterior: seta + texto (nunca só cor). */
function StatTile({ label, value, current, previous, upIsGood, hasBase, hint }: {
  label: string; value: string; current: number; previous: number; upIsGood: boolean; hasBase: boolean; hint?: string
}) {
  const change = previous > 0 ? (current - previous) / previous : null
  const direction = change === null || change === 0 ? 0 : change > 0 ? 1 : -1
  const good = direction === 0 ? null : (direction > 0) === upIsGood
  const Icon = direction > 0 ? ArrowUpRight : direction < 0 ? ArrowDownRight : Minus
  return (
    <div className="rounded-[var(--radius-card)] border border-border bg-surface p-4 shadow-[var(--shadow-soft)]">
      <p className="text-sm text-muted">{label}</p>
      <p className="mt-1.5 text-xl font-semibold tracking-tight sm:text-2xl">{value}</p>
      <p className={cn('mt-1.5 flex items-center gap-1 text-xs', good === null ? 'text-subtle' : good ? 'text-success' : 'text-danger')}>
        {hasBase && change !== null ? (
          <>
            <Icon className="size-3.5" aria-hidden="true" />
            <span>
              {direction > 0 ? '+' : ''}{pct(change)} <span className="text-subtle">vs. anterior</span>
            </span>
          </>
        ) : (
          <span className="text-subtle">{hint ?? 'Sem base de comparação'}</span>
        )}
      </p>
      {hint && hasBase && change !== null && <p className="mt-0.5 text-xs text-subtle">{hint}</p>}
    </div>
  )
}

function OccupancyTile({ occupancy: o }: { occupancy: Dashboard['occupancy'] }) {
  return (
    <div className="col-span-2 rounded-[var(--radius-card)] border border-border bg-surface p-4 shadow-[var(--shadow-soft)] lg:col-span-1">
      <p className="text-sm text-muted">Taxa de ocupação</p>
      <p className="mt-1.5 text-2xl font-semibold tracking-tight">{o.insufficientData ? 'Sem dados' : pct(o.rate)}</p>
      <div
        className="mt-2.5 h-2 rounded-full bg-[color-mix(in_oklab,var(--color-chart-1)_18%,transparent)]"
        role="meter"
        aria-label="Taxa de ocupação"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(o.rate * 100)}
      >
        <div className="h-2 rounded-full" style={{ width: `${Math.min(100, o.rate * 100)}%`, background: 'var(--color-chart-1)' }} />
      </div>
      <p className="mt-1.5 text-xs text-subtle">
        {o.insufficientData ? 'Cadastre o expediente da equipe' : `${nf.format(Math.round(o.bookedMinutes / 60))} h de ${nf.format(Math.round(o.availableMinutes / 60))} h disponíveis`}
      </p>
    </div>
  )
}
