import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { fromWeek, toWeek, validateWeek, WeekHoursEditor } from './WeekHoursEditor'

const empty = () => Array.from({ length: 7 }, () => [] as Array<{ start: string; end: string }>)

describe('grade de horários', () => {
  it('converte ida e volta sem perder faixas (inclui intervalo de almoço)', () => {
    const hours = [
      { dayOfWeek: 1, start: '09:00:00', end: '12:00:00' },
      { dayOfWeek: 1, start: '13:00:00', end: '18:00:00' },
      { dayOfWeek: 6, start: '09:00:00', end: '13:00:00' },
    ]
    expect(fromWeek(toWeek(hours))).toEqual([
      { dayOfWeek: 1, start: '09:00', end: '12:00' },
      { dayOfWeek: 1, start: '13:00', end: '18:00' },
      { dayOfWeek: 6, start: '09:00', end: '13:00' },
    ])
  })

  it('aplica as mesmas regras do backend', () => {
    const overlap = empty()
    overlap[1] = [{ start: '08:00', end: '12:00' }, { start: '11:00', end: '15:00' }]
    expect(validateWeek(overlap)).toMatch(/sobrepostas/)

    const inverted = empty()
    inverted[2] = [{ start: '18:00', end: '08:00' }]
    expect(validateWeek(inverted)).toMatch(/depois do inicial/)

    const misaligned = empty()
    misaligned[3] = [{ start: '09:07', end: '12:00' }]
    expect(validateWeek(misaligned)).toMatch(/5 minutos/)

    const ok = empty()
    ok[0] = [{ start: '09:00', end: '12:00' }, { start: '13:00', end: '18:00' }]
    expect(validateWeek(ok)).toBeNull()
  })

  it('não salva uma grade inválida e mostra o motivo', async () => {
    const onSave = vi.fn()
    render(<WeekHoursEditor initial={[{ dayOfWeek: 1, start: '09:00', end: '12:00' }]} saving={false} onSave={onSave} />)
    const end = screen.getByLabelText('Segunda, faixa 1, fim')
    await userEvent.clear(end)
    await userEvent.type(end, '08:00')
    await userEvent.click(screen.getByRole('button', { name: 'Salvar horários' }))
    expect(onSave).not.toHaveBeenCalled()
    expect(screen.getByRole('alert')).toHaveTextContent(/Segunda/)
  })

  it('salva a grade válida no formato da API', async () => {
    const onSave = vi.fn()
    render(<WeekHoursEditor initial={[{ dayOfWeek: 2, start: '10:00', end: '16:00' }]} saving={false} onSave={onSave} />)
    await userEvent.click(screen.getByRole('button', { name: 'Salvar horários' }))
    expect(onSave).toHaveBeenCalledWith([{ dayOfWeek: 2, start: '10:00', end: '16:00' }])
  })
})
