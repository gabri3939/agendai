import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/api/client'
import { ToastProvider } from '@/components/ui/Toast'
import { ThemeProvider } from '@/lib/theme'
import { LoginPage } from './AuthPages'
import { safeNext } from './session'

const login = vi.fn()
const resendVerification = vi.fn()

vi.mock('@/api/endpoints', async (original) => ({
  ...(await original<typeof import('@/api/endpoints')>()),
  authApi: { login: (...a: unknown[]) => login(...a), resendVerification: (...a: unknown[]) => resendVerification(...a) },
}))

function renderLogin(path = '/entrar') {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <ThemeProvider>
      <QueryClientProvider client={client}>
        <ToastProvider>
          <MemoryRouter initialEntries={[path]}>
            <Routes>
              <Route path="/entrar" element={<LoginPage />} />
              <Route path="/app" element={<p>Área logada</p>} />
              <Route path="/app/agendamentos" element={<p>Meus agendamentos</p>} />
            </Routes>
          </MemoryRouter>
        </ToastProvider>
      </QueryClientProvider>
    </ThemeProvider>,
  )
}

beforeEach(() => {
  login.mockReset()
  resendVerification.mockReset()
  window.matchMedia = vi.fn().mockReturnValue({ matches: false, addEventListener: vi.fn(), removeEventListener: vi.fn() })
})

describe('login', () => {
  it('valida os campos antes de chamar a API', async () => {
    renderLogin()
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))
    expect(await screen.findByText('Informe o e-mail.')).toBeInTheDocument()
    expect(login).not.toHaveBeenCalled()
  })

  it('mostra a mensagem genérica do servidor em caso de credenciais inválidas', async () => {
    login.mockRejectedValue(new ApiError({ status: 401, code: 'INVALID_CREDENTIALS', detail: 'E-mail ou senha inválidos.' }))
    renderLogin()
    await userEvent.type(screen.getByLabelText('E-mail'), 'maria@teste.com')
    await userEvent.type(screen.getByLabelText('Senha'), 'qualquer-senha')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('E-mail ou senha inválidos.')
  })

  it('oferece reenvio do link quando o e-mail não foi confirmado', async () => {
    login.mockRejectedValue(new ApiError({ status: 403, code: 'EMAIL_NOT_VERIFIED', detail: 'Confirme seu e-mail.' }))
    resendVerification.mockResolvedValue({ message: 'ok' })
    renderLogin()
    await userEvent.type(screen.getByLabelText('E-mail'), 'maria@teste.com')
    await userEvent.type(screen.getByLabelText('Senha'), 'qualquer-senha')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Reenviar link de confirmação' }))
    expect(resendVerification).toHaveBeenCalledWith('maria@teste.com')
  })

  it('após o login volta para a página pedida (somente caminhos internos)', async () => {
    login.mockResolvedValue({ id: '1', email: 'maria@teste.com', fullName: 'Maria', phone: null, createdAt: '', memberships: [] })
    renderLogin('/entrar?next=%2Fapp%2Fagendamentos')
    await userEvent.type(screen.getByLabelText('E-mail'), 'maria@teste.com')
    await userEvent.type(screen.getByLabelText('Senha'), 'qualquer-senha')
    await userEvent.click(screen.getByRole('button', { name: 'Entrar' }))
    expect(await screen.findByText('Meus agendamentos')).toBeInTheDocument()
  })
})

describe('safeNext (proteção contra open redirect)', () => {
  it('aceita só caminhos internos', () => {
    expect(safeNext('/app/perfil')).toBe('/app/perfil')
    expect(safeNext(encodeURIComponent('/convite#token=abc'))).toBe('/convite#token=abc')
    expect(safeNext('https://site-malicioso.example')).toBe('/app')
    expect(safeNext('//site-malicioso.example')).toBe('/app')
    expect(safeNext('/\\site-malicioso.example')).toBe('/app')
    expect(safeNext(null)).toBe('/app')
  })
})
