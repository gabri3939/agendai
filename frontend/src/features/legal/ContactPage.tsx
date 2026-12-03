import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { CircleCheck, Mail, ShieldCheck } from 'lucide-react'
import { useEffect, useRef } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useSearchParams } from 'react-router-dom'
import { errorMessage } from '@/api/client'
import { contactApi, type ContactSubject } from '@/api/endpoints'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { Input, Select, Textarea } from '@/components/ui/Field'
import { Notice } from '@/features/auth/AuthLayout'
import { useMe } from '@/features/auth/session'
import { contactSchema, type ContactForm } from '@/lib/schemas'

const SUBJECTS: Array<{ value: ContactSubject; label: string }> = [
  { value: 'DUVIDA', label: 'Dúvida sobre o AgendAI' },
  { value: 'SUPORTE', label: 'Suporte e acessibilidade' },
  { value: 'PRIVACIDADE', label: 'Privacidade e proteção de dados' },
  { value: 'DIREITOS_TITULAR', label: 'Direitos do titular (LGPD)' },
  { value: 'OUTRO', label: 'Outro assunto' },
]

function isSubject(value: string | null): value is ContactSubject {
  return SUBJECTS.some((s) => s.value === value)
}

export function ContactPage() {
  const { data: me } = useMe()
  const [params] = useSearchParams()
  const initialSubject = params.get('assunto')
  const { register, handleSubmit, reset, watch, formState: { errors } } = useForm<ContactForm>({
    resolver: zodResolver(contactSchema),
    defaultValues: { name: '', email: '', subject: isSubject(initialSubject) ? initialSubject : 'DUVIDA', message: '' },
  })
  const filled = useRef(false)

  useEffect(() => {
    document.title = 'Contato | AgendAI'
    return () => {
      document.title = 'AgendAI | Agendamento inteligente'
    }
  }, [])

  // Com login, nome e e-mail já vêm preenchidos (e podem ser alterados).
  useEffect(() => {
    if (me && !filled.current) {
      filled.current = true
      reset((v) => ({ ...v, name: me.fullName, email: me.email }))
    }
  }, [me, reset])

  const send = useMutation({ mutationFn: (v: ContactForm) => contactApi.send(v) })
  const subject = watch('subject')
  const messageLength = watch('message')?.length ?? 0

  return (
    <div className="mx-auto max-w-6xl px-4 py-10 sm:px-6 sm:py-14">
      <div className="grid gap-10 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)]">
        <div>
          <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">Fale com a gente</h1>
          <p className="mt-4 text-base text-muted">
            Tire dúvidas, peça ajuda, relate um problema de acessibilidade ou faça um pedido sobre os seus dados pessoais.
          </p>
          <ul className="mt-8 space-y-5">
            <li className="flex gap-4">
              <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent-soft text-accent">
                <Mail className="size-5" aria-hidden="true" />
              </span>
              <div>
                <p className="font-semibold">Resposta por e-mail</p>
                <p className="mt-1 text-sm text-muted">Respondemos no e-mail que você informar. Guarde o número de protocolo.</p>
              </div>
            </li>
            <li className="flex gap-4">
              <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent-soft text-accent">
                <ShieldCheck className="size-5" aria-hidden="true" />
              </span>
              <div>
                <p className="font-semibold">Pedidos sobre dados pessoais</p>
                <p className="mt-1 text-sm text-muted">
                  Com a conta logada, você pode baixar seus dados, corrigir o perfil e excluir a conta em{' '}
                  <Link to="/app/privacidade" className="font-medium text-primary underline underline-offset-2">Privacidade e meus dados</Link>.
                  Para outros pedidos, use este formulário. O prazo de resposta é de até 15 dias.
                </p>
              </div>
            </li>
          </ul>
        </div>

        <Card className="p-5 sm:p-7">
          {send.isSuccess ? (
            <div role="status" className="space-y-4 py-6 text-center">
              <span className="mx-auto grid size-14 place-items-center rounded-2xl bg-success-soft text-success">
                <CircleCheck className="size-7" aria-hidden="true" />
              </span>
              <h2 className="text-xl font-semibold">Mensagem enviada</h2>
              <p className="text-muted">
                Protocolo <strong className="font-mono text-fg">{send.data.protocol}</strong>. Responderemos no e-mail informado.
              </p>
              <Button variant="secondary" onClick={() => { send.reset(); reset((v) => ({ ...v, message: '' })) }}>
                Enviar outra mensagem
              </Button>
            </div>
          ) : (
            <form noValidate onSubmit={handleSubmit((v) => send.mutate(v))} className="space-y-4">
              <h2 className="text-lg font-semibold">Enviar mensagem</h2>
              {send.isError && <Notice tone="danger">{errorMessage(send.error)}</Notice>}
              <div className="grid gap-4 sm:grid-cols-2">
                <Input label="Nome" autoComplete="name" error={errors.name?.message} {...register('name')} />
                <Input label="E-mail" type="email" autoComplete="email" inputMode="email" error={errors.email?.message} {...register('email')} />
              </div>
              <Select label="Assunto" error={errors.subject?.message} {...register('subject')}>
                {SUBJECTS.map((s) => (
                  <option key={s.value} value={s.value}>{s.label}</option>
                ))}
              </Select>
              <Textarea
                label="Mensagem"
                rows={6}
                maxLength={2000}
                error={errors.message?.message}
                hint={
                  subject === 'DIREITOS_TITULAR'
                    ? `Diga qual direito quer exercer (acesso, correção, eliminação, portabilidade, informação ou oposição). ${messageLength}/2000`
                    : `${messageLength}/2000 caracteres`
                }
                {...register('message')}
              />
              <p className="text-xs text-subtle">
                Usamos nome, e-mail e mensagem só para responder ao seu contato, como explica a{' '}
                <Link to="/privacidade" className="text-primary underline underline-offset-2">Política de Privacidade</Link>.
              </p>
              <Button type="submit" className="w-full sm:w-auto" loading={send.isPending}>
                Enviar mensagem
              </Button>
            </form>
          )}
        </Card>
      </div>
    </div>
  )
}
