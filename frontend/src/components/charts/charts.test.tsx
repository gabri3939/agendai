import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { ChartCard, ColumnChart, LineChart, niceMax } from './charts'

describe('gráficos', () => {
  it('arredonda o teto do eixo para valores limpos', () => {
    expect(niceMax(0)).toBe(4)
    expect(niceMax(7)).toBe(10)
    expect(niceMax(13)).toBe(20)
    expect(niceMax(23)).toBe(25)
    expect(niceMax(480)).toBe(500)
  })

  it('linha: o teclado percorre os pontos e mostra a dica com os valores reais', async () => {
    render(
      <LineChart
        ariaLabel="Evolução"
        labels={['01 dez', '02 dez', '03 dez']}
        series={[
          { label: 'Agendamentos', color: 'blue', values: [3, 5, 2] },
          { label: 'Cancelamentos', color: 'orange', values: [0, 1, 0] },
        ]}
      />,
    )
    screen.getByRole('img', { name: 'Evolução' }).focus()
    await userEvent.keyboard('{ArrowRight}{ArrowRight}')
    const tip = screen.getByRole('status')
    expect(tip).toHaveTextContent('02 dez')
    expect(tip).toHaveTextContent('Agendamentos: 5')
    expect(tip).toHaveTextContent('Cancelamentos: 1')
  })

  it('colunas: cada barra tem nome acessível e destaca só o pico', () => {
    render(<ColumnChart ariaLabel="Por hora" unit="agendamentos" color="blue" items={[{ label: '09h', value: 2 }, { label: '10h', value: 6 }]} />)
    expect(screen.getByRole('button', { name: '10h: 6 agendamentos' })).toBeInTheDocument()
    expect(screen.getAllByText('6')).toHaveLength(1)
  })

  it('cartão alterna entre gráfico e tabela (alternativa acessível)', async () => {
    render(
      <ChartCard title="Teste" table={{ headers: ['Dia', 'Total'], rows: [['01 dez', 1234]] }} legend={[{ label: 'A', color: 'x' }, { label: 'B', color: 'y' }]}>
        <p>gráfico</p>
      </ChartCard>,
    )
    expect(screen.getByLabelText('Legenda')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Ver tabela' }))
    expect(screen.getByRole('table')).toHaveTextContent('1.234')
    expect(screen.queryByText('gráfico')).not.toBeInTheDocument()
  })
})
