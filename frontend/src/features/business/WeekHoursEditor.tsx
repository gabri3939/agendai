import { Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import type { WorkingHour } from '@/api/types'
import { Button } from '@/components/ui/Button'
import { controlClass } from '@/components/ui/Field'
import { cn } from '@/lib/cn'
import { WEEKDAYS } from '@/lib/format'

interface Range {
  start: string
  end: string
}

/** Valida a grade com as MESMAS regras do backend (o backend revalida). */
export function validateWeek(week: Range[][]): string | null {
  for (let d = 0; d < 7; d++) {
    const sorted = [...week[d]].sort((a, b) => a.start.localeCompare(b.start))
    for (let i = 0; i < sorted.length; i++) {
      const r = sorted[i]
      if (!r.start || !r.end) return `${WEEKDAYS[d]}: preencha início e fim.`
      if (r.end <= r.start) return `${WEEKDAYS[d]}: o horário final deve ser depois do inicial.`
      if (Number(r.start.slice(3, 5)) % 5 !== 0 || Number(r.end.slice(3, 5)) % 5 !== 0) return `${WEEKDAYS[d]}: use múltiplos de 5 minutos.`
      if (i > 0 && r.start < sorted[i - 1].end) return `${WEEKDAYS[d]}: há faixas sobrepostas.`
    }
  }
  return null
}

export function toWeek(hours: WorkingHour[]): Range[][] {
  const week: Range[][] = Array.from({ length: 7 }, () => [])
  for (const h of hours) week[h.dayOfWeek - 1].push({ start: h.start.slice(0, 5), end: h.end.slice(0, 5) })
  return week
}

export function fromWeek(week: Range[][]): WorkingHour[] {
  return week.flatMap((ranges, d) => ranges.map((r) => ({ dayOfWeek: d + 1, start: r.start, end: r.end })))
}

interface Props {
  initial: WorkingHour[]
  saving: boolean
  onSave: (hours: WorkingHour[]) => void
  hint?: string
}

/**
 * Editor da semana: cada dia pode estar fechado ou ter várias faixas.
 * Um intervalo (ex.: almoço) é representado por duas faixas: 9h às 12h e 13h às 18h.
 */
export function WeekHoursEditor({ initial, saving, onSave, hint }: Props) {
  const [week, setWeek] = useState<Range[][]>(() => toWeek(initial))
  const [error, setError] = useState<string | null>(null)

  const set = (d: number, ranges: Range[]) => {
    setError(null)
    setWeek((w) => w.map((x, i) => (i === d ? ranges : x)))
  }

  return (
    <div className="space-y-4">
      {hint && <p className="text-sm text-muted">{hint}</p>}
      <ul className="divide-y divide-border rounded-2xl border border-border">
        {week.map((ranges, d) => {
          const open = ranges.length > 0
          return (
            <li key={d} className="flex flex-col gap-3 px-4 py-3 sm:flex-row sm:items-start">
              <label className="flex w-36 shrink-0 cursor-pointer items-center gap-3 pt-2">
                <input
                  type="checkbox"
                  checked={open}
                  onChange={(e) => set(d, e.target.checked ? [{ start: '09:00', end: '18:00' }] : [])}
                  className="size-4 accent-[var(--color-primary)]"
                />
                <span className={cn('text-sm font-medium', !open && 'text-subtle')}>{WEEKDAYS[d]}</span>
              </label>
              <div className="flex flex-1 flex-col gap-2">
                {!open && <p className="pt-2 text-sm text-subtle">Fechado</p>}
                {ranges.map((r, i) => (
                  <div key={i} className="flex items-center gap-2">
                    <input
                      type="time"
                      step={300}
                      value={r.start}
                      aria-label={`${WEEKDAYS[d]}, faixa ${i + 1}, início`}
                      onChange={(e) => set(d, ranges.map((x, j) => (j === i ? { ...x, start: e.target.value } : x)))}
                      className={cn(controlClass, 'h-10 w-28')}
                    />
                    <span className="text-sm text-subtle" aria-hidden="true">às</span>
                    <input
                      type="time"
                      step={300}
                      value={r.end}
                      aria-label={`${WEEKDAYS[d]}, faixa ${i + 1}, fim`}
                      onChange={(e) => set(d, ranges.map((x, j) => (j === i ? { ...x, end: e.target.value } : x)))}
                      className={cn(controlClass, 'h-10 w-28')}
                    />
                    <button
                      type="button"
                      onClick={() => set(d, ranges.filter((_, j) => j !== i))}
                      className="grid size-10 place-items-center rounded-xl text-subtle hover:bg-danger-soft hover:text-danger"
                      aria-label={`Remover faixa ${i + 1} de ${WEEKDAYS[d]}`}
                    >
                      <Trash2 className="size-4" />
                    </button>
                  </div>
                ))}
                {open && ranges.length < 4 && (
                  <button
                    type="button"
                    onClick={() => set(d, [...ranges, { start: ranges[ranges.length - 1]?.end ?? '13:00', end: '18:00' }])}
                    className="flex w-fit items-center gap-1.5 rounded-lg px-1 py-1 text-sm font-medium text-primary hover:underline"
                  >
                    <Plus className="size-4" aria-hidden="true" /> Adicionar faixa (ex.: após o almoço)
                  </button>
                )}
              </div>
            </li>
          )
        })}
      </ul>
      {error && <p role="alert" className="text-sm text-danger">{error}</p>}
      <Button
        loading={saving}
        onClick={() => {
          const problem = validateWeek(week)
          if (problem) setError(problem)
          else onSave(fromWeek(week))
        }}
      >
        Salvar horários
      </Button>
    </div>
  )
}
