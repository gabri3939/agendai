import { describe, expect, it } from 'vitest'
import { addDays, formatDuration, formatMoney, localDate, localMinutes, localTime, offsetOf, parseMoneyToCents, startOfWeek } from './format'

describe('formatação', () => {
  it('formata e interpreta valores em reais', () => {
    expect(formatMoney(4590)).toMatch(/R\$\s?45,90/)
    expect(parseMoneyToCents('45,90')).toBe(4590)
    expect(parseMoneyToCents('R$ 1.250,00')).toBe(125000)
    expect(parseMoneyToCents('45.9')).toBe(4590)
    expect(parseMoneyToCents('abc')).toBeNull()
    expect(parseMoneyToCents('-10')).toBeNull()
  })

  it('usa a hora LOCAL do negócio contida na string, independentemente do fuso do aparelho', () => {
    const iso = '2026-12-09T10:30:00-03:00'
    expect(localTime(iso)).toBe('10:30')
    expect(localDate(iso)).toBe('2026-12-09')
    expect(localMinutes(iso)).toBe(630)
  })

  it('calcula datas de calendário sem deslocamento de fuso', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
    expect(addDays('2026-03-01', -1)).toBe('2026-02-28')
    expect(startOfWeek('2026-12-03')).toBe('2026-11-30') // quinta → segunda
    expect(startOfWeek('2026-12-06')).toBe('2026-11-30') // domingo → segunda anterior
  })

  it('obtém o deslocamento do fuso do negócio', () => {
    expect(offsetOf('America/Sao_Paulo', '2026-12-03')).toBe('-03:00')
    expect(offsetOf('America/Manaus', '2026-12-03')).toBe('-04:00')
  })

  it('formata durações', () => {
    expect(formatDuration(30)).toBe('30 min')
    expect(formatDuration(60)).toBe('1 h')
    expect(formatDuration(90)).toBe('1 h 30 min')
  })
})
