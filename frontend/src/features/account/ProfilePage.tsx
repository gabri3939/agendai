import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Laptop, LogOut, ShieldCheck, Smartphone } from 'lucide-react'
import { useForm } from 'react-hook-form'
import { useNavigate } from 'react-router-dom'
import { z } from 'zod'
import { ApiError, errorMessage } from '@/api/client'
import { authApi, meApi } from '@/api/endpoints'
import type { Me } from '@/api/types'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Badge, Card, CardHeader, ErrorNotice, PageHeader, Spinner } from '@/components/ui/Card'
import { Input } from '@/components/ui/Field'
import { useToast } from '@/components/ui/Toast'
import { ME_KEY, useMe } from '@/features/auth/session'
import { fullName, newPassword, optionalPhone } from '@/lib/schemas'

export function ProfilePage() {
  const { data: me } = useMe()
  if (!me) return <Spinner />
  return (
    <>
      <PageHeader
        title="Meu perfil"
        description="Seus dados, senha e dispositivos conectados."
        action={
          <ButtonLink to="/app/privacidade" variant="secondary" icon={<ShieldCheck className="size-4" aria-hidden="true" />}>
            Privacidade e meus dados
          </ButtonLink>
        }
      />
      <div className="grid gap-6 lg:grid-cols-2">
        <ProfileForm me={me} />
        <PasswordForm />
        <div className="lg:col-span-2">
          <SessionsCard />
        </div>
      </div>
    </>
  )
}

const profileSchema = z.object({ fullName, phone: optionalPhone })

function ProfileForm({ me }: { me: Me }) {
  const client = useQueryClient()
  const toast = useToast()
  const { register, handleSubmit, formState: { errors, isDirty } } = useForm<z.input<typeof profileSchema>, unknown, z.output<typeof profileSchema>>({
    resolver: zodResolver(profileSchema),
    defaultValues: { fullName: me.fullName, phone: me.phone ?? '' },
  })
  const save = useMutation({
    mutationFn: (v: z.output<typeof profileSchema>) => meApi.update({ fullName: v.fullName, phone: v.phone || null }),
    onSuccess: (updated) => {
      client.setQueryData(ME_KEY, updated)
      toast.success('Dados atualizados.')
    },
  })
  return (
    <Card>
      <CardHeader title="Dados pessoais" description={me.email} />
      <form noValidate onSubmit={handleSubmit((v) => save.mutate(v))} className="space-y-4 p-5">
        {save.isError && <ErrorNotice message={errorMessage(save.error)} />}
        <Input label="Nome completo" autoComplete="name" error={errors.fullName?.message} {...register('fullName')} />
        <Input label="Celular" type="tel" inputMode="tel" autoComplete="tel" error={errors.phone?.message} {...register('phone')} />
        <Button type="submit" loading={save.isPending} disabled={!isDirty}>Salvar</Button>
      </form>
    </Card>
  )
}

const passwordSchema = z
  .object({ current: z.string().min(1, 'Informe a senha atual.'), password: newPassword, confirm: z.string() })
  .refine((v) => v.password === v.confirm, { path: ['confirm'], message: 'As senhas não conferem.' })

function PasswordForm() {
  const toast = useToast()
  const client = useQueryClient()
  const { register, handleSubmit, reset, setError, formState: { errors } } = useForm<z.infer<typeof passwordSchema>>({
    resolver: zodResolver(passwordSchema),
  })
  const change = useMutation({
    mutationFn: (v: z.infer<typeof passwordSchema>) => meApi.changePassword(v.current, v.password),
    onSuccess: () => {
      reset()
      toast.success('Senha alterada. As outras sessões foram encerradas.')
      client.invalidateQueries({ queryKey: ['sessions'] })
    },
    onError: (e) => {
      if (e instanceof ApiError && e.code === 'INVALID_CURRENT_PASSWORD') setError('current', { message: e.message })
      else if (e instanceof ApiError && e.code === 'WEAK_PASSWORD') setError('password', { message: e.message })
    },
  })
  const fieldError = change.error instanceof ApiError && ['INVALID_CURRENT_PASSWORD', 'WEAK_PASSWORD'].includes(change.error.code)
  return (
    <Card>
      <CardHeader title="Alterar senha" description="Por segurança, pedimos a senha atual." />
      <form noValidate onSubmit={handleSubmit((v) => change.mutate(v))} className="space-y-4 p-5">
        {change.isError && !fieldError && <ErrorNotice message={errorMessage(change.error)} />}
        <Input label="Senha atual" type="password" autoComplete="current-password" error={errors.current?.message} {...register('current')} />
        <Input label="Nova senha" type="password" autoComplete="new-password" error={errors.password?.message} {...register('password')} />
        <Input label="Confirme a nova senha" type="password" autoComplete="new-password" error={errors.confirm?.message} {...register('confirm')} />
        <Button type="submit" loading={change.isPending}>Alterar senha</Button>
      </form>
    </Card>
  )
}

function describeAgent(ua: string | null): { label: string; mobile: boolean } {
  if (!ua) return { label: 'Dispositivo desconhecido', mobile: false }
  const mobile = /Android|iPhone|iPad|Mobile/i.test(ua)
  const browser = /Edg\//.test(ua) ? 'Edge' : /Chrome\//.test(ua) ? 'Chrome' : /Firefox\//.test(ua) ? 'Firefox' : /Safari\//.test(ua) ? 'Safari' : 'Navegador'
  const os = /Android/i.test(ua) ? 'Android' : /iPhone|iPad/i.test(ua) ? 'iOS' : /Windows/i.test(ua) ? 'Windows' : /Mac OS/i.test(ua) ? 'macOS' : /Linux/i.test(ua) ? 'Linux' : ''
  return { label: [browser, os].filter(Boolean).join(' · '), mobile }
}

function SessionsCard() {
  const client = useQueryClient()
  const toast = useToast()
  const navigate = useNavigate()
  const sessions = useQuery({ queryKey: ['sessions'], queryFn: meApi.sessions })
  const revoke = useMutation({
    mutationFn: meApi.revokeSession,
    onSuccess: () => {
      toast.success('Sessão encerrada.')
      client.invalidateQueries({ queryKey: ['sessions'] })
    },
    onError: (e) => toast.error(errorMessage(e)),
  })
  const logoutAll = useMutation({
    mutationFn: authApi.logoutAll,
    onSettled: () => {
      client.clear()
      client.setQueryData(ME_KEY, null)
      navigate('/entrar', { replace: true })
    },
  })
  const fmt = (iso: string) => new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(iso))

  return (
    <Card>
      <CardHeader
        title="Dispositivos conectados"
        description="Encerre sessões que você não reconhece."
        action={<Button size="sm" variant="danger" loading={logoutAll.isPending} onClick={() => logoutAll.mutate()} icon={<LogOut className="size-4" />}>Sair de todos</Button>}
      />
      {sessions.isPending && <Spinner />}
      {sessions.isError && <div className="p-5"><ErrorNotice message={errorMessage(sessions.error)} /></div>}
      {sessions.data && (
        <ul className="divide-y divide-border">
          {sessions.data.map((s) => {
            const agent = describeAgent(s.userAgent)
            const Icon = agent.mobile ? Smartphone : Laptop
            return (
              <li key={s.id} className="flex flex-wrap items-center gap-4 px-5 py-4">
                <span className="grid size-10 place-items-center rounded-xl bg-surface-2 text-muted"><Icon className="size-5" aria-hidden="true" /></span>
                <div className="min-w-0 flex-1">
                  <p className="flex flex-wrap items-center gap-2 text-sm font-medium">
                    {agent.label} {s.current && <Badge tone="success">Este dispositivo</Badge>}
                  </p>
                  <p className="text-xs text-subtle">Entrou em {fmt(s.startedAt)} · último uso {fmt(s.lastActivityAt)}</p>
                </div>
                {!s.current && (
                  <Button size="sm" variant="ghost" loading={revoke.isPending && revoke.variables === s.id} onClick={() => revoke.mutate(s.id)}>
                    Encerrar
                  </Button>
                )}
              </li>
            )
          })}
        </ul>
      )}
    </Card>
  )
}
