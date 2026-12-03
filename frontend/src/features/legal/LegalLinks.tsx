import { Link } from 'react-router-dom'
import { cn } from '@/lib/cn'
import { LEGAL_LINKS } from './legal'

/** Linha compacta com os documentos legais (área logada e telas de login). */
export function LegalLinks({ className }: { className?: string }) {
  return (
    <nav aria-label="Documentos legais" className={className}>
      <ul className="flex flex-wrap gap-x-4 gap-y-2 text-xs text-subtle">
        {LEGAL_LINKS.map((l) => (
          <li key={l.to}>
            <Link to={l.to} className={cn('rounded hover:text-fg hover:underline')}>
              {l.label}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  )
}
