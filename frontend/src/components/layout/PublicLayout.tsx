import { Menu, X } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { ButtonLink } from '@/components/ui/Button'
import { useMe } from '@/features/auth/session'
import { LEGAL_LINKS } from '@/features/legal/legal'
import { cn } from '@/lib/cn'
import { ThemeToggle } from '@/lib/theme'
import { Logo } from './Logo'

const NAV = [
  { to: '/explorar', label: 'Explorar' },
  { to: '/#como-funciona', label: 'Como funciona' },
  { to: '/#para-negocios', label: 'Para negócios' },
]

export function PublicLayout() {
  const { data: me } = useMe()
  const [open, setOpen] = useState(false)
  const location = useLocation()

  useEffect(() => {
    if (location.hash) document.getElementById(location.hash.slice(1))?.scrollIntoView({ behavior: 'smooth' })
  }, [location.hash])

  return (
    <div className="flex min-h-dvh flex-col">
      <a href="#conteudo" className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded-lg focus:bg-surface focus:px-3 focus:py-2">
        Pular para o conteúdo
      </a>
      <header className="sticky top-0 z-40 border-b border-border/70 bg-bg/80 backdrop-blur-xl">
        <div className="mx-auto flex h-16 max-w-6xl items-center gap-4 px-4 sm:px-6">
          <Logo />
          <nav aria-label="Principal" className="ml-6 hidden items-center gap-1 md:flex">
            {NAV.map((n) => (
              <NavLink key={n.to} to={n.to} className="rounded-lg px-3 py-2 text-sm text-muted transition-colors hover:text-fg">
                {n.label}
              </NavLink>
            ))}
          </nav>
          <div className="ml-auto flex items-center gap-2">
            <ThemeToggle />
            {me ? (
              <ButtonLink to="/app" size="sm" className="hidden sm:inline-flex">
                Minha área
              </ButtonLink>
            ) : (
              <>
                <Link to="/entrar" className="hidden rounded-lg px-3 py-2 text-sm font-medium text-muted hover:text-fg sm:block">
                  Entrar
                </Link>
                <ButtonLink to="/cadastro" size="sm" variant="accent" className="hidden sm:inline-flex">
                  Criar conta
                </ButtonLink>
              </>
            )}
            <button
              type="button"
              className="grid size-10 place-items-center rounded-xl text-muted hover:bg-surface-2 md:hidden"
              aria-expanded={open}
              aria-controls="menu-mobile"
              aria-label={open ? 'Fechar menu' : 'Abrir menu'}
              onClick={() => setOpen((v) => !v)}
            >
              {open ? <X className="size-5" /> : <Menu className="size-5" />}
            </button>
          </div>
        </div>
        <div id="menu-mobile" hidden={!open} onClick={(e) => { if ((e.target as HTMLElement).closest('a')) setOpen(false) }} className="border-t border-border bg-bg px-4 pb-4 md:hidden">
          <nav aria-label="Menu" className="flex flex-col py-2">
            {NAV.map((n) => (
              <Link key={n.to} to={n.to} className="rounded-lg px-2 py-3 text-base text-fg">
                {n.label}
              </Link>
            ))}
          </nav>
          <div className="grid grid-cols-2 gap-2">
            {me ? (
              <ButtonLink to="/app" className="col-span-2">
                Minha área
              </ButtonLink>
            ) : (
              <>
                <ButtonLink to="/entrar" variant="secondary">
                  Entrar
                </ButtonLink>
                <ButtonLink to="/cadastro" variant="accent">
                  Criar conta
                </ButtonLink>
              </>
            )}
          </div>
        </div>
      </header>

      <main id="conteudo" className="flex-1">
        <Outlet />
      </main>

      <Footer />
    </div>
  )
}

const YEAR = new Date().getFullYear()

export function Footer({ className }: { className?: string }) {
  return (
    <footer className={cn('border-t border-border bg-surface/60', className)}>
      <div className="mx-auto grid max-w-6xl gap-8 px-4 py-12 sm:grid-cols-2 sm:px-6 lg:grid-cols-5">
        <div className="space-y-3">
          <Logo />
          <p className="max-w-xs text-sm text-muted">
            Agendamento inteligente para barbearias, salões, clínicas e profissionais autônomos.
          </p>
        </div>
        <FooterCol title="Produto" links={[['Explorar negócios', '/explorar'], ['Como funciona', '/#como-funciona'], ['Assistente de IA', '/#assistente']]} />
        <FooterCol title="Para negócios" links={[['Criar conta', '/cadastro'], ['Recursos', '/#para-negocios'], ['Entrar', '/entrar']]} />
        <FooterCol title="Conta" links={[['Meus agendamentos', '/app/agendamentos'], ['Privacidade e meus dados', '/app/privacidade'], ['Esqueci minha senha', '/esqueci-senha']]} />
        <FooterCol title="Legal e ajuda" links={LEGAL_LINKS.map((l) => [l.label, l.to])} />
      </div>
      <div className="border-t border-border">
        <div className="mx-auto flex max-w-6xl flex-col gap-2 px-4 py-5 text-xs text-subtle sm:flex-row sm:items-center sm:justify-between sm:px-6">
          <p>© {YEAR} AgendAI. Todos os direitos reservados.</p>
          <p>Dados pessoais tratados conforme a LGPD (Lei 13.709/2018).</p>
        </div>
      </div>
    </footer>
  )
}

function FooterCol({ title, links }: { title: string; links: Array<[string, string]> }) {
  return (
    <div>
      <p className="text-sm font-semibold">{title}</p>
      <ul className="mt-3 space-y-2">
        {links.map(([label, to]) => (
          <li key={to}>
            <Link to={to} className="text-sm text-muted hover:text-fg">
              {label}
            </Link>
          </li>
        ))}
      </ul>
    </div>
  )
}
