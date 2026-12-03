import { CalendarDays, LogOut, Plus, Search, Store, UserRound } from 'lucide-react'
import type { ComponentType } from 'react'
import { NavLink, Outlet } from 'react-router-dom'
import { useLogout, useMe } from '@/features/auth/session'
import { LegalLinks } from '@/features/legal/LegalLinks'
import { cn } from '@/lib/cn'
import { ThemeToggle } from '@/lib/theme'
import { Logo } from './Logo'

interface Item {
  to: string
  label: string
  icon: ComponentType<{ className?: string }>
}

const MAIN: Item[] = [
  { to: '/app/agendamentos', label: 'Agendamentos', icon: CalendarDays },
  { to: '/explorar', label: 'Agendar', icon: Search },
  { to: '/app/negocios', label: 'Negócios', icon: Store },
  { to: '/app/perfil', label: 'Perfil', icon: UserRound },
]

/**
 * Área logada. Desktop: barra lateral. Celular: barra superior enxuta +
 * navegação inferior com 4 destinos (alvos de toque grandes, polegar).
 */
export function AppLayout() {
  const { data: me } = useMe()
  const logout = useLogout()

  return (
    <div className="app-shell min-h-dvh lg:grid lg:grid-cols-[16.5rem_minmax(0,1fr)]">
      <a href="#conteudo" className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded-lg focus:bg-surface focus:px-3 focus:py-2">
        Pular para o conteúdo
      </a>

      {/* Barra lateral (desktop) */}
      <aside className="sticky top-0 hidden h-dvh flex-col border-r border-border bg-surface/70 px-4 py-5 lg:flex">
        <Logo to="/" className="px-2" />
        <nav aria-label="Área do usuário" className="mt-8 flex flex-col gap-1">
          {MAIN.map((item) => (
            <SideLink key={item.to} item={item} />
          ))}
        </nav>

        {me && me.memberships.length > 0 && (
          <div className="mt-8">
            <p className="px-3 text-xs font-semibold tracking-wide text-subtle uppercase">Meus negócios</p>
            <ul className="mt-2 flex flex-col gap-0.5">
              {me.memberships.map((m) => (
                <li key={m.businessId}>
                  <NavLink
                    to={`/app/negocios/${m.businessId}`}
                    className={({ isActive }) =>
                      cn(
                        'flex items-center gap-2 truncate rounded-lg px-3 py-2 text-sm',
                        isActive ? 'bg-surface-2 text-fg' : 'text-muted hover:bg-surface-2 hover:text-fg',
                      )
                    }
                  >
                    <span className="size-1.5 shrink-0 rounded-full bg-gradient-to-r from-deep-500 to-violet-500" aria-hidden="true" />
                    <span className="truncate">{m.businessName}</span>
                  </NavLink>
                </li>
              ))}
            </ul>
          </div>
        )}
        <NavLink to="/app/negocios/novo" className="mt-2 flex items-center gap-2 rounded-lg px-3 py-2 text-sm text-muted hover:bg-surface-2 hover:text-fg">
          <Plus className="size-4" aria-hidden="true" /> Cadastrar negócio
        </NavLink>

        <div className="mt-auto flex items-center gap-2 border-t border-border pt-4">
          <div className="min-w-0 flex-1 px-1">
            <p className="truncate text-sm font-medium">{me?.fullName}</p>
            <p className="truncate text-xs text-subtle">{me?.email}</p>
          </div>
          <ThemeToggle />
          <button
            type="button"
            onClick={logout}
            className="grid size-10 place-items-center rounded-xl text-muted hover:bg-surface-2 hover:text-fg"
            aria-label="Sair"
            title="Sair"
          >
            <LogOut className="size-[1.1rem]" />
          </button>
        </div>
      </aside>

      {/* Barra superior (celular/tablet) */}
      <header className="sticky top-0 z-30 flex h-14 items-center gap-2 border-b border-border bg-bg/85 px-4 backdrop-blur-xl lg:hidden">
        <Logo />
        <div className="ml-auto flex items-center">
          <ThemeToggle />
          <button type="button" onClick={logout} className="grid size-10 place-items-center rounded-xl text-muted" aria-label="Sair">
            <LogOut className="size-[1.1rem]" />
          </button>
        </div>
      </header>

      <main id="conteudo" className="app-main min-w-0 px-4 pt-6 pb-28 sm:px-6 lg:px-10 lg:pt-10 lg:pb-12">
        <div className="mx-auto max-w-6xl">
          <Outlet />
          <LegalLinks className="mt-16 border-t border-border pt-5" />
        </div>
      </main>

      {/* Navegação inferior (celular/tablet) */}
      <nav
        aria-label="Navegação principal"
        className="fixed inset-x-0 bottom-0 z-30 grid grid-cols-4 border-t border-border bg-surface/95 pb-[env(safe-area-inset-bottom)] backdrop-blur-xl lg:hidden"
      >
        {MAIN.map(({ to, label, icon: Icon }) => (
          <NavLink
            key={to}
            to={to}
            className={({ isActive }) =>
              cn('flex min-h-16 flex-col items-center justify-center gap-1 text-[0.7rem] font-medium', isActive ? 'text-primary' : 'text-subtle')
            }
          >
            <Icon className="size-5" aria-hidden="true" />
            {label}
          </NavLink>
        ))}
      </nav>
    </div>
  )
}

function SideLink({ item: { to, label, icon: Icon } }: { item: Item }) {
  return (
    <NavLink
      to={to}
      className={({ isActive }) =>
        cn(
          'flex items-center gap-3 rounded-xl px-3 py-2.5 text-sm font-medium transition-colors',
          isActive ? 'bg-primary/10 text-primary' : 'text-muted hover:bg-surface-2 hover:text-fg',
        )
      }
    >
      <Icon className="size-[1.1rem]" aria-hidden="true" />
      {label}
    </NavLink>
  )
}
