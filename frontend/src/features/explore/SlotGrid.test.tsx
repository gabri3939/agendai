import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Slot } from '@/api/types'
import { SlotGrid } from './SlotGrid'

const slot = (time: string, pros = 1): Slot => ({
  startsAt: `2026-12-09T${time}:00-03:00`,
  professionals: Array.from({ length: pros }, (_, i) => ({ id: `p${i}`, name: `Pro ${i}` })),
})

describe('SlotGrid', () => {
  it('agrupa por período e mostra a hora local do negócio', () => {
    render(<SlotGrid slots={[slot('09:00'), slot('14:30', 2), slot('19:00')]} selected={null} onSelect={() => {}} />)
    expect(screen.getByText('Manhã')).toBeInTheDocument()
    expect(screen.getByText('Tarde')).toBeInTheDocument()
    expect(screen.getByText('Noite')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /14:30, 2 profissionais/ })).toBeInTheDocument()
  })

  it('seleciona por clique ou teclado e marca o escolhido', async () => {
    const onSelect = vi.fn()
    const { rerender } = render(<SlotGrid slots={[slot('09:00'), slot('09:30')]} selected={null} onSelect={onSelect} />)
    await userEvent.click(screen.getByRole('button', { name: /09:30/ }))
    expect(onSelect).toHaveBeenCalledWith(expect.objectContaining({ startsAt: '2026-12-09T09:30:00-03:00' }))

    screen.getByRole('button', { name: /09:00/ }).focus()
    await userEvent.keyboard('{Enter}')
    expect(onSelect).toHaveBeenLastCalledWith(expect.objectContaining({ startsAt: '2026-12-09T09:00:00-03:00' }))

    rerender(<SlotGrid slots={[slot('09:00'), slot('09:30')]} selected="2026-12-09T09:30:00-03:00" onSelect={onSelect} />)
    expect(screen.getByRole('button', { name: /09:30/ })).toHaveAttribute('aria-pressed', 'true')
  })
})
