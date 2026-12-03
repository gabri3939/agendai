import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ExternalLink, Plus, Store } from 'lucide-react'
import { useForm } from 'react-hook-form'
import { Link, Navigate, NavLink, Outlet, useNavigate, useOutletContext, useParams } from 'react-router-dom'
import { z } from 'zod'
import { ApiError, errorMessage } from '@/api/client'
import { businessApi } from '@/api/endpoints'
import type { Business, Category } from '@/api/types'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Badge, Card, EmptyState, ErrorNotice, PageHeader, Spinner } from '@/components/ui/Card'
import { Input, Select, Textarea } from '@/components/ui/Field'
import { useToast } from '@/components/ui/Toast'
import { ME_KEY, useMe } from '@/features/auth/session'
import { cn } from '@/lib/cn'
import { CATEGORY_LABELS } from '@/lib/format'
import { optionalPhone } from '@/lib/schemas'

// ----------------------------------------------------------- lista

export function BusinessesPage() {
  const { data: me } = useMe()
  const memberships = me?.memberships ?? []
  return (
    <>
      <PageHeader
        title="Meus negócios"
        description="Negócios que você administra ou dos quais faz parte."
        action={<ButtonLink to="/app/negocios/novo" icon={<Plus className="size-4" />}>Cadastrar negócio</ButtonLink>}
      />
      {memberships.length === 0 ? (
        <Card>
          <EmptyState
            icon={<Store className="size-6" />}
            title="Você ainda não tem um negócio"
            description="Cadastre sua barbearia, salão, clínica ou atendimento autônomo e comece a receber agendamentos."
            action={<ButtonLink to="/app/negocios/novo" variant="accent">Cadastrar meu negócio</ButtonLink>}
          />
        </Card>
      ) : (
        <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {memberships.map((m) => (
            <li key={m.businessId}>
              <Link to={`/app/negocios/${m.businessId}`} className="flex items-center gap-4 rounded-[var(--radius-card)] border border-border bg-surface p-5 shadow-[var(--shadow-soft)] transition-[transform,box-shadow] hover:-translate-y-0.5 hover:shadow-[var(--shadow-lift)]">
                <span className="grid size-12 place-items-center rounded-2xl bg-gradient-to-br from-deep-600 to-violet-600 font-display text-lg font-semibold text-white" aria-hidden="true">
                  {m.businessName.slice(0, 1).toUpperCase()}
                </span>
                <div className="min-w-0">
                  <p className="truncate font-semibold">{m.businessName}</p>
                  <Badge tone={m.role === 'ADMIN' ? 'accent' : 'primary'} className="mt-1">{m.role === 'ADMIN' ? 'Administrador' : 'Profissional'}</Badge>
                </div>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </>
  )
}

// --------------------------------------------------- cadastro/edição

const STATES = 'AC AL AP AM BA CE DF ES GO MA MT MS MG PA PB PR PE PI RJ RN RS RO RR SC SP SE TO'.split(' ')

export const businessSchema = z.object({
  name: z.string().trim().min(2, 'Informe o nome.').max(120),
  category: z.enum(['BARBERSHOP', 'BEAUTY_SALON', 'CLINIC', 'AESTHETICS', 'WELLNESS', 'FREELANCER', 'OTHER']),
  description: z.string().max(2000).optional(),
  phone: optionalPhone,
  addressStreet: z.string().max(160).optional(),
  addressNumber: z.string().max(20).optional(),
  district: z.string().max(80).optional(),
  city: z.string().max(80).optional(),
  state: z.string().optional(),
  postalCode: z.string().trim().refine((v) => v === '' || /^\d{5}-?\d{3}$/.test(v), 'CEP inválido.').optional(),
})
type BusinessForm = z.input<typeof businessSchema>

export function toBusinessInput(v: z.output<typeof businessSchema>) {
  const clean = (s?: string) => (s && s.trim() ? s.trim() : null)
  return {
    name: v.name,
    category: v.category as Category,
    description: clean(v.description),
    phone: clean(v.phone),
    addressStreet: clean(v.addressStreet),
    addressNumber: clean(v.addressNumber),
    district: clean(v.district),
    city: clean(v.city),
    state: clean(v.state),
    postalCode: clean(v.postalCode),
  }
}

export function BusinessFields({ register, errors }: { register: ReturnType<typeof useForm<BusinessForm>>['register']; errors: Record<string, { message?: string } | undefined> }) {
  return (
    <div className="grid gap-4 sm:grid-cols-2">
      <Input label="Nome do negócio" error={errors.name?.message} wrapperClassName="sm:col-span-2" {...register('name')} />
      <Select label="Categoria" error={errors.category?.message} {...register('category')}>
        {Object.entries(CATEGORY_LABELS).map(([v, l]) => <option key={v} value={v}>{l}</option>)}
      </Select>
      <Input label="Telefone" type="tel" inputMode="tel" error={errors.phone?.message} {...register('phone')} />
      <Textarea label="Descrição" rows={3} maxLength={2000} wrapperClassName="sm:col-span-2" hint="Aparece na sua página pública." {...register('description')} />
      <Input label="Rua" wrapperClassName="sm:col-span-2" {...register('addressStreet')} />
      <Input label="Número" {...register('addressNumber')} />
      <Input label="Bairro" {...register('district')} />
      <Input label="Cidade" {...register('city')} />
      <Select label="Estado" {...register('state')}>
        <option value="">Selecione</option>
        {STATES.map((s) => <option key={s} value={s}>{s}</option>)}
      </Select>
      <Input label="CEP" inputMode="numeric" error={errors.postalCode?.message} {...register('postalCode')} />
    </div>
  )
}

export function CreateBusinessPage() {
  const navigate = useNavigate()
  const client = useQueryClient()
  const toast = useToast()
  const { register, handleSubmit, formState: { errors } } = useForm<BusinessForm, unknown, z.output<typeof businessSchema>>({
    resolver: zodResolver(businessSchema),
    defaultValues: { category: 'BARBERSHOP', phone: '', postalCode: '' },
  })
  const create = useMutation({
    mutationFn: (v: z.output<typeof businessSchema>) => businessApi.create(toBusinessInput(v)),
    onSuccess: async (b) => {
      await client.invalidateQueries({ queryKey: ME_KEY })
      toast.success('Negócio criado! Agora cadastre serviços e profissionais.')
      navigate(`/app/negocios/${b.id}/servicos`)
    },
  })
  return (
    <>
      <PageHeader title="Cadastrar negócio" description="Você será o administrador. Dá para editar tudo depois." />
      <Card className="max-w-3xl">
        <form noValidate onSubmit={handleSubmit((v) => create.mutate(v))} className="space-y-6 p-5 sm:p-6">
          {create.isError && <ErrorNotice message={errorMessage(create.error)} />}
          <BusinessFields register={register} errors={errors} />
          <p className="text-sm text-muted">Começamos com segunda a sexta das 9h às 18h e sábado das 9h às 13h. Você pode ajustar em Configurações.</p>
          <Button type="submit" size="lg" variant="accent" loading={create.isPending}>Criar negócio</Button>
        </form>
      </Card>
    </>
  )
}

// ---------------------------------------------------- casca do negócio

export interface BusinessContext {
  business: Business
  isAdmin: boolean
}

export function useBusinessContext() {
  return useOutletContext<BusinessContext>()
}

/** Página inicial do negócio: administrador vê o painel; profissional, a agenda. */
export function BusinessHome() {
  const { isAdmin } = useBusinessContext()
  return <Navigate to={isAdmin ? 'painel' : 'agenda'} replace />
}

export function BusinessShell() {
  const { businessId = '' } = useParams()
  const business = useQuery({ queryKey: ['business', businessId], queryFn: () => businessApi.get(businessId), retry: false })

  if (business.isPending) return <Spinner />
  if (business.isError) {
    return business.error instanceof ApiError && business.error.status === 404 ? (
      <EmptyState title="Negócio não encontrado" description="Você não tem acesso a este negócio." action={<ButtonLink to="/app/negocios" variant="secondary">Voltar</ButtonLink>} />
    ) : (
      <ErrorNotice message={errorMessage(business.error)} onRetry={() => business.refetch()} />
    )
  }

  const b = business.data
  const isAdmin = b.myRole === 'ADMIN'
  const tabs = [
    ...(isAdmin ? [{ to: 'painel', label: 'Painel' }] : []),
    { to: 'agenda', label: 'Agenda' },
    { to: 'servicos', label: 'Serviços' },
    { to: 'profissionais', label: isAdmin ? 'Profissionais' : 'Meu perfil' },
    ...(isAdmin
      ? [{ to: 'analise', label: 'Análise IA' }, { to: 'equipe', label: 'Equipe' }, { to: 'configuracoes', label: 'Configurações' }]
      : []),
  ]

  return (
    <>
      <div className="mb-5 flex flex-wrap items-center gap-3">
        <h1 className="min-w-0 truncate text-2xl font-semibold sm:text-[1.75rem]">{b.name}</h1>
        <Badge tone={isAdmin ? 'accent' : 'primary'}>{isAdmin ? 'Administrador' : 'Profissional'}</Badge>
        {b.status !== 'ACTIVE' && <Badge tone="warning">{b.status === 'PAUSED' ? 'Pausado' : 'Fechado'}</Badge>}
        <a href={`/n/${b.slug}`} target="_blank" rel="noreferrer" className="ml-auto flex items-center gap-1.5 text-sm font-medium text-primary hover:underline">
          Página pública <ExternalLink className="size-3.5" aria-hidden="true" />
        </a>
      </div>
      <nav aria-label="Seções do negócio" className="scroll-strip -mx-4 mb-6 flex gap-1 overflow-x-auto border-b border-border px-4 sm:mx-0 sm:px-0">
        {tabs.map((t) => (
          <NavLink
            key={t.to}
            to={t.to}
            className={({ isActive }) =>
              cn(
                '-mb-px shrink-0 border-b-2 px-3 py-3 text-sm font-medium transition-colors',
                isActive ? 'border-primary text-primary' : 'border-transparent text-muted hover:text-fg',
              )
            }
          >
            {t.label}
          </NavLink>
        ))}
      </nav>
      <Outlet context={{ business: b, isAdmin } satisfies BusinessContext} />
    </>
  )
}
