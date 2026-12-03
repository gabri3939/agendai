/**
 * Formatação de valores e datas.
 *
 * A API devolve horários já no fuso do NEGÓCIO (ex.: "2026-12-09T10:00:00-03:00").
 * Para exibir, usamos a parte local da string. Assim, o horário mostrado é
 * sempre o do estabelecimento, independentemente do fuso do aparelho.
 */

const brl = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })

export function formatMoney(cents: number): string {
  return brl.format(cents / 100)
}

/** "45,90" | "45.90" | "R$ 45,90" → 4590. Retorna null se inválido. */
export function parseMoneyToCents(input: string): number | null {
  const clean = input.replace(/[R$\s]/g, '').replace(/\.(?=\d{3}(\D|$))/g, '').replace(',', '.')
  if (!/^\d+(\.\d{1,2})?$/.test(clean)) return null
  return Math.round(Number(clean) * 100)
}

export function centsToInput(cents: number): string {
  return (cents / 100).toFixed(2).replace('.', ',')
}

/** "2026-12-09T10:00:00-03:00" → "10:00" (hora local do negócio) */
export function localTime(iso: string): string {
  return iso.slice(11, 16)
}

/** "2026-12-09T10:00:00-03:00" → "2026-12-09" (data local do negócio) */
export function localDate(iso: string): string {
  return iso.slice(0, 10)
}

/** Minutos desde a meia-noite local do negócio. */
export function localMinutes(iso: string): number {
  return Number(iso.slice(11, 13)) * 60 + Number(iso.slice(14, 16))
}

/** Interpreta "AAAA-MM-DD" como data de calendário (sem deslocamento de fuso). */
function calendar(date: string): Date {
  return new Date(`${date}T12:00:00Z`)
}

export function formatDateLong(date: string): string {
  return new Intl.DateTimeFormat('pt-BR', { timeZone: 'UTC', weekday: 'long', day: 'numeric', month: 'long' })
    .format(calendar(date))
}

export function formatDateShort(date: string): string {
  return new Intl.DateTimeFormat('pt-BR', { timeZone: 'UTC', day: '2-digit', month: 'short' }).format(calendar(date))
}

export function weekdayShort(date: string): string {
  return new Intl.DateTimeFormat('pt-BR', { timeZone: 'UTC', weekday: 'short' }).format(calendar(date)).replace('.', '')
}

export function dayOfMonth(date: string): string {
  return String(calendar(date).getUTCDate())
}

/** Data de hoje ("AAAA-MM-DD") em um fuso IANA. */
export function todayIn(timeZone: string): string {
  const parts = new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit', day: '2-digit' })
    .format(new Date())
  return parts
}

export function addDays(date: string, days: number): string {
  const d = calendar(date)
  d.setUTCDate(d.getUTCDate() + days)
  return d.toISOString().slice(0, 10)
}

/** Segunda-feira da semana de uma data. */
export function startOfWeek(date: string): string {
  const dow = calendar(date).getUTCDay() // 0 = domingo
  return addDays(date, dow === 0 ? -6 : 1 - dow)
}

/** Deslocamento ("-03:00") de um fuso em uma data, para montar intervalos na API. */
export function offsetOf(timeZone: string, date: string): string {
  const part = new Intl.DateTimeFormat('en-US', { timeZone, timeZoneName: 'longOffset' })
    .formatToParts(calendar(date))
    .find((p) => p.type === 'timeZoneName')?.value
  const match = part?.match(/GMT([+-]\d{2}:\d{2})/)
  return match ? match[1] : '+00:00'
}

/** Primeira letra maiúscula ("sexta-feira" → "Sexta-feira"). */
export function capitalize(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1)
}

export const WEEKDAYS = ['Segunda', 'Terça', 'Quarta', 'Quinta', 'Sexta', 'Sábado', 'Domingo'] as const

export function formatDuration(minutes: number): string {
  if (minutes < 60) return `${minutes} min`
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

export const CATEGORY_LABELS: Record<string, string> = {
  BARBERSHOP: 'Barbearia',
  BEAUTY_SALON: 'Salão de beleza',
  CLINIC: 'Clínica',
  AESTHETICS: 'Estética',
  WELLNESS: 'Bem-estar',
  FREELANCER: 'Profissional autônomo',
  OTHER: 'Outros',
}

export const STATUS_LABELS: Record<string, string> = {
  PENDING: 'Pendente',
  CONFIRMED: 'Confirmado',
  CANCELLED: 'Cancelado',
  COMPLETED: 'Concluído',
  NO_SHOW: 'Não compareceu',
}
