import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { MailCheck } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { z } from 'zod'
import { ApiError, errorMessage } from '@/api/client'
import { authApi, businessApi } from '@/api/endpoints'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Spinner } from '@/components/ui/Card'
import { Input } from '@/components/ui/Field'
import { useToast } from '@/components/ui/Toast'
import { email as emailSchema, loginSchema, registerSchema, resetSchema, type LoginForm, type RegisterForm } from '@/lib/schemas'
import { AuthLayout, Notice, useHashToken } from './AuthLayout'
import { ME_KEY, safeNext, useMe } from './session'

// ------------------------------------------------------------------ login

export function LoginPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const client = useQueryClient()
  const [unverifiedEmail, setUnverifiedEmail] = useState<string | null>(null)
  const { register, handleSubmit, formState: { errors } } = useForm<LoginForm>({ resolver: zodResolver(loginSchema) })

  const login = useMutation({
    mutationFn: (v: LoginForm) => authApi.login(v.email, v.password),
    onSuccess: (me) => {
      client.setQueryData(ME_KEY, me)
      navigate(safeNext(params.get('next')), { replace: true })
    },
    onError: (e, v) => setUnverifiedEmail(e instanceof ApiError && e.code === 'EMAIL_NOT_VERIFIED' ? v.email : null),
  })

  return (
    <AuthLayout title="Entrar" subtitle={<>Ainda não tem conta? <Link to="/cadastro" className="font-medium text-primary hover:underline">Criar conta</Link></>}>
      <form noValidate onSubmit={handleSubmit((v) => login.mutate(v))} className="space-y-4">
        {login.isError && !unverifiedEmail && <Notice tone="danger">{errorMessage(login.error)}</Notice>}
        {unverifiedEmail && <ResendVerification email={unverifiedEmail} />}
        <Input label="E-mail" type="email" autoComplete="email" inputMode="email" error={errors.email?.message} {...register('email')} />
        <Input label="Senha" type="password" autoComplete="current-password" error={errors.password?.message} {...register('password')} />
        <div className="flex justify-end">
          <Link to="/esqueci-senha" className="text-sm font-medium text-primary hover:underline">
            Esqueci minha senha
          </Link>
        </div>
        <Button type="submit" size="lg" className="w-full" loading={login.isPending}>
          Entrar
        </Button>
      </form>
    </AuthLayout>
  )
}

function ResendVerification({ email }: { email: string }) {
  const resend = useMutation({ mutationFn: () => authApi.resendVerification(email) })
  return (
    <Notice tone="info">
      Confirme seu e-mail para entrar.{' '}
      {resend.isSuccess ? (
        <strong>Enviamos um novo link.</strong>
      ) : (
        <button type="button" className="font-medium text-primary underline" onClick={() => resend.mutate()} disabled={resend.isPending}>
          Reenviar link de confirmação
        </button>
      )}
    </Notice>
  )
}

// --------------------------------------------------------------- cadastro

export function RegisterPage() {
  const [sentTo, setSentTo] = useState<string | null>(null)
  const { register, handleSubmit, setError, formState: { errors } } = useForm<RegisterForm>({
    resolver: zodResolver(registerSchema),
    defaultValues: { phone: '', acceptTerms: false },
  })

  const signup = useMutation({
    mutationFn: (v: z.output<typeof registerSchema>) =>
      authApi.register({ email: v.email, password: v.password, fullName: v.fullName, phone: v.phone || undefined, acceptTerms: v.acceptTerms }),
    onSuccess: (_, v) => setSentTo(v.email),
    onError: (e) => {
      if (e instanceof ApiError && e.code === 'WEAK_PASSWORD') setError('password', { message: e.message })
    },
  })

  if (sentTo) {
    return (
      <AuthLayout title="Confira seu e-mail">
        <div className="space-y-5 text-center">
          <span className="mx-auto grid size-14 place-items-center rounded-2xl bg-success-soft text-success">
            <MailCheck className="size-7" aria-hidden="true" />
          </span>
          <p className="text-muted">
            Se o e-mail <strong className="text-fg">{sentTo}</strong> puder ser usado, você receberá um link para confirmar o
            cadastro. O link vale por 24 horas.
          </p>
          <ButtonLink to="/entrar" variant="secondary" className="w-full">
            Ir para o login
          </ButtonLink>
        </div>
      </AuthLayout>
    )
  }

  return (
    <AuthLayout title="Criar conta" subtitle={<>Já tem conta? <Link to="/entrar" className="font-medium text-primary hover:underline">Entrar</Link></>}>
      <form noValidate onSubmit={handleSubmit((v) => signup.mutate(v as unknown as z.output<typeof registerSchema>))} className="space-y-4">
        {signup.isError && !(signup.error instanceof ApiError && signup.error.code === 'WEAK_PASSWORD') && (
          <Notice tone="danger">{errorMessage(signup.error)}</Notice>
        )}
        <Input label="Nome completo" autoComplete="name" error={errors.fullName?.message} {...register('fullName')} />
        <Input label="E-mail" type="email" autoComplete="email" inputMode="email" error={errors.email?.message} {...register('email')} />
        <Input
          label="Celular (opcional)"
          type="tel"
          autoComplete="tel"
          inputMode="tel"
          placeholder="(11) 99999-8888"
          error={errors.phone?.message}
          {...register('phone')}
        />
        <Input
          label="Senha"
          type="password"
          autoComplete="new-password"
          hint="Mínimo de 10 caracteres. Uma frase fácil de lembrar é uma ótima senha."
          error={errors.password?.message}
          {...register('password')}
        />
        <Input label="Confirme a senha" type="password" autoComplete="new-password" error={errors.confirm?.message} {...register('confirm')} />
        <div>
          <label className="flex items-start gap-3 text-sm text-muted">
            <input
              type="checkbox"
              className="mt-0.5 size-5 shrink-0 rounded border-border accent-[var(--color-primary)]"
              aria-invalid={errors.acceptTerms ? true : undefined}
              aria-describedby={errors.acceptTerms ? 'aceite-erro' : undefined}
              {...register('acceptTerms')}
            />
            <span>
              Li e aceito os{' '}
              <Link to="/termos" target="_blank" rel="noopener" className="font-medium text-primary underline underline-offset-2">
                Termos de Uso<span className="sr-only"> (abre em nova aba)</span>
              </Link>{' '}
              e a{' '}
              <Link to="/privacidade" target="_blank" rel="noopener" className="font-medium text-primary underline underline-offset-2">
                Política de Privacidade<span className="sr-only"> (abre em nova aba)</span>
              </Link>
              .
            </span>
          </label>
          {errors.acceptTerms && (
            <p id="aceite-erro" role="alert" className="mt-1.5 text-sm text-danger">
              {errors.acceptTerms.message}
            </p>
          )}
        </div>
        <Button type="submit" size="lg" variant="accent" className="w-full" loading={signup.isPending}>
          Criar conta
        </Button>
      </form>
    </AuthLayout>
  )
}

// ---------------------------------------------------- verificação de e-mail

export function VerifyEmailPage() {
  const token = useHashToken()
  const verify = useMutation({ mutationFn: (t: string) => authApi.verifyEmail(t) })
  const started = useRef(false)

  useEffect(() => {
    if (token && !started.current) {
      started.current = true
      verify.mutate(token)
    }
  }, [token, verify])

  return (
    <AuthLayout title="Confirmação de e-mail">
      {!token && <Notice tone="danger">Link inválido. Abra o link exatamente como recebido no e-mail.</Notice>}
      {verify.isPending && <Spinner label="Confirmando…" />}
      {verify.isSuccess && (
        <div className="space-y-5">
          <Notice tone="success">E-mail confirmado! Sua conta está ativa.</Notice>
          <ButtonLink to="/entrar" className="w-full">Entrar</ButtonLink>
        </div>
      )}
      {verify.isError && (
        <div className="space-y-5">
          <Notice tone="danger">{errorMessage(verify.error)}</Notice>
          <ButtonLink to="/entrar" variant="secondary" className="w-full">Ir para o login (reenviar link)</ButtonLink>
        </div>
      )}
    </AuthLayout>
  )
}

// ---------------------------------------------------- recuperação de senha

export function ForgotPasswordPage() {
  const schema = z.object({ email: emailSchema })
  const { register, handleSubmit, formState: { errors } } = useForm<{ email: string }>({ resolver: zodResolver(schema) })
  const forgot = useMutation({ mutationFn: (v: { email: string }) => authApi.forgotPassword(v.email) })

  return (
    <AuthLayout title="Esqueci minha senha" subtitle="Enviaremos um link para você criar uma nova senha.">
      {forgot.isSuccess ? (
        <div className="space-y-5">
          <Notice tone="success">{forgot.data.message} O link vale por 30 minutos.</Notice>
          <ButtonLink to="/entrar" variant="secondary" className="w-full">Voltar ao login</ButtonLink>
        </div>
      ) : (
        <form noValidate onSubmit={handleSubmit((v) => forgot.mutate(v))} className="space-y-4">
          {forgot.isError && <Notice tone="danger">{errorMessage(forgot.error)}</Notice>}
          <Input label="E-mail" type="email" autoComplete="email" inputMode="email" error={errors.email?.message} {...register('email')} />
          <Button type="submit" size="lg" className="w-full" loading={forgot.isPending}>
            Enviar link
          </Button>
          <Link to="/entrar" className="block text-center text-sm text-muted hover:text-fg">Voltar ao login</Link>
        </form>
      )}
    </AuthLayout>
  )
}

export function ResetPasswordPage() {
  const token = useHashToken()
  const client = useQueryClient()
  const { register, handleSubmit, setError, formState: { errors } } = useForm<{ password: string; confirm: string }>({
    resolver: zodResolver(resetSchema),
  })
  const reset = useMutation({
    mutationFn: (v: { password: string }) => authApi.resetPassword(token ?? '', v.password),
    onSuccess: () => client.setQueryData(ME_KEY, null),
    onError: (e) => {
      if (e instanceof ApiError && e.code === 'WEAK_PASSWORD') setError('password', { message: e.message })
    },
  })

  return (
    <AuthLayout title="Nova senha" subtitle="Por segurança, todas as suas sessões serão encerradas.">
      {!token ? (
        <div className="space-y-5">
          <Notice tone="danger">Link inválido. Solicite um novo.</Notice>
          <ButtonLink to="/esqueci-senha" variant="secondary" className="w-full">Solicitar novo link</ButtonLink>
        </div>
      ) : reset.isSuccess ? (
        <div className="space-y-5">
          <Notice tone="success">Senha alterada! Entre com a nova senha.</Notice>
          <ButtonLink to="/entrar" className="w-full">Entrar</ButtonLink>
        </div>
      ) : (
        <form noValidate onSubmit={handleSubmit((v) => reset.mutate(v))} className="space-y-4">
          {reset.isError && !(reset.error instanceof ApiError && reset.error.code === 'WEAK_PASSWORD') && (
            <Notice tone="danger">
              {errorMessage(reset.error)} <Link to="/esqueci-senha" className="underline">Solicitar novo link</Link>
            </Notice>
          )}
          <Input label="Nova senha" type="password" autoComplete="new-password" error={errors.password?.message} {...register('password')} />
          <Input label="Confirme a nova senha" type="password" autoComplete="new-password" error={errors.confirm?.message} {...register('confirm')} />
          <Button type="submit" size="lg" className="w-full" loading={reset.isPending}>
            Salvar nova senha
          </Button>
        </form>
      )}
    </AuthLayout>
  )
}

// -------------------------------------------------------------- convites

export function InvitePage() {
  const token = useHashToken()
  const { data: me } = useMe()
  const client = useQueryClient()
  const navigate = useNavigate()
  const toast = useToast()
  const accept = useMutation({
    mutationFn: () => businessApi.acceptInvitation(token ?? ''),
    onSuccess: async (r) => {
      await client.invalidateQueries({ queryKey: ME_KEY })
      toast.success(`Você agora faz parte de ${r.businessName}.`)
      navigate(`/app/negocios/${r.businessId}`, { replace: true })
    },
  })

  return (
    <AuthLayout title="Convite para equipe" subtitle={me ? <>Conectado como <strong>{me.email}</strong></> : undefined}>
      {!token ? (
        <Notice tone="danger">Link de convite inválido. Abra o link exatamente como recebido no e-mail.</Notice>
      ) : (
        <div className="space-y-5">
          <p className="text-sm text-muted">
            O convite só pode ser aceito pela conta com o <strong className="text-fg">mesmo e-mail</strong> que foi convidado.
          </p>
          {accept.isError && <Notice tone="danger">{errorMessage(accept.error)}</Notice>}
          <Button size="lg" className="w-full" loading={accept.isPending} onClick={() => accept.mutate()}>
            Aceitar convite
          </Button>
        </div>
      )}
    </AuthLayout>
  )
}
