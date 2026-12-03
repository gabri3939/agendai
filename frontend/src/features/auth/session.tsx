import { useQuery, useQueryClient } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Navigate, useLocation, useNavigate } from 'react-router-dom'
import { ApiError } from '@/api/client'
import { authApi, meApi } from '@/api/endpoints'
import type { Me } from '@/api/types'
import { Spinner } from '@/components/ui/Card'

export const ME_KEY = ['me'] as const

/** Usuário autenticado (null = visitante). A fonte da verdade é o backend. */
export function useMe() {
  return useQuery<Me | null>({
    queryKey: ME_KEY,
    queryFn: async () => {
      try {
        return await meApi.get()
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) return null
        throw e
      }
    },
    staleTime: 60_000,
    retry: false,
  })
}

export function useLogout() {
  const client = useQueryClient()
  const navigate = useNavigate()
  return async () => {
    try {
      await authApi.logout()
    } finally {
      client.clear()
      client.setQueryData(ME_KEY, null)
      navigate('/', { replace: true })
    }
  }
}

/** Protege rotas no frontend (conveniência de UX: a autorização real é feita no backend). */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { data: me, isPending } = useMe()
  const location = useLocation()
  if (isPending) return <Spinner className="min-h-[60dvh]" />
  if (!me) {
    // O hash é preservado (ex.: /convite#token=...) para retomar o fluxo após o login.
    const next = encodeURIComponent(location.pathname + location.search + location.hash)
    return <Navigate to={`/entrar?next=${next}`} replace />
  }
  return <>{children}</>
}

/** Só aceita redirecionamentos internos (evita open redirect via ?next=). */
export function safeNext(next: string | null, fallback = '/app'): string {
  if (!next) return fallback
  try {
    const decoded = decodeURIComponent(next)
    return decoded.startsWith('/') && !decoded.startsWith('//') && !decoded.startsWith('/\\') ? decoded : fallback
  } catch {
    return fallback
  }
}
