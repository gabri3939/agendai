import { CalendarCheck, ShieldCheck, Sparkles } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { Logo } from '@/components/layout/Logo'
import { LegalLinks } from '@/features/legal/LegalLinks'
import { ThemeToggle } from '@/lib/theme'

/** Tela de autenticação: formulário à esquerda; painel de marca no desktop. */
export function AuthLayout({ title, subtitle, children }: { title: string; subtitle?: ReactNode; children: ReactNode }) {
  return (
    <div className="grid min-h-dvh lg:grid-cols-2">
      <a href="#conteudo" className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded-lg focus:bg-surface focus:px-3 focus:py-2">
        Pular para o conteúdo
      </a>
      <div className="flex flex-col px-4 py-6 sm:px-10">
        <header className="flex items-center justify-between">
          <Logo />
          <ThemeToggle />
        </header>
        <main id="conteudo" className="mx-auto flex w-full max-w-sm flex-1 flex-col justify-center py-10">
          <h1 className="text-2xl font-semibold sm:text-3xl">{title}</h1>
          {subtitle && <p className="mt-2 text-sm text-muted">{subtitle}</p>}
          <div className="mt-8">{children}</div>
        </main>
        <LegalLinks className="mx-auto w-full max-w-sm" />
      </div>
      <aside className="grid-glow relative hidden overflow-hidden border-l border-border lg:flex lg:items-center lg:justify-center">
        <div className="max-w-sm space-y-4 px-8">
          {[
            { icon: CalendarCheck, title: 'Agendamentos sem conflito', text: 'Cada reserva é validada no servidor, em tempo real.' },
            { icon: Sparkles, title: 'Assistente inteligente', text: 'Agende conversando, com horários reais do sistema.' },
            { icon: ShieldCheck, title: 'Privacidade', text: 'Sessão protegida e dados isolados por negócio.' },
          ].map((f) => (
            <div key={f.title} className="flex animate-rise gap-4 rounded-2xl border border-border bg-surface/90 p-5 shadow-[var(--shadow-soft)] backdrop-blur">
              <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent-soft text-accent">
                <f.icon className="size-5" aria-hidden="true" />
              </span>
              <div>
                <p className="font-semibold">{f.title}</p>
                <p className="mt-1 text-sm text-muted">{f.text}</p>
              </div>
            </div>
          ))}
        </div>
      </aside>
    </div>
  )
}

/**
 * Token lido do fragmento, guardado só na memória desta página (some ao
 * recarregar). Necessário porque o React pode montar o componente de novo
 * durante o carregamento, e a segunda montagem já não encontra o fragmento.
 */
let hashToken: { path: string; token: string } | null = null

/**
 * Lê o token do fragmento da URL (#token=...) UMA vez e o remove da barra de
 * endereço, para que não fique no histórico nem seja copiado por engano.
 */
export function useHashToken(): string | null {
  const [token] = useState(() => {
    const match = window.location.hash.match(/token=([A-Za-z0-9_-]{43})/)
    if (match) {
      hashToken = { path: window.location.pathname, token: match[1] }
      window.history.replaceState(null, '', window.location.pathname + window.location.search)
      return match[1]
    }
    return hashToken?.path === window.location.pathname ? hashToken.token : null
  })
  return token
}

export function Notice({ tone, children }: { tone: 'success' | 'danger' | 'info'; children: ReactNode }) {
  const styles = {
    success: 'border-success/30 bg-success-soft text-success',
    danger: 'border-danger/30 bg-danger-soft text-danger',
    info: 'border-border bg-surface-2 text-muted',
  }[tone]
  return (
    <div role={tone === 'danger' ? 'alert' : 'status'} className={`rounded-xl border px-4 py-3 text-sm ${styles}`}>
      {children}
    </div>
  )
}
