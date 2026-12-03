import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Mail, Trash2, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { errorMessage } from '@/api/client'
import { businessApi } from '@/api/endpoints'
import type { Member, Role, Settings } from '@/api/types'
import { Button } from '@/components/ui/Button'
import { Badge, Card, CardHeader, ErrorNotice, Spinner } from '@/components/ui/Card'
import { Dialog } from '@/components/ui/Dialog'
import { Input, Select } from '@/components/ui/Field'
import { useToast } from '@/components/ui/Toast'
import { ME_KEY, useMe } from '@/features/auth/session'
import { email } from '@/lib/schemas'
import { businessSchema, BusinessFields, toBusinessInput, useBusinessContext } from './BusinessPages'
import { WeekHoursEditor } from './WeekHoursEditor'

// =================================================================== equipe

export function TeamPage() {
  const { business } = useBusinessContext()
  const { data: me } = useMe()
  const client = useQueryClient()
  const toast = useToast()
  const [removing, setRemoving] = useState<Member | null>(null)
  const members = useQuery({ queryKey: ['members', business.id], queryFn: () => businessApi.members(business.id) })
  const invitations = useQuery({ queryKey: ['invitations', business.id], queryFn: () => businessApi.invitations(business.id) })

  const inviteSchema = z.object({ email, role: z.enum(['ADMIN', 'PROFESSIONAL']) })
  const { register, handleSubmit, reset, formState: { errors } } = useForm<z.infer<typeof inviteSchema>>({
    resolver: zodResolver(inviteSchema),
    defaultValues: { role: 'PROFESSIONAL' },
  })
  const invite = useMutation({
    mutationFn: (v: z.infer<typeof inviteSchema>) => businessApi.invite(business.id, { email: v.email, role: v.role as Role }),
    onSuccess: () => {
      toast.success('Convite enviado por e-mail.')
      reset({ email: '', role: 'PROFESSIONAL' })
      client.invalidateQueries({ queryKey: ['invitations', business.id] })
    },
  })
  const revoke = useMutation({
    mutationFn: (id: string) => businessApi.revokeInvitation(business.id, id),
    onSuccess: () => client.invalidateQueries({ queryKey: ['invitations', business.id] }),
    onError: (e) => toast.error(errorMessage(e)),
  })
  const remove = useMutation({
    mutationFn: (m: Member) => businessApi.removeMember(business.id, m.userId),
    onSuccess: (_, m) => {
      toast.success('Membro removido.')
      setRemoving(null)
      client.invalidateQueries({ queryKey: ['members', business.id] })
      client.invalidateQueries({ queryKey: ['professionals', business.id] })
      if (m.userId === me?.id) client.invalidateQueries({ queryKey: ME_KEY })
    },
  })
  const roleLabel = (r: Role) => (r === 'ADMIN' ? 'Administrador' : 'Profissional')

  return (
    <div className="grid gap-6 lg:grid-cols-2">
      <Card className="lg:col-span-2">
        <CardHeader title="Convidar pessoa" description="O convite chega por e-mail e só pode ser aceito pela conta com esse mesmo e-mail." />
        <form noValidate onSubmit={handleSubmit((v) => invite.mutate(v))} className="grid gap-3 p-5 sm:grid-cols-[1fr_12rem_auto] sm:items-end">
          {invite.isError && <div className="sm:col-span-3"><ErrorNotice message={errorMessage(invite.error)} /></div>}
          <Input label="E-mail" type="email" error={errors.email?.message} {...register('email')} />
          <Select label="Papel" {...register('role')}>
            <option value="PROFESSIONAL">Profissional</option>
            <option value="ADMIN">Administrador</option>
          </Select>
          <Button type="submit" loading={invite.isPending} icon={<UserPlus className="size-4" />}>Convidar</Button>
        </form>
      </Card>

      <Card>
        <CardHeader title="Membros" />
        {members.isPending && <Spinner />}
        {members.isError && <div className="p-5"><ErrorNotice message={errorMessage(members.error)} /></div>}
        <ul className="divide-y divide-border">
          {members.data?.map((m) => (
            <li key={m.userId} className="flex items-center gap-3 px-5 py-3.5">
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium">{m.fullName} {m.userId === me?.id && <span className="text-subtle">(você)</span>}</p>
                <p className="truncate text-xs text-subtle">{m.email}</p>
              </div>
              <Badge tone={m.role === 'ADMIN' ? 'accent' : 'primary'}>{roleLabel(m.role)}</Badge>
              <button type="button" onClick={() => setRemoving(m)} className="grid size-9 place-items-center rounded-lg text-subtle hover:bg-danger-soft hover:text-danger" aria-label={`Remover ${m.fullName}`}>
                <Trash2 className="size-4" />
              </button>
            </li>
          ))}
        </ul>
      </Card>

      <Card>
        <CardHeader title="Convites" />
        {invitations.isPending && <Spinner />}
        {invitations.data?.length === 0 && <p className="px-5 py-6 text-sm text-muted">Nenhum convite enviado.</p>}
        <ul className="divide-y divide-border">
          {invitations.data?.map((i) => (
            <li key={i.id} className="flex items-center gap-3 px-5 py-3.5">
              <Mail className="size-4 shrink-0 text-subtle" aria-hidden="true" />
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm">{i.email}</p>
                <p className="text-xs text-subtle">{roleLabel(i.role)}</p>
              </div>
              <Badge tone={i.status === 'PENDING' ? 'warning' : i.status === 'ACCEPTED' ? 'success' : 'neutral'}>
                {{ PENDING: 'Pendente', ACCEPTED: 'Aceito', REVOKED: 'Cancelado', EXPIRED: 'Expirado' }[i.status]}
              </Badge>
              {i.status === 'PENDING' && (
                <Button size="sm" variant="ghost" onClick={() => revoke.mutate(i.id)} loading={revoke.isPending && revoke.variables === i.id}>Cancelar</Button>
              )}
            </li>
          ))}
        </ul>
      </Card>

      {removing && (
        <Dialog
          open
          size="sm"
          onClose={() => setRemoving(null)}
          title="Remover membro?"
          description={`${removing.fullName} perderá o acesso a ${business.name} imediatamente.`}
          footer={<><Button variant="secondary" onClick={() => setRemoving(null)}>Cancelar</Button><Button variant="danger" loading={remove.isPending} onClick={() => remove.mutate(removing)}>Remover</Button></>}
        >
          {remove.isError ? <ErrorNotice message={errorMessage(remove.error)} /> : <p className="text-sm text-muted">Os agendamentos existentes não são apagados.</p>}
        </Dialog>
      )}
    </div>
  )
}

// ============================================================ configurações

const TIMEZONES = ['America/Sao_Paulo', 'America/Manaus', 'America/Cuiaba', 'America/Belem', 'America/Fortaleza', 'America/Recife', 'America/Bahia', 'America/Porto_Velho', 'America/Rio_Branco', 'America/Noronha']

export function SettingsPage() {
  return (
    <div className="space-y-6">
      <BusinessDataCard />
      <HoursCard />
      <RulesCard />
    </div>
  )
}

const dataSchema = businessSchema.extend({
  slug: z.string().trim().toLowerCase().regex(/^[a-z0-9]+(-[a-z0-9]+)*$/, 'Use letras minúsculas, números e hífens.').min(3).max(60),
  status: z.enum(['ACTIVE', 'PAUSED', 'CLOSED']),
  timezone: z.string(),
})

function BusinessDataCard() {
  const { business: b } = useBusinessContext()
  const client = useQueryClient()
  const toast = useToast()
  const { register, handleSubmit, formState: { errors } } = useForm<z.input<typeof dataSchema>, unknown, z.output<typeof dataSchema>>({
    resolver: zodResolver(dataSchema),
    defaultValues: {
      name: b.name, category: b.category, description: b.description ?? '', phone: b.phone ?? '', addressStreet: b.addressStreet ?? '',
      addressNumber: b.addressNumber ?? '', district: b.district ?? '', city: b.city ?? '', state: b.state ?? '', postalCode: b.postalCode ?? '',
      slug: b.slug, status: b.status, timezone: b.timezone,
    },
  })
  const save = useMutation({
    mutationFn: (v: z.output<typeof dataSchema>) => businessApi.update(b.id, { ...toBusinessInput(v), slug: v.slug, status: v.status, timezone: v.timezone }),
    onSuccess: (updated) => {
      client.setQueryData(['business', b.id], updated)
      client.invalidateQueries({ queryKey: ME_KEY })
      toast.success('Dados do negócio salvos.')
    },
  })
  return (
    <Card>
      <CardHeader title="Dados do negócio" />
      <form noValidate onSubmit={handleSubmit((v) => save.mutate(v))} className="space-y-4 p-5">
        {save.isError && <ErrorNotice message={errorMessage(save.error)} />}
        <BusinessFields register={register as never} errors={errors} />
        <div className="grid gap-4 sm:grid-cols-3">
          <Input label="Endereço público" hint={`agendai/n/${b.slug}`} error={errors.slug?.message} {...register('slug')} />
          <Select label="Status" hint="Pausado: some da busca e não aceita novas reservas." {...register('status')}>
            <option value="ACTIVE">Ativo</option>
            <option value="PAUSED">Pausado</option>
            <option value="CLOSED">Fechado</option>
          </Select>
          <Select label="Fuso horário" {...register('timezone')}>
            {[...new Set([b.timezone, ...TIMEZONES])].map((tz) => <option key={tz} value={tz}>{tz.replace('America/', '').replace('_', ' ')}</option>)}
          </Select>
        </div>
        <Button type="submit" loading={save.isPending}>Salvar dados</Button>
      </form>
    </Card>
  )
}

function HoursCard() {
  const { business } = useBusinessContext()
  const client = useQueryClient()
  const toast = useToast()
  const hours = useQuery({ queryKey: ['business-hours', business.id], queryFn: () => businessApi.hours(business.id) })
  const save = useMutation({
    mutationFn: (ranges: Parameters<typeof businessApi.replaceHours>[1]) => businessApi.replaceHours(business.id, ranges),
    onSuccess: (data) => { client.setQueryData(['business-hours', business.id], data); toast.success('Horário de funcionamento salvo.') },
    onError: (e) => toast.error(errorMessage(e)),
  })
  return (
    <Card>
      <CardHeader title="Horário de funcionamento" description="Os clientes só veem horários dentro do funcionamento E do expediente de cada profissional." />
      <div className="p-5">{hours.isPending ? <Spinner /> : hours.data && <WeekHoursEditor initial={hours.data} saving={save.isPending} onSave={(r) => save.mutate(r)} />}</div>
    </Card>
  )
}

const rulesSchema = z.object({
  minAdvanceMinutes: z.coerce.number().int().min(0).max(10080),
  maxAdvanceDays: z.coerce.number().int().min(1).max(365),
  cancelDeadlineMinutes: z.coerce.number().int().min(0).max(10080),
  slotStepMinutes: z.coerce.number().int(),
})

function RulesCard() {
  const { business } = useBusinessContext()
  const settings = useQuery({ queryKey: ['settings', business.id], queryFn: () => businessApi.settings(business.id) })
  if (settings.isPending) return <Card><Spinner /></Card>
  if (settings.isError) return <ErrorNotice message={errorMessage(settings.error)} />
  return <RulesForm businessId={business.id} initial={settings.data} />
}

function RulesForm({ businessId, initial }: { businessId: string; initial: Settings }) {
  const client = useQueryClient()
  const toast = useToast()
  const { register, handleSubmit, formState: { errors } } = useForm<z.input<typeof rulesSchema>, unknown, z.output<typeof rulesSchema>>({
    resolver: zodResolver(rulesSchema),
    defaultValues: initial,
  })
  const save = useMutation({
    mutationFn: (v: Settings) => businessApi.updateSettings(businessId, v),
    onSuccess: (data) => { client.setQueryData(['settings', businessId], data); toast.success('Regras salvas.') },
  })
  return (
    <Card>
      <CardHeader title="Regras de agendamento" />
      <form noValidate onSubmit={handleSubmit((v) => save.mutate(v))} className="grid gap-4 p-5 sm:grid-cols-2">
        {save.isError && <div className="sm:col-span-2"><ErrorNotice message={errorMessage(save.error)} /></div>}
        <Input label="Antecedência mínima (minutos)" type="number" inputMode="numeric" hint="Ex.: 60 = reservas com pelo menos 1 hora de antecedência." error={errors.minAdvanceMinutes?.message} {...register('minAdvanceMinutes')} />
        <Input label="Antecedência máxima (dias)" type="number" inputMode="numeric" hint="Até quantos dias à frente o cliente pode reservar." error={errors.maxAdvanceDays?.message} {...register('maxAdvanceDays')} />
        <Input label="Prazo para cancelar/remarcar (minutos)" type="number" inputMode="numeric" hint="Ex.: 120 = até 2 horas antes." error={errors.cancelDeadlineMinutes?.message} {...register('cancelDeadlineMinutes')} />
        <Select label="Intervalo entre horários oferecidos" {...register('slotStepMinutes')}>
          {[5, 10, 15, 20, 30, 60].map((m) => <option key={m} value={m}>{m} minutos</option>)}
        </Select>
        <div className="sm:col-span-2"><Button type="submit" loading={save.isPending}>Salvar regras</Button></div>
      </form>
    </Card>
  )
}
