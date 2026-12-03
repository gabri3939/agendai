import { Table2 } from 'lucide-react'
import { useEffect, useId, useMemo, useRef, useState, type KeyboardEvent, type PointerEvent, type ReactNode, type RefObject } from 'react'
import { cn } from '@/lib/cn'

/**
 * Gráficos em SVG próprios (sem biblioteca), seguindo regras fixas:
 * um único eixo, linhas de 2px, barras de no máximo 24px com ponta
 * arredondada e base reta, grade em linhas finas e discretas, texto sempre nas
 * cores de texto (nunca na cor da série), dica ao passar o mouse/teclado e
 * visualização em tabela como alternativa acessível.
 */

const nf = new Intl.NumberFormat('pt-BR')

/** Teto "redondo" para o eixo (1, 2, 2.5, 5 × 10^n). */
export function niceMax(value: number): number {
  if (value <= 0) return 4
  const exp = Math.floor(Math.log10(value))
  const base = 10 ** exp
  for (const m of [1, 2, 2.5, 5, 10]) {
    if (value <= m * base) return m * base
  }
  return 10 * base
}

/**
 * Largura real do contêiner em pixels: o SVG é desenhado em escala 1:1, então
 * o texto mantém o mesmo tamanho em qualquer largura de gráfico/tela.
 */
function useWidth(ref: RefObject<HTMLElement | null>, fallback = 640): number {
  const [width, setWidth] = useState(fallback)
  useEffect(() => {
    const el = ref.current
    if (!el || typeof ResizeObserver === 'undefined') return
    const ro = new ResizeObserver(([entry]) => setWidth(Math.max(240, Math.round(entry.contentRect.width))))
    ro.observe(el)
    return () => ro.disconnect()
  }, [ref])
  return width
}

function ticks(max: number, count = 4): number[] {
  return Array.from({ length: count + 1 }, (_, i) => (max / count) * i)
}

// ------------------------------------------------------------------ cartão

export function ChartCard({
  title,
  subtitle,
  table,
  legend,
  children,
  className,
}: {
  title: string
  subtitle?: string
  table: { headers: string[]; rows: Array<Array<string | number>> }
  legend?: Array<{ label: string; color: string }>
  children: ReactNode
  className?: string
}) {
  const [asTable, setAsTable] = useState(false)
  return (
    <section className={cn('rounded-[var(--radius-card)] border border-border bg-surface p-5 shadow-[var(--shadow-soft)]', className)} aria-label={title}>
      <div className="mb-4 flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h2 className="font-semibold">{title}</h2>
          {subtitle && <p className="mt-0.5 text-sm text-muted">{subtitle}</p>}
        </div>
        <button
          type="button"
          onClick={() => setAsTable((v) => !v)}
          aria-pressed={asTable}
          className="flex shrink-0 items-center gap-1.5 rounded-lg px-2 py-1.5 text-xs font-medium text-muted hover:bg-surface-2 hover:text-fg"
        >
          <Table2 className="size-3.5" aria-hidden="true" /> {asTable ? 'Ver gráfico' : 'Ver tabela'}
        </button>
      </div>
      {legend && legend.length > 1 && !asTable && (
        <ul className="mb-3 flex flex-wrap gap-4 text-xs text-muted" aria-label="Legenda">
          {legend.map((l) => (
            <li key={l.label} className="flex items-center gap-1.5">
              <span className="h-0.5 w-4 rounded-full" style={{ background: l.color }} aria-hidden="true" />
              {l.label}
            </li>
          ))}
        </ul>
      )}
      {asTable ? <DataTable headers={table.headers} rows={table.rows} /> : children}
    </section>
  )
}

function DataTable({ headers, rows }: { headers: string[]; rows: Array<Array<string | number>> }) {
  return (
    <div className="max-h-72 overflow-auto rounded-xl border border-border">
      <table className="w-full text-sm">
        <thead className="sticky top-0 bg-surface-2 text-left text-xs text-muted">
          <tr>{headers.map((h) => <th key={h} scope="col" className="px-3 py-2 font-medium">{h}</th>)}</tr>
        </thead>
        <tbody className="divide-y divide-border tabular-nums">
          {rows.map((r, i) => (
            <tr key={i}>{r.map((c, j) => <td key={j} className={cn('px-3 py-1.5', j > 0 && 'text-right')}>{typeof c === 'number' ? nf.format(c) : c}</td>)}</tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** Dica posicionada em % da largura; clamp() a mantém dentro do gráfico. */
function Tooltip({ leftPct, children }: { leftPct: number; children: ReactNode }) {
  return (
    <div
      role="status"
      className="pointer-events-none absolute top-0 z-10 -translate-x-1/2 -translate-y-[calc(100%+8px)] rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs whitespace-nowrap shadow-[var(--shadow-lift)]"
      style={{ left: `clamp(72px, ${leftPct}%, calc(100% - 72px))` }}
    >
      {children}
    </div>
  )
}

// --------------------------------------------------------------- linhas

export interface LineSeries {
  label: string
  color: string
  values: number[]
}

/** Evolução no tempo: linhas de 2px sobre um eixo único; a primeira série ganha um véu de área. */
export function LineChart({ labels, series, height = 220, ariaLabel }: { labels: string[]; series: LineSeries[]; height?: number; ariaLabel: string }) {
  const [hover, setHover] = useState<number | null>(null)
  const ref = useRef<SVGSVGElement>(null)
  const box = useRef<HTMLDivElement>(null)
  const gradientId = useId()
  const width = useWidth(box)
  const pad = { top: 12, right: 12, bottom: 26, left: 36 }
  const innerW = width - pad.left - pad.right
  const innerH = height - pad.top - pad.bottom
  const max = niceMax(Math.max(0, ...series.flatMap((s) => s.values)))
  const n = labels.length
  const x = (i: number) => pad.left + (n <= 1 ? innerW / 2 : (innerW * i) / (n - 1))
  const y = (v: number) => pad.top + innerH - (innerH * v) / max
  const labelEvery = Math.max(1, Math.ceil(n / Math.max(2, Math.floor(innerW / 90))))

  const pick = (e: PointerEvent<SVGSVGElement>) => {
    const box = ref.current?.getBoundingClientRect()
    if (!box || n === 0) return
    const px = ((e.clientX - box.left) / box.width) * width
    const i = Math.round(((px - pad.left) / innerW) * (n - 1))
    setHover(Math.min(n - 1, Math.max(0, i)))
  }
  const onKey = (e: KeyboardEvent<SVGSVGElement>) => {
    if (e.key === 'ArrowRight') setHover((h) => Math.min(n - 1, (h ?? -1) + 1))
    if (e.key === 'ArrowLeft') setHover((h) => Math.max(0, (h ?? n) - 1))
    if (e.key === 'Escape') setHover(null)
  }

  const path = (values: number[]) => values.map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i)},${y(v)}`).join(' ')

  return (
    <div ref={box} className="relative">
      <svg
        ref={ref}
        width={width}
        height={height}
        viewBox={`0 0 ${width} ${height}`}
        className="block max-w-full touch-pan-y outline-none focus-visible:ring-2 focus-visible:ring-accent"
        role="img"
        aria-label={ariaLabel}
        tabIndex={0}
        onPointerMove={pick}
        onPointerDown={pick}
        onPointerLeave={() => setHover(null)}
        onKeyDown={onKey}
        onBlur={() => setHover(null)}
      >
        <defs>
          <linearGradient id={gradientId} x1="0" x2="0" y1="0" y2="1">
            <stop offset="0%" stopColor={series[0]?.color} stopOpacity="0.14" />
            <stop offset="100%" stopColor={series[0]?.color} stopOpacity="0.02" />
          </linearGradient>
        </defs>
        {ticks(max).map((t) => (
          <g key={t}>
            <line x1={pad.left} x2={width - pad.right} y1={y(t)} y2={y(t)} stroke={t === 0 ? 'var(--color-chart-axis)' : 'var(--color-chart-grid)'} strokeWidth="1" />
            <text x={pad.left - 8} y={y(t)} dy="0.32em" textAnchor="end" className="fill-subtle text-[11px] tabular-nums">{nf.format(t)}</text>
          </g>
        ))}
        {labels.map((l, i) => {
          const last = i === n - 1
          // Evita sobrepor o rótulo final ao último rótulo regular.
          if (!(i % labelEvery === 0 || last) || (!last && x(n - 1) - x(i) < 90)) return null
          return (
            <text key={l + i} x={x(i)} y={height - 6} textAnchor={i === 0 ? 'start' : last ? 'end' : 'middle'} className="fill-subtle text-[11px]">{l}</text>
          )
        })}
        {series[0] && n > 1 && (
          <path d={`${path(series[0].values)} L${x(n - 1)},${y(0)} L${x(0)},${y(0)} Z`} fill={`url(#${gradientId})`} />
        )}
        {series.map((s) => (
          <path key={s.label} d={path(s.values)} fill="none" stroke={s.color} strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" />
        ))}
        {hover !== null && (
          <g>
            <line x1={x(hover)} x2={x(hover)} y1={pad.top} y2={pad.top + innerH} stroke="var(--color-chart-axis)" strokeWidth="1" />
            {series.map((s) => (
              <circle key={s.label} cx={x(hover)} cy={y(s.values[hover])} r="4.5" fill={s.color} stroke="var(--color-surface)" strokeWidth="2" />
            ))}
          </g>
        )}
      </svg>
      {hover !== null && (
        <Tooltip leftPct={(x(hover) / width) * 100}>
          <p className="font-medium text-fg">{labels[hover]}</p>
          {series.map((s) => (
            <p key={s.label} className="flex items-center gap-1.5 text-muted">
              <span className="size-2 rounded-full" style={{ background: s.color }} aria-hidden="true" />
              {s.label}: <span className="font-medium text-fg tabular-nums">{nf.format(s.values[hover])}</span>
            </p>
          ))}
        </Tooltip>
      )}
    </div>
  )
}

// ---------------------------------------------------------------- colunas

/** Colunas verticais de uma série (ex.: demanda por hora). Ponta arredondada, base reta. */
export function ColumnChart({ items, color, height = 200, ariaLabel, unit }: {
  items: Array<{ label: string; value: number }>
  color: string
  height?: number
  ariaLabel: string
  unit: string
}) {
  const [hover, setHover] = useState<number | null>(null)
  const box = useRef<HTMLDivElement>(null)
  const width = useWidth(box)
  const pad = { top: 18, right: 8, bottom: 24, left: 32 }
  const innerW = width - pad.left - pad.right
  const innerH = height - pad.top - pad.bottom
  const max = niceMax(Math.max(0, ...items.map((i) => i.value)))
  const band = items.length ? innerW / items.length : innerW
  const barW = Math.min(24, band * 0.62)
  const y = (v: number) => pad.top + innerH - (innerH * v) / max
  const peak = useMemo(() => items.reduce((best, it, i) => (it.value > (items[best]?.value ?? -1) ? i : best), 0), [items])
  const labelEvery = Math.max(1, Math.ceil(items.length / Math.max(2, Math.floor(innerW / 34))))

  return (
    <div ref={box} className="relative">
      <svg width={width} height={height} viewBox={`0 0 ${width} ${height}`} className="block max-w-full" role="group" aria-label={ariaLabel}>
        {ticks(max).map((t) => (
          <g key={t}>
            <line x1={pad.left} x2={width - pad.right} y1={y(t)} y2={y(t)} stroke={t === 0 ? 'var(--color-chart-axis)' : 'var(--color-chart-grid)'} strokeWidth="1" />
            <text x={pad.left - 8} y={y(t)} dy="0.32em" textAnchor="end" className="fill-subtle text-[11px] tabular-nums">{nf.format(t)}</text>
          </g>
        ))}
        {items.map((it, i) => {
          const cx = pad.left + band * i + band / 2
          const top = y(it.value)
          const h = pad.top + innerH - top
          const r = Math.min(4, h)
          return (
            <g key={it.label}>
              {h > 0 && (
                <path
                  d={`M${cx - barW / 2},${pad.top + innerH} V${top + r} Q${cx - barW / 2},${top} ${cx - barW / 2 + r},${top} H${cx + barW / 2 - r} Q${cx + barW / 2},${top} ${cx + barW / 2},${top + r} V${pad.top + innerH} Z`}
                  fill={color}
                  opacity={hover === null || hover === i ? 1 : 0.45}
                />
              )}
              {i === peak && it.value > 0 && (
                <text x={cx} y={top - 6} textAnchor="middle" className="fill-fg text-[11px] font-medium tabular-nums">{nf.format(it.value)}</text>
              )}
              {(i % labelEvery === 0) && (
                <text x={cx} y={height - 6} textAnchor="middle" className="fill-subtle text-[11px]">{it.label}</text>
              )}
              {/* Alvo de foco/hover maior que a barra */}
              <rect
                x={pad.left + band * i}
                y={pad.top}
                width={band}
                height={innerH}
                fill="transparent"
                tabIndex={0}
                role="button"
                aria-label={`${it.label}: ${nf.format(it.value)} ${unit}`}
                className="cursor-default outline-none focus-visible:stroke-[var(--color-accent)]"
                onPointerEnter={() => setHover(i)}
                onPointerLeave={() => setHover(null)}
                onFocus={() => setHover(i)}
                onBlur={() => setHover(null)}
              />
            </g>
          )
        })}
      </svg>
      {hover !== null && (
        <Tooltip leftPct={((pad.left + band * hover + band / 2) / width) * 100}>
          <span className="font-medium text-fg">{items[hover].label}</span>: <span className="tabular-nums">{nf.format(items[hover].value)}</span> {unit}
        </Tooltip>
      )}
    </div>
  )
}

// ------------------------------------------------------- barras horizontais

/** Ranking (ex.: serviços mais procurados): nome à esquerda, valor na ponta. */
export function RankBars({ items, color, unit, formatValue }: {
  items: Array<{ label: string; value: number; detail?: string }>
  color: string
  unit: string
  formatValue?: (v: number) => string
}) {
  const max = Math.max(1, ...items.map((i) => i.value))
  return (
    <ul className="space-y-3">
      {items.map((it) => (
        <li key={it.label} title={`${it.label}: ${nf.format(it.value)} ${unit}`}>
          <div className="mb-1 flex items-baseline justify-between gap-3 text-sm">
            <span className="truncate">{it.label}</span>
            <span className="shrink-0 font-medium tabular-nums">
              {formatValue ? formatValue(it.value) : nf.format(it.value)} <span className="text-xs font-normal text-subtle">{unit}</span>
            </span>
          </div>
          <div className="h-3 rounded-full bg-surface-2" aria-hidden="true">
            <div className="h-3 rounded-full" style={{ width: `${(it.value / max) * 100}%`, background: color, minWidth: it.value > 0 ? 6 : 0 }} />
          </div>
          {it.detail && <p className="mt-0.5 text-xs text-subtle">{it.detail}</p>}
        </li>
      ))}
    </ul>
  )
}
