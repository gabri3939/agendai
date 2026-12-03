import { CalendarClock } from 'lucide-react'
import { Link } from 'react-router-dom'
import { cn } from '@/lib/cn'

export function LogoMark({ className }: { className?: string }) {
  return (
    <span
      className={cn(
        'grid size-9 shrink-0 place-items-center rounded-xl bg-gradient-to-br from-deep-600 via-deep-500 to-violet-600 text-white shadow-[var(--shadow-soft)]',
        className,
      )}
      aria-hidden="true"
    >
      <CalendarClock className="size-[1.15rem]" />
    </span>
  )
}

export function Logo({ to = '/', className }: { to?: string; className?: string }) {
  return (
    <Link to={to} className={cn('flex items-center gap-2.5 rounded-xl', className)} aria-label="AgendAI — página inicial">
      <LogoMark />
      <span className="font-display text-lg font-semibold tracking-tight">
        Agend<span className="bg-gradient-to-r from-deep-500 to-violet-500 bg-clip-text text-transparent">AI</span>
      </span>
    </Link>
  )
}
