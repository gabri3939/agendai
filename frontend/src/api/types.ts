/** Tipos espelhando os DTOs do backend. */

export type Role = 'ADMIN' | 'PROFESSIONAL'
export type Category = 'BARBERSHOP' | 'BEAUTY_SALON' | 'CLINIC' | 'AESTHETICS' | 'WELLNESS' | 'FREELANCER' | 'OTHER'
export type BusinessStatus = 'ACTIVE' | 'PAUSED' | 'CLOSED'
export type AppointmentStatus = 'PENDING' | 'CONFIRMED' | 'CANCELLED' | 'COMPLETED' | 'NO_SHOW'

export interface Membership {
  businessId: string
  businessName: string
  businessSlug: string
  role: Role
}

export interface Me {
  id: string
  email: string
  fullName: string
  phone: string | null
  createdAt: string
  memberships: Membership[]
}

export interface Session {
  id: string
  startedAt: string
  lastActivityAt: string
  expiresAt: string
  userAgent: string | null
  current: boolean
}

export interface Page<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

export interface WorkingHour {
  dayOfWeek: number
  start: string
  end: string
}

export interface Business {
  id: string
  slug: string
  name: string
  description: string | null
  category: Category
  phone: string | null
  addressStreet: string | null
  addressNumber: string | null
  addressExtra: string | null
  district: string | null
  city: string | null
  state: string | null
  postalCode: string | null
  timezone: string
  status: BusinessStatus
  createdAt: string
  myRole: Role
}

export type BusinessInput = Partial<Omit<Business, 'id' | 'createdAt' | 'myRole'>> & {
  name: string
  category: Category
}

export interface Settings {
  minAdvanceMinutes: number
  maxAdvanceDays: number
  cancelDeadlineMinutes: number
  slotStepMinutes: number
}

export interface Professional {
  id: string
  name: string
  specialty: string | null
  bio: string | null
  active: boolean
  hasAccount: boolean
  isMe: boolean
  serviceIds: string[]
}

export interface Service {
  id: string
  name: string
  description: string | null
  category: string | null
  priceCents: number
  durationMinutes: number
  bufferMinutes: number
  active: boolean
  professionalIds: string[]
}

export interface Member {
  userId: string
  fullName: string | null
  email: string | null
  role: Role
  professionalId: string | null
  since: string
}

export interface Invitation {
  id: string
  email: string
  role: Role
  professionalId: string | null
  expiresAt: string
  status: 'PENDING' | 'ACCEPTED' | 'REVOKED' | 'EXPIRED'
}

// ---------------------------------------------------------- vitrine pública

export interface BusinessSummary {
  id: string
  slug: string
  name: string
  category: Category
  description: string | null
  city: string | null
  state: string | null
}

export interface PublicService {
  id: string
  name: string
  description: string | null
  category: string | null
  priceCents: number
  durationMinutes: number
  professionalIds: string[]
}

export interface PublicProfessional {
  id: string
  name: string
  specialty: string | null
  bio: string | null
  serviceIds: string[]
}

export interface BusinessDetail {
  id: string
  slug: string
  name: string
  category: Category
  description: string | null
  phone: string | null
  addressStreet: string | null
  addressNumber: string | null
  district: string | null
  city: string | null
  state: string | null
  timezone: string
  workingHours: WorkingHour[]
  services: PublicService[]
  professionals: PublicProfessional[]
}

export interface Slot {
  startsAt: string
  professionals: Array<{ id: string; name: string }>
}

export interface DayAvailability {
  date: string
  timezone: string
  serviceId: string
  durationMinutes: number
  slots: Slot[]
}

// ------------------------------------------------------------ agendamentos

export interface Ref {
  id: string
  name: string
}

export interface AppointmentView {
  id: string
  status: AppointmentStatus
  startsAt: string
  endsAt: string
  business: { id: string; name: string; slug: string; timezone: string }
  service: Ref
  professional: Ref
  priceCents: number
  durationMinutes: number
  notes: string | null
  cancellable: boolean
  cancelDeadline: string
  createdAt: string
}

export interface HistoryEntry {
  action: string
  fromStatus: string | null
  toStatus: string
  source: string
  at: string
}

export interface AppointmentDetail {
  appointment: AppointmentView
  history: HistoryEntry[]
}

export interface AgendaAppointment {
  id: string
  status: AppointmentStatus
  startsAt: string
  endsAt: string
  occupiedUntil: string
  professional: Ref
  serviceName: string
  priceCents: number
  customerName: string | null
  customerPhone: string | null
  notes: string | null
}

export interface AgendaBlock {
  id: string
  professional: Ref
  startsAt: string
  endsAt: string
  reason: string | null
}

export interface Agenda {
  from: string
  to: string
  timezone: string
  appointments: AgendaAppointment[]
  blocks: AgendaBlock[]
}

// ------------------------------------------------------------- assistente

export type ConversationKind = 'CUSTOMER' | 'ANALYTICS'

export interface ChatMessage {
  role: 'user' | 'assistant' | 'event'
  text: string
  at: string
}

/** Resumo montado pelo SERVIDOR com dados reais (nunca texto do modelo). */
export interface ActionSummary {
  businessName: string
  serviceName: string
  professionalName: string
  startsAt: string
  priceCents: number
  durationMinutes: number
}

export interface PendingAction {
  id: string
  type: 'CREATE_APPOINTMENT' | 'CANCEL_APPOINTMENT'
  status: string
  expiresAt: string
  summary: ActionSummary
}

export interface Conversation {
  id: string
  businessId: string
  kind: ConversationKind
  messages: ChatMessage[]
  pendingActions: PendingAction[]
}

export interface SlotSuggestion {
  startsAt: string
  time: string
  professionals: string[]
}

export interface AssistantReply {
  conversationId: string
  message: ChatMessage
  pendingActions: PendingAction[]
  slots: SlotSuggestion[]
  slotsServiceId: string | null
}

export interface ActionOutcome {
  actionId: string
  status: 'EXECUTED' | 'FAILED' | 'REJECTED'
  message: string
  appointment: AppointmentView | null
  alternatives: Array<{ startsAt: string; professionalId: string; professionalName: string }> | null
}

// -------------------------------------------------------------- dashboard

export interface DashboardSummary {
  total: number
  active: number
  completed: number
  cancelled: number
  noShow: number
  revenueCents: number
  cancellationRate: number
  insufficientData: boolean
}

export interface Dashboard {
  from: string
  to: string
  timezone: string
  summary: DashboardSummary
  previous: DashboardSummary
  occupancy: { availableMinutes: number; bookedMinutes: number; rate: number; insufficientData: boolean }
  topServices: Array<{ service: string; bookings: number; revenueCents: number }>
  byHour: Array<{ key: number; bookings: number }>
  byWeekday: Array<{ key: number; bookings: number }>
  daily: Array<{ date: string; bookings: number; cancelled: number; revenueCents: number }>
}
