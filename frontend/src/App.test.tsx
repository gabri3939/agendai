import { render, screen } from '@testing-library/react'
import App from './App'

describe('App', () => {
  it('renderiza o título acessível da aplicação', () => {
    render(<App />)
    expect(screen.getByRole('heading', { level: 1, name: 'AgendAI' })).toBeInTheDocument()
  })
})
