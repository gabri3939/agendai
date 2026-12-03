import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, http, setSessionExpiredHandler } from './client'

/** Aguarda a rejeição e devolve o erro; falha o teste se a promessa resolver. */
async function failure(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise
  } catch (e) {
    return e as ApiError
  }
  throw new Error('Era esperado um erro')
}

function json(status: number, body?: unknown) {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('cliente HTTP', () => {
  const fetchMock = vi.fn<typeof fetch>()

  beforeEach(() => {
    document.cookie = 'XSRF-TOKEN=token-csrf-123; path=/'
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    fetchMock.mockReset()
    vi.unstubAllGlobals()
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/'
  })

  it('envia o token CSRF do cookie em requisições que alteram estado, e não em GET', async () => {
    fetchMock.mockImplementation(async () => json(200, { ok: true }))
    await http.post('/api/v1/x', { a: 1 })
    await http.get('/api/v1/y')

    const [, postInit] = fetchMock.mock.calls[0]
    const [, getInit] = fetchMock.mock.calls[1]
    expect((postInit!.headers as Record<string, string>)['X-XSRF-TOKEN']).toBe('token-csrf-123')
    expect((getInit!.headers as Record<string, string>)['X-XSRF-TOKEN']).toBeUndefined()
    expect(postInit!.credentials).toBe('same-origin')
  })

  it('nunca envia header Authorization (a sessão fica só em cookies HttpOnly)', async () => {
    fetchMock.mockImplementation(async () => json(200, {}))
    await http.post('/api/v1/x', {})
    expect(Object.keys(fetchMock.mock.calls[0][1]!.headers as object)).not.toContain('Authorization')
  })

  it('converte Problem Details em ApiError com código e campos', async () => {
    fetchMock.mockResolvedValue(json(400, { status: 400, code: 'VALIDATION_ERROR', detail: 'Dados inválidos.', fields: { email: 'inválido' } }))
    const error = await failure(http.post('/api/v1/x', {}))
    expect(error).toBeInstanceOf(ApiError)
    expect(error.code).toBe('VALIDATION_ERROR')
    expect(error.fields.email).toBe('inválido')
    expect(error.message).toBe('Dados inválidos.')
  })

  it('renova a sessão UMA vez para várias requisições simultâneas que recebem 401', async () => {
    let refreshed = false
    fetchMock.mockImplementation(async (input) => {
      const url = String(input)
      if (url === '/api/v1/auth/refresh') {
        await new Promise((r) => setTimeout(r, 10))
        refreshed = true
        return new Response(null, { status: 204 })
      }
      return refreshed ? json(200, { url }) : json(401, { status: 401, code: 'UNAUTHENTICATED' })
    })

    const results = await Promise.all([http.get('/api/v1/a'), http.get('/api/v1/b'), http.get('/api/v1/c')])

    expect(results).toHaveLength(3)
    const refreshCalls = fetchMock.mock.calls.filter(([u]) => String(u) === '/api/v1/auth/refresh')
    expect(refreshCalls).toHaveLength(1)
  })

  it('avisa sessão expirada quando a renovação falha, sem repetir indefinidamente', async () => {
    const expired = vi.fn()
    setSessionExpiredHandler(expired)
    fetchMock.mockImplementation(async (input) =>
      String(input) === '/api/v1/auth/refresh' ? new Response(null, { status: 401 }) : json(401, { status: 401, code: 'UNAUTHENTICATED' }),
    )

    const error = await failure(http.get('/api/v1/me'))

    expect(error.status).toBe(401)
    expect(expired).toHaveBeenCalledTimes(1)
    expect(fetchMock.mock.calls.filter(([u]) => String(u) === '/api/v1/me')).toHaveLength(1)
  })

  it('o login com senha errada não tenta renovar sessão', async () => {
    fetchMock.mockResolvedValue(json(401, { status: 401, code: 'INVALID_CREDENTIALS', detail: 'E-mail ou senha inválidos.' }))
    await http.post('/api/v1/auth/login', {}).catch(() => undefined)
    expect(fetchMock.mock.calls.some(([u]) => String(u) === '/api/v1/auth/refresh')).toBe(false)
  })

  it('erro de rede vira mensagem amigável', async () => {
    fetchMock.mockRejectedValue(new TypeError('Failed to fetch'))
    const error = await failure(http.get('/api/v1/x'))
    expect(error.code).toBe('NETWORK')
    expect(error.message).toMatch(/conexão/)
  })
})
