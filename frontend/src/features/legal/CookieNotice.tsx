import { Cookie } from 'lucide-react'
import { Link } from 'react-router-dom'
import { Button } from '@/components/ui/Button'
import { useConsent } from '@/lib/consent'

/**
 * Aviso exibido até a pessoa escolher. Não bloqueia a navegação: o site só
 * usa cookies essenciais, e o único recurso opcional (VLibras) pode ser
 * mantido ou desativado aqui mesmo.
 */
export function CookieNotice() {
  const { consent, save } = useConsent()
  if (consent.decidedAt) return null

  return (
    <section
      aria-labelledby="aviso-cookies-titulo"
      className="fixed inset-x-3 bottom-3 z-[60] mx-auto max-w-xl animate-rise rounded-2xl border border-border bg-surface p-4 shadow-[var(--shadow-lift)] sm:bottom-5 sm:p-5 lg:left-5 lg:right-auto lg:mx-0 [:root:has(.app-shell)_&]:bottom-[calc(4.75rem+env(safe-area-inset-bottom))] lg:[:root:has(.app-shell)_&]:bottom-5"
    >
      <div className="flex gap-3">
        <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-accent-soft text-accent">
          <Cookie className="size-5" aria-hidden="true" />
        </span>
        <div className="min-w-0">
          <h2 id="aviso-cookies-titulo" className="text-sm font-semibold">Cookies e privacidade</h2>
          <p className="mt-1 text-sm text-muted">
            Usamos apenas cookies essenciais para manter você conectado e proteger os formulários. O tradutor de Libras
            (VLibras) é carregado do site do Governo Federal e pode ser desativado.{' '}
            <Link to="/cookies" className="font-medium text-primary underline underline-offset-2">
              Saiba mais
            </Link>
          </p>
        </div>
      </div>
      <div className="mt-4 flex flex-col gap-2 sm:flex-row sm:justify-end">
        <Button variant="secondary" size="sm" onClick={() => save({ vlibras: false })}>
          Somente essenciais
        </Button>
        <Button size="sm" onClick={() => save({ vlibras: true })}>
          Aceitar e manter o VLibras
        </Button>
      </div>
    </section>
  )
}
