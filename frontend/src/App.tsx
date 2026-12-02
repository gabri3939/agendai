import { CalendarClock } from 'lucide-react'

/**
 * Etapa 1: página provisória que confirma a fundação (Vite + React + Tailwind
 * + tokens de tema). A landing page e as rotas reais chegam na Etapa 5.
 */
export default function App() {
  return (
    <main className="mx-auto flex min-h-dvh max-w-xl flex-col items-center justify-center gap-4 px-4 text-center">
      <span className="grid size-14 place-items-center rounded-2xl bg-gradient-to-br from-deep-600 to-violet-600 text-white shadow-[var(--shadow-soft)]">
        <CalendarClock aria-hidden="true" className="size-7" />
      </span>
      <h1 className="font-display text-3xl font-semibold tracking-tight">AgendAI</h1>
      <p className="text-[var(--color-muted)]">Plataforma de agendamento inteligente — em construção.</p>
    </main>
  )
}
