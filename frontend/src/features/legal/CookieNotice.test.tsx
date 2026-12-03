import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { ConsentProvider } from '@/lib/consent'
import { CookieNotice } from './CookieNotice'

function renderNotice() {
  return render(
    <MemoryRouter>
      <ConsentProvider>
        <CookieNotice />
      </ConsentProvider>
    </MemoryRouter>,
  )
}

describe('aviso de cookies e VLibras', () => {
  beforeEach(() => localStorage.clear())
  afterEach(() => {
    document.getElementById('vlibras-loader')?.remove()
    document.documentElement.classList.remove('vlibras-on')
  })

  it('aparece na primeira visita, com link para a política', () => {
    renderNotice()
    expect(screen.getByRole('region', { name: 'Cookies e privacidade' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Saiba mais' })).toHaveAttribute('href', '/cookies')
  })

  it('"Somente essenciais" desativa o VLibras, guarda a escolha e some', async () => {
    renderNotice()
    await userEvent.click(screen.getByRole('button', { name: 'Somente essenciais' }))
    expect(screen.queryByRole('region', { name: 'Cookies e privacidade' })).not.toBeInTheDocument()
    const saved = JSON.parse(localStorage.getItem('agendai-consent') ?? '{}')
    expect(saved.vlibras).toBe(false)
    expect(saved.decidedAt).toEqual(expect.any(String))
  })

  it('não reaparece depois de uma escolha salva, e sem VLibras o script do gov.br não é carregado', () => {
    localStorage.setItem('agendai-consent', JSON.stringify({ vlibras: false, decidedAt: '2026-12-03T10:00:00Z' }))
    renderNotice()
    expect(screen.queryByRole('region', { name: 'Cookies e privacidade' })).not.toBeInTheDocument()
    expect(document.getElementById('vlibras-loader')).toBeNull()
  })

  it('com o VLibras permitido, carrega apenas o script oficial do gov.br', () => {
    renderNotice()
    const script = document.getElementById('vlibras-loader') as HTMLScriptElement | null
    expect(script?.src).toBe('https://vlibras.gov.br/app/vlibras-plugin.js')
    expect(document.documentElement).toHaveClass('vlibras-on')
  })
})
