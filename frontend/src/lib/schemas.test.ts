import { describe, expect, it } from 'vitest'
import { newPassword, optionalPhone, registerSchema } from './schemas'

describe('validações do frontend', () => {
  it('segue a política de senha do backend', () => {
    expect(newPassword.safeParse('curta').success).toBe(false)
    expect(newPassword.safeParse('aaaaaaaaaaaa').success).toBe(false)
    expect(newPassword.safeParse('Correta-Cavalo-Bateria-42').success).toBe(true)
    expect(newPassword.safeParse('x'.repeat(129)).success).toBe(false)
  })

  it('normaliza telefone com máscara', () => {
    expect(optionalPhone.parse('(11) 99999-8888')).toBe('11999998888')
    expect(optionalPhone.parse('')).toBe('')
    expect(optionalPhone.safeParse('123').success).toBe(false)
  })

  it('exige confirmação de senha idêntica no cadastro', () => {
    const result = registerSchema.safeParse({
      fullName: 'Maria Teste',
      email: 'maria@teste.com',
      password: 'Correta-Cavalo-Bateria-42',
      confirm: 'outra-coisa-qualquer',
      phone: '',
    })
    expect(result.success).toBe(false)
    expect(result.error?.issues[0].path).toEqual(['confirm'])
  })

  it('rejeita nomes com marcação HTML', () => {
    const result = registerSchema.safeParse({
      fullName: '<script>x</script>',
      email: 'a@b.com',
      password: 'Correta-Cavalo-Bateria-42',
      confirm: 'Correta-Cavalo-Bateria-42',
      phone: '',
    })
    expect(result.success).toBe(false)
  })
})
