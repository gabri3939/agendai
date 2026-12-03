import { CalendarClock } from 'lucide-react'
import { useEffect, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { cn } from '@/lib/cn'
import { LEGAL_UPDATED } from './legal'

export interface LegalSection {
  id: string
  title: string
  content: ReactNode
}

/**
 * Página de documento: título, data de atualização, sumário com âncoras e
 * seções numeradas. Sumário em lista no celular e fixo ao lado no desktop.
 */
export function LegalDocument({ title, intro, sections, updated = true }: {
  title: string
  intro: ReactNode
  sections: LegalSection[]
  updated?: boolean
}) {
  useEffect(() => {
    document.title = `${title} | AgendAI`
    return () => {
      document.title = 'AgendAI | Agendamento inteligente'
    }
  }, [title])

  return (
    <div className="mx-auto max-w-6xl px-4 py-10 sm:px-6 sm:py-14">
      <nav aria-label="Trilha de navegação" className="text-sm text-subtle">
        <ol className="flex flex-wrap items-center gap-1.5">
          <li><Link to="/" className="hover:text-fg hover:underline">Início</Link></li>
          <li aria-hidden="true">/</li>
          <li aria-current="page" className="text-muted">{title}</li>
        </ol>
      </nav>
      <header className="mt-4 max-w-3xl">
        <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">{title}</h1>
        {updated && (
          <p className="mt-3 inline-flex items-center gap-2 text-sm text-subtle">
            <CalendarClock className="size-4" aria-hidden="true" />
            Última atualização: {LEGAL_UPDATED}
          </p>
        )}
        <div className="mt-5 space-y-3 text-base leading-relaxed text-muted">{intro}</div>
      </header>

      <div className="mt-10 grid gap-10 lg:grid-cols-[15rem_minmax(0,1fr)]">
        <nav aria-label="Nesta página" className="lg:sticky lg:top-24 lg:self-start">
          <p className="text-xs font-semibold tracking-wide text-subtle uppercase">Nesta página</p>
          <ol className="mt-3 space-y-1.5 border-l border-border text-sm">
            {sections.map((s, i) => (
              <li key={s.id}>
                <a href={`#${s.id}`} className="-ml-px block border-l border-transparent py-0.5 pl-3 text-muted hover:border-primary hover:text-fg">
                  {i + 1}. {s.title}
                </a>
              </li>
            ))}
          </ol>
        </nav>

        <div className="min-w-0 max-w-3xl space-y-10">
          {sections.map((s, i) => (
            <section key={s.id} id={s.id} aria-labelledby={`${s.id}-titulo`} className="scroll-mt-24">
              <h2 id={`${s.id}-titulo`} className="text-xl font-semibold">
                <span className="mr-2 text-subtle">{i + 1}.</span>
                {s.title}
              </h2>
              <div className="legal-prose mt-3">{s.content}</div>
            </section>
          ))}
        </div>
      </div>
    </div>
  )
}

/** Tabela acessível que vira lista de cartões no celular (sem rolagem lateral). */
export function LegalTable({ caption, columns, rows, className }: {
  caption: string
  columns: string[]
  rows: ReactNode[][]
  className?: string
}) {
  return (
    <div className={cn('my-4', className)}>
      <table className="legal-table w-full text-left text-sm">
        <caption className="sr-only">{caption}</caption>
        <thead>
          <tr>
            {columns.map((c) => (
              <th key={c} scope="col">{c}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row, r) => (
            <tr key={r}>
              {row.map((cell, c) => (
                <td key={c} data-label={columns[c]}>{cell}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
