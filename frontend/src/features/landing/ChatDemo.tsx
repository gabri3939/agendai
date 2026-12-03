import { Bot, CalendarCheck, Check, Send } from 'lucide-react'
import { useEffect, useState } from 'react'
import { cn } from '@/lib/cn'

type Step =
  | { from: 'user'; text: string }
  | { from: 'ai'; text: string; slots?: string[]; confirm?: boolean; done?: boolean }

const SCRIPT: Step[] = [
  { from: 'user', text: 'Quero fazer um corte amanhã depois das 15h.' },
  { from: 'ai', text: 'Encontrei estes horários livres com a Ana amanhã:', slots: ['15:30', '16:00', '17:15'] },
  { from: 'user', text: 'Pode ser às 16h.' },
  { from: 'ai', text: 'Confirma este agendamento?', confirm: true },
  { from: 'user', text: 'Confirmar ✓' },
  { from: 'ai', text: 'Pronto! Seu horário está confirmado. Enviei os detalhes para você.', done: true },
]

function prefersReducedMotion() {
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
}

/**
 * DEMONSTRAÇÃO visual (roteiro fixo) de uma conversa com o assistente.
 * A parte animada é oculta para leitores de tela; um resumo textual é lido no lugar.
 */
export function ChatDemo({ className }: { className?: string }) {
  const reduced = prefersReducedMotion()
  const [count, setCount] = useState(reduced ? SCRIPT.length : 1)

  useEffect(() => {
    if (reduced) return
    const finished = count >= SCRIPT.length
    const nextIsAi = !finished && SCRIPT[count].from === 'ai'
    const timer = setTimeout(
      () => {
        setCount((c) => (c >= SCRIPT.length ? 1 : c + 1))
      },
      finished ? 4200 : nextIsAi ? 1500 : 1100,
    )
    return () => clearTimeout(timer)
  }, [count, reduced])

  const typing = !reduced && count < SCRIPT.length && SCRIPT[count].from === 'ai'

  return (
    <figure className={cn('relative', className)}>
      <figcaption className="sr-only">
        Demonstração: o cliente pede um corte para amanhã depois das 15h; o assistente mostra horários livres reais,
        pede confirmação e confirma o agendamento das 16h.
      </figcaption>
      <div aria-hidden="true" className="overflow-hidden rounded-[1.75rem] border border-border bg-surface shadow-[var(--shadow-lift)]">
        <div className="flex items-center gap-3 border-b border-border px-4 py-3">
          <span className="grid size-9 place-items-center rounded-full bg-gradient-to-br from-deep-600 to-violet-600 text-white">
            <Bot className="size-[1.1rem]" />
          </span>
          <div className="min-w-0">
            <p className="text-sm font-semibold">Assistente AgendAI</p>
            <p className="flex items-center gap-1.5 text-xs text-success">
              <span className="size-1.5 rounded-full bg-success" /> online · Barbearia do Centro
            </p>
          </div>
          <span className="ml-auto rounded-full bg-accent-soft px-2 py-0.5 text-[0.65rem] font-medium text-accent">Demonstração</span>
        </div>

        <div className="flex h-[23rem] flex-col justify-end gap-2.5 overflow-hidden bg-surface-2/50 px-4 py-4 [&>*]:shrink-0">
          {SCRIPT.slice(0, count).map((step, i) => (
            <Bubble key={`${i}-${count > i}`} step={step} />
          ))}
          {typing && (
            <div className="flex w-fit gap-1 rounded-2xl rounded-bl-md bg-surface px-3.5 py-3 shadow-[var(--shadow-soft)]">
              {[0, 1, 2].map((d) => (
                <span key={d} className="size-1.5 animate-typing rounded-full bg-subtle" style={{ animationDelay: `${d * 0.15}s` }} />
              ))}
            </div>
          )}
        </div>

        <div className="flex items-center gap-2 border-t border-border px-3 py-3">
          <div className="flex-1 rounded-full bg-surface-2 px-4 py-2.5 text-sm text-subtle">Escreva sua mensagem…</div>
          <span className="grid size-10 place-items-center rounded-full bg-primary text-primary-fg">
            <Send className="size-4" />
          </span>
        </div>
      </div>
    </figure>
  )
}

function Bubble({ step }: { step: Step }) {
  if (step.from === 'user') {
    return (
      <div className="ml-auto max-w-[82%] animate-rise rounded-2xl rounded-br-md bg-primary px-3.5 py-2.5 text-sm text-primary-fg">
        {step.text}
      </div>
    )
  }
  return (
    <div className="max-w-[88%] animate-rise space-y-2 rounded-2xl rounded-bl-md bg-surface px-3.5 py-2.5 text-sm shadow-[var(--shadow-soft)]">
      <p>{step.text}</p>
      {step.slots && (
        <div className="flex flex-wrap gap-1.5">
          {step.slots.map((s) => (
            <span
              key={s}
              className={cn(
                'rounded-lg border px-2.5 py-1 text-xs font-medium',
                s === '16:00' ? 'border-primary bg-primary/10 text-primary' : 'border-border text-muted',
              )}
            >
              {s}
            </span>
          ))}
        </div>
      )}
      {step.confirm && (
        <div className="rounded-xl border border-border bg-surface-2 p-3 text-xs">
          <p className="font-semibold text-fg">Corte masculino · 30 min</p>
          <p className="mt-0.5 text-muted">Amanhã, 16:00 · com Ana · R$ 45,00</p>
          <div className="mt-2.5 flex gap-2">
            <span className="flex-1 rounded-lg bg-primary py-1.5 text-center font-medium text-primary-fg">Confirmar</span>
            <span className="flex-1 rounded-lg border border-border py-1.5 text-center text-muted">Alterar</span>
          </div>
        </div>
      )}
      {step.done && (
        <p className="flex items-center gap-1.5 text-xs font-medium text-success">
          <CalendarCheck className="size-3.5" /> Agendamento confirmado <Check className="size-3.5" />
        </p>
      )}
    </div>
  )
}
