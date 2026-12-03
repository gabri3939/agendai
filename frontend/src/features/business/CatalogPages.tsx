import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Clock, Pencil, Plus, Scissors, UserPlus, Users } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { errorMessage } from '@/api/client'
import { businessApi, catalogApi } from '@/api/endpoints'
import type { Professional, Service } from '@/api/types'
import { Button } from '@/components/ui/Button'
import { Badge, Card, CardHeader, EmptyState, ErrorNotice, Spinner } from '@/components/ui/Card'
import { Input, Textarea } from '@/components/ui/Field'
import { Dialog } from '@/components/ui/Dialog'
import { useToast } from '@/components/ui/Toast'
import { cn } from '@/lib/cn'
import { centsToInput, formatDuration, formatMoney, parseMoneyToCents } from '@/lib/format'
import { email } from '@/lib/schemas'
import { useBusinessContext } from './BusinessPages'
import { WeekHoursEditor } from './WeekHoursEditor'

// ================================================================ serviços

const serviceSchema = z.object({
  name: z.string().trim().min(2, 'Informe o nome.').max(120),
  description: z.string().max(1000).optional(),
  category: z.string().max(60).optional(),
  price: z.string().refine((v) => parseMoneyToCents(v) !== null, 'Valor inválido. Ex.: 45,00'),
  durationMinutes: z.coerce.number().int().min(5, 'Mínimo de 5 min.').max(600).refine((v) => v % 5 === 0, 'Use múltiplos de 5.'),
  bufferMinutes: z.coerce.number().int().min(0).max(240).refine((v) => v % 5 === 0, 'Use múltiplos de 5.'),
  active: z.boolean(),
})
type ServiceForm = z.input<typeof serviceSchema>

export function ServicesPage() {
  const { business, isAdmin } = useBusinessContext()
  const [editing, setEditing] = useState<Service | 'new' | null>(null)
  const services = useQuery({ queryKey: ['services', business.id], queryFn: () => catalogApi.services(business.id) })
  const pros = useQuery({ queryKey: ['professionals', business.id], queryFn: () => catalogApi.professionals(business.id) })

  return (
    <Card>
      <CardHeader
        title="Serviços"
        description="Preço e duração são definidos aqui. O cliente nunca altera esses valores."
        action={isAdmin && <Button size="sm" icon={<Plus className="size-4" />} onClick={() => setEditing('new')}>Novo serviço</Button>}
      />
      {services.isPending && <Spinner />}
      {services.isError && <div className="p-5"><ErrorNotice message={errorMessage(services.error)} onRetry={() => services.refetch()} /></div>}
      {services.data?.length === 0 && (
        <EmptyState icon={<Scissors className="size-6" />} title="Nenhum serviço cadastrado" description="Cadastre o primeiro serviço para começar a receber agendamentos." action={isAdmin && <Button onClick={() => setEditing('new')}>Cadastrar serviço</Button>} />
      )}
      {services.data && services.data.length > 0 && (
        <ul className="divide-y divide-border">
          {services.data.map((s) => (
            <li key={s.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-5 py-4">
              <div className="min-w-0 flex-1">
                <p className="flex flex-wrap items-center gap-2 font-medium">
                  {s.name} {!s.active && <Badge>Inativo</Badge>}
                </p>
                <p className="mt-0.5 flex flex-wrap items-center gap-x-3 text-sm text-muted">
                  <span className="flex items-center gap-1"><Clock className="size-3.5" aria-hidden="true" /> {formatDuration(s.durationMinutes)}{s.bufferMinutes > 0 && ` + ${s.bufferMinutes} min de intervalo`}</span>
                  <span className="flex items-center gap-1"><Users className="size-3.5" aria-hidden="true" /> {s.professionalIds.length} profissional(is)</span>
                </p>
              </div>
              <span className="font-semibold tabular-nums">{formatMoney(s.priceCents)}</span>
              {isAdmin && (
                <Button size="sm" variant="ghost" icon={<Pencil className="size-4" />} onClick={() => setEditing(s)} aria-label={`Editar ${s.name}`}>
                  Editar
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      {editing && <ServiceDialog businessId={business.id} service={editing === 'new' ? null : editing} professionals={pros.data ?? []} onClose={() => setEditing(null)} />}
    </Card>
  )
}

function ServiceDialog({ businessId, service, professionals, onClose }: { businessId: string; service: Service | null; professionals: Professional[]; onClose: () => void }) {
  const client = useQueryClient()
  const toast = useToast()
  const [selectedPros, setSelectedPros] = useState<string[]>(service?.professionalIds ?? [])
  const { register, handleSubmit, formState: { errors } } = useForm<ServiceForm, unknown, z.output<typeof serviceSchema>>({
    resolver: zodResolver(serviceSchema),
    defaultValues: {
      name: service?.name ?? '',
      description: service?.description ?? '',
      category: service?.category ?? '',
      price: service ? centsToInput(service.priceCents) : '',
      durationMinutes: service?.durationMinutes ?? 30,
      bufferMinutes: service?.bufferMinutes ?? 0,
      active: service?.active ?? true,
    },
  })
  const save = useMutation({
    mutationFn: (v: z.output<typeof serviceSchema>) => {
      const body = {
        name: v.name,
        description: v.description?.trim() || null,
        category: v.category?.trim() || null,
        priceCents: parseMoneyToCents(v.price)!,
        durationMinutes: v.durationMinutes,
        bufferMinutes: v.bufferMinutes,
        active: v.active,
        professionalIds: selectedPros,
      }
      return service ? catalogApi.updateService(businessId, service.id, body) : catalogApi.createService(businessId, body)
    },
    onSuccess: () => {
      toast.success(service ? 'Serviço atualizado.' : 'Serviço criado.')
      client.invalidateQueries({ queryKey: ['services', businessId] })
      client.invalidateQueries({ queryKey: ['professionals', businessId] })
      onClose()
    },
  })
  return (
    <Dialog
      open
      onClose={onClose}
      size="lg"
      title={service ? 'Editar serviço' : 'Novo serviço'}
      footer={
        <>
          <Button variant="secondary" onClick={onClose}>Cancelar</Button>
          <Button type="submit" form="service-form" loading={save.isPending}>Salvar</Button>
        </>
      }
    >
      <form id="service-form" noValidate onSubmit={handleSubmit((v) => save.mutate(v))} className="grid gap-4 sm:grid-cols-2">
        {save.isError && <div className="sm:col-span-2"><ErrorNotice message={errorMessage(save.error)} /></div>}
        <Input label="Nome" error={errors.name?.message} wrapperClassName="sm:col-span-2" {...register('name')} />
        <Input label="Preço (R$)" inputMode="decimal" placeholder="45,00" error={errors.price?.message} {...register('price')} />
        <Input label="Categoria" placeholder="Ex.: Cabelo" {...register('category')} />
        <Input label="Duração (min)" type="number" inputMode="numeric" step={5} min={5} error={errors.durationMinutes?.message} {...register('durationMinutes')} />
        <Input label="Intervalo após (min)" type="number" inputMode="numeric" step={5} min={0} hint="Tempo de preparo entre atendimentos." error={errors.bufferMinutes?.message} {...register('bufferMinutes')} />
        <Textarea label="Descrição" rows={2} maxLength={1000} wrapperClassName="sm:col-span-2" {...register('description')} />
        <label className="flex items-center gap-3 sm:col-span-2">
          <input type="checkbox" className="size-4 accent-[var(--color-primary)]" {...register('active')} />
          <span className="text-sm">Disponível para agendamento</span>
        </label>
        {professionals.length > 0 && (
          <fieldset className="sm:col-span-2">
            <legend className="mb-2 text-sm font-medium">Quem realiza este serviço</legend>
            <div className="flex flex-wrap gap-2">
              {professionals.map((p) => {
                const on = selectedPros.includes(p.id)
                return (
                  <button
                    key={p.id}
                    type="button"
                    aria-pressed={on}
                    onClick={() => setSelectedPros((list) => (on ? list.filter((x) => x !== p.id) : [...list, p.id]))}
                    className={cn('rounded-full border px-3.5 py-2 text-sm', on ? 'border-primary bg-primary/10 text-primary' : 'border-border text-muted')}
                  >
                    {p.name}
                  </button>
                )
              })}
            </div>
          </fieldset>
        )}
      </form>
    </Dialog>
  )
}

// =========================================================== profissionais

export function ProfessionalsPage() {
  const { business, isAdmin } = useBusinessContext()
  const [creating, setCreating] = useState(false)
  const [openId, setOpenId] = useState<string | null>(null)
  const pros = useQuery({ queryKey: ['professionals', business.id], queryFn: () => catalogApi.professionals(business.id) })
  const visible = (pros.data ?? []).filter((p) => isAdmin || p.isMe)
  const open = visible.find((p) => p.id === openId) ?? (!isAdmin ? visible[0] : undefined)

  if (pros.isPending) return <Spinner />
  if (pros.isError) return <ErrorNotice message={errorMessage(pros.error)} onRetry={() => pros.refetch()} />

  if (!isAdmin) {
    return open ? <ProfessionalEditor businessId={business.id} professional={open} isAdmin={false} /> : (
      <Card><EmptyState title="Perfil não vinculado" description="Seu acesso a este negócio não está vinculado a um perfil de profissional." /></Card>
    )
  }

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-[20rem_minmax(0,1fr)]">
      <Card className="h-fit">
        <CardHeader title="Profissionais" action={<Button size="sm" icon={<Plus className="size-4" />} onClick={() => setCreating(true)}>Novo</Button>} />
        {visible.length === 0 ? (
          <EmptyState icon={<Users className="size-6" />} title="Nenhum profissional" description="Cadastre quem atende no seu negócio." />
        ) : (
          <ul className="p-2">
            {visible.map((p) => (
              <li key={p.id}>
                <button
                  type="button"
                  onClick={() => setOpenId(p.id)}
                  aria-current={open?.id === p.id}
                  className={cn('flex w-full items-center gap-3 rounded-xl px-3 py-2.5 text-left', open?.id === p.id ? 'bg-primary/10' : 'hover:bg-surface-2')}
                >
                  <span className="grid size-9 place-items-center rounded-full bg-accent-soft text-sm font-semibold text-accent" aria-hidden="true">{p.name.slice(0, 1)}</span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-medium">{p.name}</span>
                    <span className="block truncate text-xs text-subtle">{p.specialty ?? 'Sem especialidade'}</span>
                  </span>
                  {!p.active && <Badge>Inativo</Badge>}
                </button>
              </li>
            ))}
          </ul>
        )}
      </Card>
      {open ? (
        <ProfessionalEditor key={open.id} businessId={business.id} professional={open} isAdmin />
      ) : (
        <Card className="hidden lg:block"><EmptyState title="Selecione um profissional" description="Edite perfil, serviços e expediente." /></Card>
      )}
      {creating && <CreateProfessionalDialog businessId={business.id} onClose={(id) => { setCreating(false); if (id) setOpenId(id) }} />}
    </div>
  )
}

const proSchema = z.object({
  name: z.string().trim().min(2, 'Informe o nome.').max(120),
  specialty: z.string().max(120).optional(),
  bio: z.string().max(1000).optional(),
})

function CreateProfessionalDialog({ businessId, onClose }: { businessId: string; onClose: (createdId?: string) => void }) {
  const client = useQueryClient()
  const { register, handleSubmit, formState: { errors } } = useForm<z.infer<typeof proSchema>>({ resolver: zodResolver(proSchema) })
  const create = useMutation({
    mutationFn: (v: z.infer<typeof proSchema>) => catalogApi.createProfessional(businessId, { name: v.name, specialty: v.specialty || null, bio: v.bio || null }),
    onSuccess: (p) => {
      client.invalidateQueries({ queryKey: ['professionals', businessId] })
      onClose(p.id)
    },
  })
  return (
    <Dialog open onClose={() => onClose()} title="Novo profissional" footer={<><Button variant="secondary" onClick={() => onClose()}>Cancelar</Button><Button type="submit" form="pro-form" loading={create.isPending}>Criar</Button></>}>
      <form id="pro-form" noValidate onSubmit={handleSubmit((v) => create.mutate(v))} className="space-y-4">
        {create.isError && <ErrorNotice message={errorMessage(create.error)} />}
        <Input label="Nome" error={errors.name?.message} {...register('name')} />
        <Input label="Especialidade" placeholder="Ex.: Barbeiro, Esteticista" {...register('specialty')} />
        <Textarea label="Apresentação" rows={3} maxLength={1000} {...register('bio')} />
      </form>
    </Dialog>
  )
}

function ProfessionalEditor({ businessId, professional: p, isAdmin }: { businessId: string; professional: Professional; isAdmin: boolean }) {
  const client = useQueryClient()
  const toast = useToast()
  const services = useQuery({ queryKey: ['services', businessId], queryFn: () => catalogApi.services(businessId) })
  const hours = useQuery({ queryKey: ['pro-hours', businessId, p.id], queryFn: () => catalogApi.professionalHours(businessId, p.id) })
  const [offered, setOffered] = useState<string[]>(p.serviceIds)
  const [inviteEmail, setInviteEmail] = useState('')

  const { register, handleSubmit, formState: { errors, isDirty } } = useForm<z.infer<typeof proSchema> & { active: boolean }>({
    resolver: zodResolver(proSchema.extend({ active: z.boolean() })),
    defaultValues: { name: p.name, specialty: p.specialty ?? '', bio: p.bio ?? '', active: p.active },
  })
  const refresh = () => client.invalidateQueries({ queryKey: ['professionals', businessId] })

  const saveProfile = useMutation({
    mutationFn: (v: z.infer<typeof proSchema> & { active: boolean }) =>
      catalogApi.updateProfessional(businessId, p.id, { name: v.name, specialty: v.specialty || null, bio: v.bio || null, active: isAdmin ? v.active : p.active }),
    onSuccess: () => { toast.success('Perfil salvo.'); refresh() },
    onError: (e) => toast.error(errorMessage(e)),
  })
  const saveServices = useMutation({
    mutationFn: () => catalogApi.setProfessionalServices(businessId, p.id, offered),
    onSuccess: () => { toast.success('Serviços atualizados.'); refresh(); client.invalidateQueries({ queryKey: ['services', businessId] }) },
    onError: (e) => toast.error(errorMessage(e)),
  })
  const saveHours = useMutation({
    mutationFn: (ranges: Parameters<typeof catalogApi.replaceProfessionalHours>[2]) => catalogApi.replaceProfessionalHours(businessId, p.id, ranges),
    onSuccess: (data) => { toast.success('Expediente salvo.'); client.setQueryData(['pro-hours', businessId, p.id], data) },
    onError: (e) => toast.error(errorMessage(e)),
  })
  const invite = useMutation({
    mutationFn: () => businessApi.invite(businessId, { email: email.parse(inviteEmail), role: 'PROFESSIONAL', professionalId: p.id }),
    onSuccess: () => { toast.success('Convite enviado. O vínculo é feito quando a pessoa aceitar.'); setInviteEmail('') },
    onError: (e) => toast.error(e instanceof z.ZodError ? 'E-mail inválido.' : errorMessage(e)),
  })

  return (
    <div className="space-y-6">
      <Card>
        <CardHeader title={p.isMe ? 'Meu perfil profissional' : p.name} description={p.hasAccount ? 'Conta vinculada' : 'Sem conta vinculada'} />
        <form noValidate onSubmit={handleSubmit((v) => saveProfile.mutate(v))} className="grid gap-4 p-5 sm:grid-cols-2">
          <Input label="Nome" error={errors.name?.message} {...register('name')} />
          <Input label="Especialidade" {...register('specialty')} />
          <Textarea label="Apresentação" rows={3} maxLength={1000} wrapperClassName="sm:col-span-2" {...register('bio')} />
          {isAdmin && (
            <label className="flex items-center gap-3 sm:col-span-2">
              <input type="checkbox" className="size-4 accent-[var(--color-primary)]" {...register('active')} />
              <span className="text-sm">Disponível para agendamentos</span>
            </label>
          )}
          <div className="sm:col-span-2">
            <Button type="submit" loading={saveProfile.isPending} disabled={!isDirty}>Salvar perfil</Button>
          </div>
        </form>
      </Card>

      <Card>
        <CardHeader title="Serviços oferecidos" />
        <div className="space-y-4 p-5">
          {services.isPending ? <Spinner /> : (services.data ?? []).length === 0 ? (
            <p className="text-sm text-muted">Nenhum serviço cadastrado ainda.</p>
          ) : (
            <div className="flex flex-wrap gap-2">
              {(services.data ?? []).map((s) => {
                const on = offered.includes(s.id)
                return (
                  <button key={s.id} type="button" aria-pressed={on} onClick={() => setOffered((l) => (on ? l.filter((x) => x !== s.id) : [...l, s.id]))}
                    className={cn('rounded-full border px-3.5 py-2 text-sm', on ? 'border-primary bg-primary/10 text-primary' : 'border-border text-muted', !s.active && 'opacity-60')}>
                    {s.name}
                  </button>
                )
              })}
            </div>
          )}
          <Button variant="secondary" loading={saveServices.isPending} onClick={() => saveServices.mutate()}>Salvar serviços</Button>
        </div>
      </Card>

      <Card>
        <CardHeader title="Expediente" description="Horário de trabalho. Os horários livres consideram também o funcionamento do negócio." />
        <div className="p-5">
          {hours.isPending ? <Spinner /> : hours.data && <WeekHoursEditor key={p.id} initial={hours.data} saving={saveHours.isPending} onSave={(r) => saveHours.mutate(r)} />}
        </div>
      </Card>

      {isAdmin && !p.hasAccount && (
        <Card>
          <CardHeader title="Vincular conta" description="Convide o profissional para gerenciar a própria agenda." />
          <form onSubmit={(e) => { e.preventDefault(); invite.mutate() }} className="flex flex-col gap-3 p-5 sm:flex-row sm:items-end">
            <Input label="E-mail do profissional" type="email" value={inviteEmail} onChange={(e) => setInviteEmail(e.target.value)} wrapperClassName="flex-1" />
            <Button type="submit" loading={invite.isPending} icon={<UserPlus className="size-4" />}>Enviar convite</Button>
          </form>
        </Card>
      )}
    </div>
  )
}
