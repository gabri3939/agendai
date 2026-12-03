import { http, qs } from './client'
import type {
  Agenda,
  AgendaBlock,
  AppointmentDetail,
  AppointmentView,
  Business,
  BusinessDetail,
  BusinessInput,
  BusinessSummary,
  DayAvailability,
  Invitation,
  Me,
  Member,
  Page,
  Professional,
  Role,
  Service,
  Session,
  Settings,
  Slot,
  WorkingHour,
} from './types'

const B = (id: string) => `/api/v1/businesses/${encodeURIComponent(id)}`

export const authApi = {
  register: (body: { email: string; password: string; fullName: string; phone?: string; acceptTerms: boolean }) =>
    http.post<{ message: string }>('/api/v1/auth/register', body),
  verifyEmail: (token: string) => http.post<void>('/api/v1/auth/verify-email', { token }),
  resendVerification: (email: string) => http.post<{ message: string }>('/api/v1/auth/resend-verification', { email }),
  login: (email: string, password: string) => http.post<Me>('/api/v1/auth/login', { email, password }),
  logout: () => http.post<void>('/api/v1/auth/logout'),
  logoutAll: () => http.post<void>('/api/v1/auth/logout-all'),
  forgotPassword: (email: string) => http.post<{ message: string }>('/api/v1/auth/forgot-password', { email }),
  resetPassword: (token: string, newPassword: string) =>
    http.post<void>('/api/v1/auth/reset-password', { token, newPassword }),
}

export const meApi = {
  get: () => http.get<Me>('/api/v1/me'),
  update: (body: { fullName: string; phone: string | null }) => http.put<Me>('/api/v1/me', body),
  changePassword: (currentPassword: string, newPassword: string) =>
    http.post<void>('/api/v1/me/password', { currentPassword, newPassword }),
  sessions: () => http.get<Session[]>('/api/v1/me/sessions'),
  revokeSession: (id: string) => http.delete(`/api/v1/me/sessions/${id}`),
  appointments: (scope: 'upcoming' | 'past', page = 0) =>
    http.get<Page<AppointmentView>>(`/api/v1/me/appointments${qs({ scope, page, size: 20 })}`),
  /** Cópia dos dados pessoais da conta (LGPD, art. 18). */
  exportData: () => http.get<Record<string, unknown>>('/api/v1/me/data-export'),
  /** Exclusão da conta: exige a senha atual e a palavra EXCLUIR. */
  deleteAccount: (currentPassword: string) =>
    http.post<void>('/api/v1/me/delete-account', { currentPassword, confirmation: 'EXCLUIR' }),
}

export type ContactSubject = 'DUVIDA' | 'SUPORTE' | 'PRIVACIDADE' | 'DIREITOS_TITULAR' | 'OUTRO'

export const contactApi = {
  send: (body: { name: string; email: string; subject: ContactSubject; message: string }) =>
    http.post<{ protocol: string }>('/api/v1/contact', body),
}

export const publicApi = {
  search: (p: { q?: string; city?: string; category?: string; page?: number }) =>
    http.get<Page<BusinessSummary>>(`/api/v1/public/businesses${qs({ ...p, size: 12 })}`),
  business: (slug: string) => http.get<BusinessDetail>(`/api/v1/public/businesses/${encodeURIComponent(slug)}`),
  availability: (slug: string, serviceId: string, date: string, professionalId?: string) =>
    http.get<DayAvailability>(
      `/api/v1/public/businesses/${encodeURIComponent(slug)}/availability${qs({ serviceId, date, professionalId })}`,
    ),
  next: (slug: string, serviceId: string, professionalId?: string, from?: string) =>
    http.get<Slot[]>(
      `/api/v1/public/businesses/${encodeURIComponent(slug)}/availability/next${qs({ serviceId, professionalId, from, limit: 6 })}`,
    ),
}

export const appointmentsApi = {
  /** A chave de idempotência é gerada UMA vez por intenção de reserva (reenvios usam a mesma). */
  book: (
    body: { businessId: string; serviceId: string; professionalId?: string; startsAt: string; notes?: string },
    idempotencyKey: string,
  ) => http.post<AppointmentView>('/api/v1/appointments', body, { 'Idempotency-Key': idempotencyKey }),
  detail: (id: string) => http.get<AppointmentDetail>(`/api/v1/appointments/${id}`),
  cancel: (id: string, reason?: string) => http.post<AppointmentView>(`/api/v1/appointments/${id}/cancel`, { reason }),
  reschedule: (id: string, startsAt: string, professionalId?: string) =>
    http.post<AppointmentView>(`/api/v1/appointments/${id}/reschedule`, { startsAt, professionalId }),
}

export const businessApi = {
  create: (body: BusinessInput) => http.post<Business>('/api/v1/businesses', body),
  get: (id: string) => http.get<Business>(B(id)),
  update: (id: string, body: BusinessInput) => http.put<Business>(B(id), body),
  settings: (id: string) => http.get<Settings>(`${B(id)}/settings`),
  updateSettings: (id: string, body: Settings) => http.put<Settings>(`${B(id)}/settings`, body),
  hours: (id: string) => http.get<WorkingHour[]>(`${B(id)}/working-hours`),
  replaceHours: (id: string, ranges: WorkingHour[]) => http.put<WorkingHour[]>(`${B(id)}/working-hours`, { ranges }),
  members: (id: string) => http.get<Member[]>(`${B(id)}/members`),
  removeMember: (id: string, userId: string) => http.delete(`${B(id)}/members/${userId}`),
  invitations: (id: string) => http.get<Invitation[]>(`${B(id)}/invitations`),
  invite: (id: string, body: { email: string; role: Role; professionalId?: string }) =>
    http.post<{ message: string }>(`${B(id)}/invitations`, body),
  revokeInvitation: (id: string, invitationId: string) => http.delete(`${B(id)}/invitations/${invitationId}`),
  acceptInvitation: (token: string) =>
    http.post<{ businessId: string; businessName: string; role: Role; professionalId: string | null }>(
      '/api/v1/invitations/accept',
      { token },
    ),
}

export interface ProfessionalInput {
  name: string
  specialty?: string | null
  bio?: string | null
  active?: boolean
  serviceIds?: string[]
}

export interface ServiceInput {
  name: string
  description?: string | null
  category?: string | null
  priceCents: number
  durationMinutes: number
  bufferMinutes?: number
  active?: boolean
  professionalIds?: string[]
}

export const catalogApi = {
  professionals: (id: string) => http.get<Professional[]>(`${B(id)}/professionals`),
  createProfessional: (id: string, body: ProfessionalInput) => http.post<Professional>(`${B(id)}/professionals`, body),
  updateProfessional: (id: string, pid: string, body: ProfessionalInput) =>
    http.put<Professional>(`${B(id)}/professionals/${pid}`, body),
  setProfessionalServices: (id: string, pid: string, serviceIds: string[]) =>
    http.put<Professional>(`${B(id)}/professionals/${pid}/services`, { serviceIds }),
  professionalHours: (id: string, pid: string) => http.get<WorkingHour[]>(`${B(id)}/professionals/${pid}/working-hours`),
  replaceProfessionalHours: (id: string, pid: string, ranges: WorkingHour[]) =>
    http.put<WorkingHour[]>(`${B(id)}/professionals/${pid}/working-hours`, { ranges }),
  services: (id: string) => http.get<Service[]>(`${B(id)}/services`),
  createService: (id: string, body: ServiceInput) => http.post<Service>(`${B(id)}/services`, body),
  updateService: (id: string, sid: string, body: ServiceInput) => http.put<Service>(`${B(id)}/services/${sid}`, body),
}

export const agendaApi = {
  get: (id: string, from: string, to: string, professionalId?: string) =>
    http.get<Agenda>(`${B(id)}/agenda${qs({ from, to, professionalId })}`),
  outcome: (id: string, appointmentId: string, status: 'COMPLETED' | 'NO_SHOW') =>
    http.post<AppointmentView>(`${B(id)}/appointments/${appointmentId}/outcome`, { status }),
  createBlock: (id: string, pid: string, body: { startsAt: string; endsAt: string; reason?: string }) =>
    http.post<AgendaBlock>(`${B(id)}/professionals/${pid}/blocks`, body),
  deleteBlock: (id: string, blockId: string) => http.delete(`${B(id)}/blocks/${blockId}`),
}

export function newIdempotencyKey(): string {
  return `web-${crypto.randomUUID()}`
}

export const assistantApi = {
  status: () => http.get<{ configured: boolean; model: string | null; provider: string }>('/api/v1/assistant/status'),
  start: (businessId: string, kind: import('./types').ConversationKind) =>
    http.post<import('./types').Conversation>('/api/v1/assistant/conversations', { businessId, kind }),
  get: (id: string) => http.get<import('./types').Conversation>(`/api/v1/assistant/conversations/${id}`),
  send: (id: string, text: string) =>
    http.post<import('./types').AssistantReply>(`/api/v1/assistant/conversations/${id}/messages`, { text }),
  confirm: (id: string, actionId: string) =>
    http.post<import('./types').ActionOutcome>(`/api/v1/assistant/conversations/${id}/actions/${actionId}/confirm`),
  reject: (id: string, actionId: string) =>
    http.post<import('./types').ActionOutcome>(`/api/v1/assistant/conversations/${id}/actions/${actionId}/reject`),
}

export const dashboardApi = {
  get: (businessId: string, from: string, to: string) =>
    http.get<import('./types').Dashboard>(`${B(businessId)}/dashboard${qs({ from, to })}`),
}
