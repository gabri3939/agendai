import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { AssistantReply, Conversation } from '@/api/types'
import { AssistantChat } from './AssistantChat'

const api = {
  status: vi.fn(),
  start: vi.fn(),
  get: vi.fn(),
  send: vi.fn(),
  confirm: vi.fn(),
  reject: vi.fn(),
}

vi.mock('@/api/endpoints', async (original) => ({
  ...(await original<typeof import('@/api/endpoints')>()),
  assistantApi: new Proxy({}, { get: (_t, k: string) => (...a: unknown[]) => (api as Record<string, (...x: unknown[]) => unknown>)[k](...a) }),
}))

const conversation: Conversation = { id: 'c1', businessId: 'b1', kind: 'CUSTOMER', messages: [], pendingActions: [] }

const reply: AssistantReply = {
  conversationId: 'c1',
  message: { role: 'assistant', text: 'Encontrei às 15:00. Confirme no cartão. <img src=x onerror=alert(1)>', at: '2026-12-03T12:00:00Z' },
  pendingActions: [{
    id: 'a1',
    type: 'CREATE_APPOINTMENT',
    status: 'PENDING',
    expiresAt: '2026-12-03T12:10:00Z',
    summary: { businessName: 'Barbearia', serviceName: 'Corte masculino', professionalName: 'Ana', startsAt: '2026-12-04T15:00:00-03:00', priceCents: 4500, durationMinutes: 30 },
  }],
  slots: [],
  slotsServiceId: null,
}

function renderChat() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <AssistantChat businessId="b1" kind="CUSTOMER" />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  Object.values(api).forEach((f) => f.mockReset())
  sessionStorage.clear()
  Element.prototype.scrollTo = vi.fn()
  api.status.mockResolvedValue({ configured: true, model: 'claude-opus-5-5' })
  api.start.mockResolvedValue(conversation)
})

describe('AssistantChat', () => {
  it('mostra o cartão de confirmação com os dados do SERVIDOR e só agenda ao confirmar', async () => {
    api.send.mockResolvedValue(reply)
    api.confirm.mockResolvedValue({
      actionId: 'a1', status: 'EXECUTED', message: 'Agendamento confirmado!', alternatives: null,
      appointment: { id: 'ap1', service: { id: 's', name: 'Corte masculino' }, professional: { id: 'p', name: 'Ana' }, startsAt: '2026-12-04T15:00:00-03:00' },
    })
    renderChat()

    await userEvent.click(await screen.findByRole('button', { name: 'Quais serviços vocês oferecem?' }))
    const card = await screen.findByRole('region', { name: 'Confirmar agendamento' })
    expect(card).toHaveTextContent('Corte masculino')
    expect(card).toHaveTextContent('15:00')
    expect(card).toHaveTextContent(/R\$\s?45,00/)
    expect(api.confirm).not.toHaveBeenCalled()

    await userEvent.click(screen.getByRole('button', { name: 'Confirmar' }))
    expect(api.confirm).toHaveBeenCalledWith('c1', 'a1')
    expect(await screen.findByText('Agendamento confirmado!')).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Confirmar agendamento' })).not.toBeInTheDocument()
  })

  it('exibe o texto do modelo como texto puro (sem interpretar HTML)', async () => {
    api.send.mockResolvedValue(reply)
    const { container } = renderChat()
    await userEvent.type(await screen.findByLabelText('Mensagem para o assistente'), 'oi{Enter}')
    expect(await screen.findByText(/<img src=x onerror=alert\(1\)>/)).toBeInTheDocument()
    expect(container.querySelector('img')).toBeNull()
  })

  it('recusar a proposta não confirma nada', async () => {
    api.send.mockResolvedValue(reply)
    api.reject.mockResolvedValue({ actionId: 'a1', status: 'REJECTED', message: 'ok', appointment: null, alternatives: null })
    renderChat()
    await userEvent.type(await screen.findByLabelText('Mensagem para o assistente'), 'oi{Enter}')
    await userEvent.click(await screen.findByRole('button', { name: 'Não, alterar' }))
    expect(api.reject).toHaveBeenCalledWith('c1', 'a1')
    expect(api.confirm).not.toHaveBeenCalled()
  })

  it('avisa quando a IA não está configurada e não abre conversa', async () => {
    api.status.mockResolvedValue({ configured: false, model: null })
    renderChat()
    expect(await screen.findByText('Assistente indisponível')).toBeInTheDocument()
    expect(api.start).not.toHaveBeenCalled()
  })
})
