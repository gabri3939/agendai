/**
 * Cliente HTTP da API.
 *
 * Segurança:
 *  - a sessão vive em cookies HttpOnly: o JavaScript NUNCA vê os tokens
 *    (nada em localStorage/sessionStorage);
 *  - requisições que alteram estado enviam X-XSRF-TOKEN com o valor do cookie
 *    XSRF-TOKEN (double-submit cookie);
 *  - um 401 dispara UMA renovação de sessão (single-flight): várias requisições
 *    simultâneas aguardam a mesma renovação, evitando que o backend interprete
 *    renovações paralelas como reuso de token roubado.
 */

export interface ProblemDetail {
  status: number
  code?: string
  detail?: string
  fields?: Record<string, string>
  alternatives?: Array<{ startsAt: string; professionalId: string; professionalName: string }>
}

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fields: Record<string, string>
  readonly problem: ProblemDetail

  constructor(problem: ProblemDetail) {
    super(problem.detail ?? 'Não foi possível concluir a operação.')
    this.status = problem.status
    this.code = problem.code ?? 'UNKNOWN'
    this.fields = problem.fields ?? {}
    this.problem = problem
  }
}

const UNSAFE = new Set(['POST', 'PUT', 'PATCH', 'DELETE'])
const CSRF_COOKIE = 'XSRF-TOKEN'

/** Chamado quando a sessão expira de vez (refresh falhou). */
let onSessionExpired: (() => void) | null = null
export function setSessionExpiredHandler(handler: () => void) {
  onSessionExpired = handler
}

export function readCookie(name: string): string | null {
  const match = document.cookie.split('; ').find((c) => c.startsWith(`${name}=`))
  return match ? decodeURIComponent(match.slice(name.length + 1)) : null
}

async function ensureCsrfToken(force = false): Promise<string | null> {
  if (force || !readCookie(CSRF_COOKIE)) {
    await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' })
  }
  return readCookie(CSRF_COOKIE)
}

let refreshing: Promise<boolean> | null = null

function refreshSession(): Promise<boolean> {
  if (!refreshing) {
    refreshing = (async () => {
      try {
        const token = await ensureCsrfToken()
        const res = await fetch('/api/v1/auth/refresh', {
          method: 'POST',
          credentials: 'same-origin',
          headers: token ? { 'X-XSRF-TOKEN': token } : {},
        })
        return res.ok
      } catch {
        return false
      } finally {
        refreshing = null
      }
    })()
  }
  return refreshing
}

export interface RequestOptions {
  body?: unknown
  headers?: Record<string, string>
  signal?: AbortSignal
}

const NO_REFRESH = ['/api/v1/auth/login', '/api/v1/auth/refresh', '/api/v1/auth/logout']

export async function request<T>(method: string, path: string, options: RequestOptions = {}, attempt = 0): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json', ...options.headers }
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'
  if (UNSAFE.has(method)) {
    const token = await ensureCsrfToken()
    if (token) headers['X-XSRF-TOKEN'] = token
  }

  let res: Response
  try {
    res = await fetch(path, {
      method,
      credentials: 'same-origin',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    })
  } catch (e) {
    if ((e as Error).name === 'AbortError') throw e
    throw new ApiError({ status: 0, code: 'NETWORK', detail: 'Sem conexão com o servidor. Verifique sua internet.' })
  }

  if (res.status === 401 && attempt === 0 && !NO_REFRESH.includes(path)) {
    if (await refreshSession()) return request<T>(method, path, options, 1)
    onSessionExpired?.()
  }

  if (res.status === 204) return undefined as T
  const text = await res.text()
  const data = text ? safeJson(text) : undefined

  if (!res.ok) {
    const problem = (data ?? {}) as ProblemDetail
    if (res.status === 403 && problem.code === 'CSRF_INVALID' && attempt === 0) {
      await ensureCsrfToken(true)
      return request<T>(method, path, options, 1)
    }
    throw new ApiError({ ...problem, status: res.status })
  }
  return data as T
}

function safeJson(text: string): unknown {
  try {
    return JSON.parse(text)
  } catch {
    return undefined
  }
}

export const http = {
  get: <T>(path: string, signal?: AbortSignal) => request<T>('GET', path, { signal }),
  post: <T>(path: string, body?: unknown, headers?: Record<string, string>) => request<T>('POST', path, { body, headers }),
  put: <T>(path: string, body: unknown) => request<T>('PUT', path, { body }),
  delete: <T = void>(path: string) => request<T>('DELETE', path),
}

/** Monta query string ignorando valores vazios. */
export function qs(params: Record<string, string | number | undefined | null>): string {
  const sp = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null && v !== '') sp.set(k, String(v))
  }
  const s = sp.toString()
  return s ? `?${s}` : ''
}

/** Mensagem amigável para qualquer erro. */
export function errorMessage(error: unknown): string {
  if (error instanceof ApiError) return error.message
  return 'Algo deu errado. Tente novamente.'
}
