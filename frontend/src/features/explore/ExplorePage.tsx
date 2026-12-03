import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight, MapPin, Search, Store } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { errorMessage } from '@/api/client'
import { publicApi } from '@/api/endpoints'
import { Button } from '@/components/ui/Button'
import { Badge, EmptyState, ErrorNotice, Skeleton } from '@/components/ui/Card'
import { controlClass } from '@/components/ui/Field'
import { cn } from '@/lib/cn'
import { CATEGORY_LABELS } from '@/lib/format'

function useDebounced<T>(value: T, ms = 300): T {
  const [v, setV] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms)
    return () => clearTimeout(t)
  }, [value, ms])
  return v
}

export function ExplorePage() {
  const [params, setParams] = useSearchParams()
  const [q, setQ] = useState(params.get('q') ?? '')
  const [city, setCity] = useState(params.get('cidade') ?? '')
  const category = params.get('categoria') ?? ''
  const page = Number(params.get('pagina') ?? '0') || 0
  const dq = useDebounced(q.trim())
  const dcity = useDebounced(city.trim())

  useEffect(() => {
    setParams(
      (p) => {
        const n = new URLSearchParams(p)
        for (const [k, v] of [['q', dq], ['cidade', dcity]] as const) {
          if (v) n.set(k, v)
          else n.delete(k)
        }
        if (dq !== (p.get('q') ?? '') || dcity !== (p.get('cidade') ?? '')) n.delete('pagina')
        return n
      },
      { replace: true },
    )
  }, [dq, dcity, setParams])

  const search = useQuery({
    queryKey: ['public-search', dq, dcity, category, page],
    queryFn: () => publicApi.search({ q: dq, city: dcity, category, page }),
    placeholderData: keepPreviousData,
  })

  const setParam = (key: string, value: string) =>
    setParams((p) => {
      const n = new URLSearchParams(p)
      if (value) n.set(key, value)
      else n.delete(key)
      if (key !== 'pagina') n.delete('pagina')
      return n
    })

  return (
    <div className="mx-auto max-w-6xl px-4 py-10 sm:px-6 lg:py-14">
      <h1 className="text-3xl font-semibold sm:text-4xl">Encontre onde agendar</h1>
      <p className="mt-2 text-muted">Barbearias, salões, clínicas e profissionais com agenda online.</p>

      <form role="search" onSubmit={(e) => e.preventDefault()} className="mt-8 grid gap-3 sm:grid-cols-[1fr_14rem]">
        <label className="relative">
          <span className="sr-only">Buscar por nome</span>
          <Search className="pointer-events-none absolute top-1/2 left-3.5 size-4 -translate-y-1/2 text-subtle" aria-hidden="true" />
          <input value={q} onChange={(e) => setQ(e.target.value)} maxLength={100} placeholder="Nome do estabelecimento" className={cn(controlClass, 'h-12 pl-10')} />
        </label>
        <label className="relative">
          <span className="sr-only">Cidade</span>
          <MapPin className="pointer-events-none absolute top-1/2 left-3.5 size-4 -translate-y-1/2 text-subtle" aria-hidden="true" />
          <input value={city} onChange={(e) => setCity(e.target.value)} maxLength={80} placeholder="Cidade" className={cn(controlClass, 'h-12 pl-10')} />
        </label>
      </form>

      <div className="scroll-strip -mx-4 mt-4 flex gap-2 overflow-x-auto px-4 pb-1" role="group" aria-label="Filtrar por categoria">
        {[['', 'Todas'], ...Object.entries(CATEGORY_LABELS)].map(([value, label]) => (
          <button
            key={value}
            type="button"
            aria-pressed={category === value}
            onClick={() => setParam('categoria', value)}
            className={cn(
              'shrink-0 rounded-full border px-4 py-2 text-sm font-medium transition-colors',
              category === value ? 'border-primary bg-primary text-primary-fg' : 'border-border bg-surface text-muted hover:text-fg',
            )}
          >
            {label}
          </button>
        ))}
      </div>

      <section aria-live="polite" aria-busy={search.isFetching} className="mt-8">
        {search.isError && <ErrorNotice message={errorMessage(search.error)} onRetry={() => search.refetch()} />}
        {search.isPending && (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {Array.from({ length: 6 }).map((_, i) => (
              <Skeleton key={i} className="h-40" />
            ))}
          </div>
        )}
        {search.data && search.data.items.length === 0 && (
          <EmptyState icon={<Store className="size-6" />} title="Nenhum negócio encontrado" description="Tente outro nome, cidade ou categoria." />
        )}
        {search.data && search.data.items.length > 0 && (
          <>
            <p className="mb-4 text-sm text-muted">
              {search.data.totalItems} {search.data.totalItems === 1 ? 'resultado' : 'resultados'}
            </p>
            <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {search.data.items.map((b) => (
                <li key={b.id}>
                  <Link
                    to={`/n/${b.slug}`}
                    className="group flex h-full flex-col rounded-[var(--radius-card)] border border-border bg-surface p-5 shadow-[var(--shadow-soft)] transition-[transform,box-shadow] hover:-translate-y-0.5 hover:shadow-[var(--shadow-lift)]"
                  >
                    <div className="flex items-start gap-3">
                      <span className="grid size-11 shrink-0 place-items-center rounded-xl bg-gradient-to-br from-deep-600 to-violet-600 font-display font-semibold text-white" aria-hidden="true">
                        {b.name.slice(0, 1).toUpperCase()}
                      </span>
                      <div className="min-w-0">
                        <p className="truncate font-semibold group-hover:text-primary">{b.name}</p>
                        <Badge className="mt-1">{CATEGORY_LABELS[b.category]}</Badge>
                      </div>
                    </div>
                    {b.description && <p className="mt-3 line-clamp-2 text-sm text-muted">{b.description}</p>}
                    {(b.city || b.state) && (
                      <p className="mt-auto flex items-center gap-1.5 pt-4 text-xs text-subtle">
                        <MapPin className="size-3.5" aria-hidden="true" /> {[b.city, b.state].filter(Boolean).join(' – ')}
                      </p>
                    )}
                  </Link>
                </li>
              ))}
            </ul>
            {search.data.totalPages > 1 && (
              <nav aria-label="Paginação" className="mt-8 flex items-center justify-center gap-3">
                <Button variant="secondary" size="sm" disabled={page === 0} onClick={() => setParam('pagina', String(page - 1))} icon={<ChevronLeft className="size-4" />}>
                  Anterior
                </Button>
                <span className="text-sm text-muted">
                  Página {page + 1} de {search.data.totalPages}
                </span>
                <Button variant="secondary" size="sm" disabled={page + 1 >= search.data.totalPages} onClick={() => setParam('pagina', String(page + 1))}>
                  Próxima <ChevronRight className="size-4" aria-hidden="true" />
                </Button>
              </nav>
            )}
          </>
        )}
      </section>
    </div>
  )
}
