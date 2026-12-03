import { ChevronLeft, ChevronRight } from 'lucide-react'
import { addDays, dayOfMonth, formatDateShort, weekdayShort } from '@/lib/format'
import { cn } from '@/lib/cn'

interface DateStripProps {
  start: string
  value: string | null
  onChange: (date: string) => void
  onShift: (days: number) => void
  canGoBack: boolean
  days?: number
}

/** Faixa de datas rolável, pensada para toque (botões de 56px de largura). */
export function DateStrip({ start, value, onChange, onShift, canGoBack, days = 14 }: DateStripProps) {
  const dates = Array.from({ length: days }, (_, i) => addDays(start, i))
  return (
    <div className="flex min-w-0 items-center gap-1">
      <button
        type="button"
        onClick={() => onShift(-7)}
        disabled={!canGoBack}
        className="hidden size-10 shrink-0 place-items-center rounded-xl text-muted hover:bg-surface-2 disabled:opacity-30 sm:grid"
        aria-label="Semana anterior"
      >
        <ChevronLeft className="size-5" />
      </button>
      <div role="listbox" aria-label="Escolha a data" className="scroll-strip flex min-w-0 flex-1 gap-2 overflow-x-auto py-1">
        {dates.map((d) => {
          const selected = d === value
          return (
            <button
              key={d}
              type="button"
              role="option"
              aria-selected={selected}
              aria-label={formatDateShort(d)}
              onClick={() => onChange(d)}
              className={cn(
                'flex w-14 shrink-0 flex-col items-center rounded-2xl border py-2.5 transition-colors',
                selected ? 'border-primary bg-primary text-primary-fg' : 'border-border bg-surface hover:border-primary/50',
              )}
            >
              <span className={cn('text-[0.7rem] uppercase', selected ? 'text-primary-fg/80' : 'text-subtle')}>{weekdayShort(d)}</span>
              <span className="font-display text-lg font-semibold">{dayOfMonth(d)}</span>
            </button>
          )
        })}
      </div>
      <button
        type="button"
        onClick={() => onShift(7)}
        className="hidden size-10 shrink-0 place-items-center rounded-xl text-muted hover:bg-surface-2 sm:grid"
        aria-label="Próxima semana"
      >
        <ChevronRight className="size-5" />
      </button>
    </div>
  )
}
