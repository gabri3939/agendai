import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bot, CalendarCheck, CalendarX, CircleAlert, Plus, Send, Sparkles } from 'lucide-react'
import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { Link } from 'react-router-dom'
import { ApiError, errorMessage } from '@/api/client'
import { assistantApi } from '@/api/endpoints'
import type { ActionOutcome, ChatMessage, ConversationKind, PendingAction, SlotSuggestion } from '@/api/types'
import { Button } from '@/components/ui/Button'
import { Spinner } from '@/components/ui/Card'
import { cn } from '@/lib/cn'
import { capitalize, formatDateLong, formatMoney, localDate, localTime } from '@/lib/format'

const SUGGESTIONS: Record<ConversationKind, string[]> = {
  CUSTOMER: ['Quais serviços vocês oferecem?', 'Qual o próximo horário livre?', 'Quero ver meus agendamentos'],
  ANALYTICS: [
    'Quais serviços tiveram maior procura neste mês?',
    'Quais horários têm maior ocupação?',
    'Quantos agendamentos foram cancelados neste mês?',
    'Qual foi o faturamento estimado no mês passado?',
  ],
}

const storageKey = (kind: ConversationKind, businessId: string) => `agendai-chat:${kind}:${businessId}`

function readStored(key: string): string | null {
  try {
    return sessionStorage.getItem(key)
  } catch {
    return null
  }
}

function writeStored(key: string, value: string | null) {
  try {
    if (value) sessionStorage.setItem(key, value)
    else sessionStorage.removeItem(key)
  } catch {
    /* sem armazenamento: apenas não retoma a conversa */
  }
}

interface Props {
  businessId: string
  kind: ConversationKind
  className?: string
}

/**
 * Chat com o assistente. O texto do modelo é exibido como TEXTO (o React
 * escapa tudo; não há HTML/Markdown renderizado). Horários e confirmações são
 * desenhados a partir dos dados estruturados do servidor, não do texto da IA.
 */
export function AssistantChat({ businessId, kind, className }: Props) {
  const key = storageKey(kind, businessId)
  const client = useQueryClient()
  // Muda apenas quando o usuário pede uma nova conversa.
  const [epoch, setEpoch] = useState(0)
  // Mensagens novas desta sessão (as anteriores vêm do servidor).
  const [extra, setExtra] = useState<ChatMessage[]>([])
  // Ações pendentes conforme a última resposta (null = usar as do servidor).
  const [actionsState, setActionsState] = useState<PendingAction[] | null>(null)
  const [slots, setSlots] = useState<SlotSuggestion[]>([])
  const [outcome, setOutcome] = useState<ActionOutcome | null>(null)
  const [draft, setDraft] = useState('')
  const [error, setError] = useState<string | null>(null)
  const logRef = useRef<HTMLDivElement>(null)

  const status = useQuery({ queryKey: ['assistant-status'], queryFn: assistantApi.status, staleTime: 5 * 60_000 })

  // Abre (ou retoma) a conversa.
  const conversation = useQuery({
    queryKey: ['conversation', kind, businessId, epoch],
    queryFn: async () => {
      const conversationId = readStored(key)
      if (conversationId) {
        try {
          return await assistantApi.get(conversationId)
        } catch (e) {
          if (!(e instanceof ApiError && e.status === 404)) throw e
        }
      }
      const created = await assistantApi.start(businessId, kind)
      writeStored(key, created.id)
      return created
    },
    enabled: status.data?.configured === true,
    staleTime: Infinity,
    retry: false,
  })

  const messages = [...(conversation.data?.messages ?? []), ...extra]
  const actions = actionsState ?? conversation.data?.pendingActions ?? []

  useEffect(() => {
    logRef.current?.scrollTo({ top: logRef.current.scrollHeight, behavior: 'smooth' })
  }, [extra, actionsState, outcome, conversation.data])

  const send = useMutation({
    mutationFn: (text: string) => assistantApi.send(conversation.data!.id, text),
    onMutate: (text) => {
      setError(null)
      setOutcome(null)
      setSlots([])
      setExtra((m) => [...m, { role: 'user', text, at: new Date().toISOString() }])
    },
    onSuccess: (reply) => {
      setExtra((m) => [...m, reply.message])
      setActionsState(reply.pendingActions)
      setSlots(reply.slots.slice(0, 8))
    },
    onError: (e) => setError(errorMessage(e)),
  })

  const resolve = useMutation({
    mutationFn: ({ action, accept }: { action: PendingAction; accept: boolean }) =>
      accept ? assistantApi.confirm(conversation.data!.id, action.id) : assistantApi.reject(conversation.data!.id, action.id),
    onSuccess: (result) => {
      setOutcome(result)
      setActionsState(actions.filter((a) => a.id !== result.actionId))
      if (result.status === 'EXECUTED') {
        client.invalidateQueries({ queryKey: ['my-appointments'] })
        client.invalidateQueries({ queryKey: ['availability'] })
      }
    },
    onError: (e) => {
      setError(errorMessage(e))
      client.invalidateQueries({ queryKey: ['conversation', kind, businessId] })
    },
  })

  const submit = (text: string) => {
    const t = text.trim()
    if (!t || send.isPending || !conversation.data) return
    setDraft('')
    send.mutate(t)
  }

  const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      submit(draft)
    }
  }

  const newConversation = () => {
    writeStored(key, null)
    setEpoch((n) => n + 1)
    setExtra([])
    setActionsState(null)
    setSlots([])
    setOutcome(null)
  }

  if (status.isPending) return <Spinner />
  if (status.data && !status.data.configured) {
    return (
      <div className={cn('flex flex-col items-center gap-3 px-6 py-12 text-center', className)}>
        <span className="grid size-12 place-items-center rounded-2xl bg-warning-soft text-warning">
          <CircleAlert className="size-6" aria-hidden="true" />
        </span>
        <p className="font-semibold">Assistente indisponível</p>
        <p className="max-w-sm text-sm text-muted">
          A inteligência artificial ainda não foi configurada neste ambiente.
          {kind === 'CUSTOMER' && ' Você pode agendar normalmente pela página.'}
        </p>
      </div>
    )
  }

  const empty = messages.length === 0

  return (
    <div className={cn('flex h-full min-h-0 flex-col', className)}>
      <div ref={logRef} role="log" aria-live="polite" aria-label="Conversa com o assistente" className="flex-1 space-y-3 overflow-y-auto px-4 py-4">
        {conversation.isPending && <Spinner label="Abrindo conversa…" />}
        {conversation.isError && <p role="alert" className="text-sm text-danger">{errorMessage(conversation.error)}</p>}

        {empty && conversation.data && (
          <div className="space-y-4 py-4 text-center">
            <span className="mx-auto grid size-12 place-items-center rounded-2xl bg-gradient-to-br from-deep-600 to-violet-600 text-white">
              <Sparkles className="size-6" aria-hidden="true" />
            </span>
            <p className="text-sm text-muted">
              {kind === 'CUSTOMER'
                ? 'Diga o que você precisa, como “quero um corte amanhã depois das 15h”.'
                : 'Pergunte sobre agendamentos, cancelamentos, ocupação e faturamento.'}
            </p>
            <div className="flex flex-wrap justify-center gap-2">
              {SUGGESTIONS[kind].map((s) => (
                <button key={s} type="button" onClick={() => submit(s)} className="rounded-full border border-border px-3.5 py-2 text-sm text-muted hover:border-primary hover:text-primary">
                  {s}
                </button>
              ))}
            </div>
          </div>
        )}

        {messages.map((m, i) => <Bubble key={i} message={m} />)}

        {send.isPending && (
          <div className="flex w-fit gap-1 rounded-2xl rounded-bl-md bg-surface-2 px-3.5 py-3" aria-label="O assistente está respondendo">
            {[0, 1, 2].map((d) => (
              <span key={d} className="size-1.5 animate-typing rounded-full bg-subtle" style={{ animationDelay: `${d * 0.15}s` }} />
            ))}
          </div>
        )}

        {actions.map((a) => (
          <ActionCard
            key={a.id}
            action={a}
            busy={resolve.isPending && resolve.variables?.action.id === a.id}
            onConfirm={() => resolve.mutate({ action: a, accept: true })}
            onReject={() => resolve.mutate({ action: a, accept: false })}
          />
        ))}

        {outcome && <OutcomeCard outcome={outcome} onPick={(text) => submit(text)} />}

        {slots.length > 0 && !send.isPending && actions.length === 0 && (
          <div>
            <p className="mb-2 text-xs font-medium text-subtle">Horários livres (toque para escolher):</p>
            <div className="flex flex-wrap gap-2">
              {slots.map((s) => (
                <button
                  key={s.startsAt}
                  type="button"
                  onClick={() => submit(`Quero o horário de ${localDate(s.startsAt).split('-').reverse().slice(0, 2).join('/')} às ${s.time}.`)}
                  className="rounded-lg border border-primary/40 px-3 py-1.5 text-sm font-medium text-primary tabular-nums hover:bg-primary/10"
                >
                  {localDate(s.startsAt).split('-').reverse().slice(0, 2).join('/')} · {s.time}
                </button>
              ))}
            </div>
          </div>
        )}

        {error && <p role="alert" className="rounded-xl bg-danger-soft px-3 py-2 text-sm text-danger">{error}</p>}
      </div>

      <form
        onSubmit={(e) => {
          e.preventDefault()
          submit(draft)
        }}
        className="flex items-end gap-2 border-t border-border p-3"
      >
        <button type="button" onClick={newConversation} className="grid size-11 shrink-0 place-items-center rounded-xl text-subtle hover:bg-surface-2 hover:text-fg" aria-label="Nova conversa" title="Nova conversa">
          <Plus className="size-5" />
        </button>
        <label className="flex-1">
          <span className="sr-only">Mensagem para o assistente</span>
          <textarea
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={onKeyDown}
            maxLength={1000}
            rows={1}
            placeholder="Escreva sua mensagem…"
            className="max-h-32 min-h-11 w-full resize-none rounded-xl border border-border bg-surface px-3.5 py-2.5 text-[0.95rem] outline-none focus:border-primary focus:ring-4 focus:ring-primary/15"
          />
        </label>
        <Button type="submit" className="size-11 shrink-0 px-0" aria-label="Enviar" disabled={!draft.trim() || send.isPending || !conversation.data}>
          <Send className="size-4" aria-hidden="true" />
        </Button>
      </form>
    </div>
  )
}

function Bubble({ message }: { message: ChatMessage }) {
  if (message.role === 'event') {
    return <p className="mx-auto max-w-[90%] text-center text-xs text-subtle">{eventLabel(message.text)}</p>
  }
  const user = message.role === 'user'
  return (
    <div className={cn('flex gap-2', user && 'justify-end')}>
      {!user && (
        <span className="mt-1 grid size-7 shrink-0 place-items-center rounded-full bg-gradient-to-br from-deep-600 to-violet-600 text-white" aria-hidden="true">
          <Bot className="size-3.5" />
        </span>
      )}
      <p
        className={cn(
          'max-w-[85%] rounded-2xl px-3.5 py-2.5 text-sm whitespace-pre-line',
          user ? 'rounded-br-md bg-primary text-primary-fg' : 'rounded-bl-md bg-surface-2 text-fg',
        )}
      >
        <span className="sr-only">{user ? 'Você: ' : 'Assistente: '}</span>
        {message.text}
      </p>
    </div>
  )
}

/** Eventos internos têm texto técnico; para o usuário mostramos uma versão curta. */
function eventLabel(text: string): string {
  if (text.includes('CONFIRMOU')) return '✓ Você confirmou a ação.'
  if (text.includes('RECUSOU')) return 'Você recusou a proposta.'
  return 'Não foi possível concluir a ação.'
}

function ActionCard({ action, busy, onConfirm, onReject }: { action: PendingAction; busy: boolean; onConfirm: () => void; onReject: () => void }) {
  const s = action.summary
  const isCancel = action.type === 'CANCEL_APPOINTMENT'
  return (
    <section aria-label={isCancel ? 'Confirmar cancelamento' : 'Confirmar agendamento'} className="animate-rise rounded-2xl border border-primary/40 bg-surface p-4 shadow-[var(--shadow-soft)]">
      <p className="flex items-center gap-2 text-sm font-semibold">
        {isCancel ? <CalendarX className="size-4 text-danger" aria-hidden="true" /> : <CalendarCheck className="size-4 text-primary" aria-hidden="true" />}
        {isCancel ? 'Cancelar este agendamento?' : 'Confirmar este agendamento?'}
      </p>
      <dl className="mt-3 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-sm">
        <dt className="text-muted">Serviço</dt>
        <dd className="font-medium">{s.serviceName}</dd>
        <dt className="text-muted">Quando</dt>
        <dd className="font-medium">{capitalize(formatDateLong(localDate(s.startsAt)))}, {localTime(s.startsAt)}</dd>
        <dt className="text-muted">Profissional</dt>
        <dd>{s.professionalName}</dd>
        <dt className="text-muted">Valor</dt>
        <dd>{formatMoney(s.priceCents)}</dd>
      </dl>
      <div className="mt-4 flex gap-2">
        <Button size="sm" variant={isCancel ? 'danger' : 'primary'} loading={busy} onClick={onConfirm} className="flex-1">
          {isCancel ? 'Confirmar cancelamento' : 'Confirmar'}
        </Button>
        <Button size="sm" variant="secondary" disabled={busy} onClick={onReject} className="flex-1">
          {isCancel ? 'Manter' : 'Não, alterar'}
        </Button>
      </div>
      <p className="mt-2 text-xs text-subtle">Válido até {new Date(action.expiresAt).toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' })}.</p>
    </section>
  )
}

function OutcomeCard({ outcome, onPick }: { outcome: ActionOutcome; onPick: (text: string) => void }) {
  if (outcome.status === 'REJECTED') return null
  const ok = outcome.status === 'EXECUTED'
  return (
    <section role="status" className={cn('rounded-2xl border p-4 text-sm', ok ? 'border-success/40 bg-success-soft' : 'border-danger/30 bg-danger-soft')}>
      <p className={cn('font-semibold', ok ? 'text-success' : 'text-danger')}>{outcome.message}</p>
      {ok && outcome.appointment && (
        <p className="mt-1 text-fg">
          {outcome.appointment.service.name} com {outcome.appointment.professional.name} —{' '}
          {capitalize(formatDateLong(localDate(outcome.appointment.startsAt)))}, {localTime(outcome.appointment.startsAt)}.{' '}
          <Link to="/app/agendamentos" className="font-medium text-primary underline">Ver meus agendamentos</Link>
        </p>
      )}
      {!ok && outcome.alternatives && outcome.alternatives.length > 0 && (
        <div className="mt-3 flex flex-wrap gap-2">
          {outcome.alternatives.map((a) => (
            <button
              key={a.startsAt + a.professionalId}
              type="button"
              onClick={() => onPick(`Pode ser ${localDate(a.startsAt).split('-').reverse().slice(0, 2).join('/')} às ${localTime(a.startsAt)} com ${a.professionalName}?`)}
              className="rounded-lg border border-primary/40 bg-surface px-3 py-1.5 font-medium text-primary"
            >
              {localDate(a.startsAt).split('-').reverse().slice(0, 2).join('/')} · {localTime(a.startsAt)}
            </button>
          ))}
        </div>
      )}
    </section>
  )
}
