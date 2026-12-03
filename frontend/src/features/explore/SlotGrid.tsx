import type { Slot } from '@/api/types'
import { cn } from '@/lib/cn'
import { localTime } from '@/lib/format'

interface SlotGridProps {
  slots: Slot[]
  selected: string | null
  onSelect: (slot: Slot) => void
}

/** Grade de horários, agrupada por período do dia. */
export function SlotGrid({ slots, selected, onSelect }: SlotGridProps) {
  const groups = [
    { label: 'Manhã', items: slots.filter((s) => Number(localTime(s.startsAt).slice(0, 2)) < 12) },
    { label: 'Tarde', items: slots.filter((s) => { const h = Number(localTime(s.startsAt).slice(0, 2)); return h >= 12 && h < 18 }) },
    { label: 'Noite', items: slots.filter((s) => Number(localTime(s.startsAt).slice(0, 2)) >= 18) },
  ].filter((g) => g.items.length > 0)

  return (
    <div className="space-y-5">
      {groups.map((g) => (
        <fieldset key={g.label}>
          <legend className="mb-2 text-xs font-semibold tracking-wide text-subtle uppercase">{g.label}</legend>
          <div className="grid grid-cols-4 gap-2 sm:grid-cols-5 lg:grid-cols-6">
            {g.items.map((s) => {
              const time = localTime(s.startsAt)
              const active = selected === s.startsAt
              return (
                <button
                  key={s.startsAt}
                  type="button"
                  aria-pressed={active}
                  aria-label={`${time}, ${s.professionals.length} ${s.professionals.length === 1 ? 'profissional' : 'profissionais'}`}
                  onClick={() => onSelect(s)}
                  className={cn(
                    'h-11 rounded-xl border text-sm font-medium tabular-nums transition-colors',
                    active ? 'border-primary bg-primary text-primary-fg shadow-[var(--shadow-soft)]' : 'border-border bg-surface hover:border-primary hover:text-primary',
                  )}
                >
                  {time}
                </button>
              )
            })}
          </div>
        </fieldset>
      ))}
    </div>
  )
}
