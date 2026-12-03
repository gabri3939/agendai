import { describe, expect, it } from 'vitest'
import { newPassword, optionalPhone, contactSchema, registerSchema } from './schemas'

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
      acceptTerms: true,
    })
    expect(result.success).toBe(false)
    expect(result.error?.issues[0].path).toEqual(['confirm'])
  })

  it('exige o aceite dos Termos de Uso e da Política de Privacidade no cadastro', () => {
    const base = { fullName: 'Maria Teste', email: 'maria@teste.com', password: 'Correta-Cavalo-Bateria-42', confirm: 'Correta-Cavalo-Bateria-42', phone: '' }
    const refused = registerSchema.safeParse({ ...base, acceptTerms: false })
    expect(refused.success).toBe(false)
    expect(refused.error?.issues[0].path).toEqual(['acceptTerms'])
    expect(registerSchema.safeParse({ ...base, acceptTerms: true }).success).toBe(true)
  })

  it('valida o formulário de contato (assunto permitido e tamanho da mensagem)', () => {
    const ok = { name: 'Joana Souza', email: 'joana@teste.com', subject: 'DIREITOS_TITULAR', message: 'Quero acessar meus dados.' }
    expect(contactSchema.safeParse(ok).success).toBe(true)
    expect(contactSchema.safeParse({ ...ok, subject: 'ADMIN' }).success).toBe(false)
    expect(contactSchema.safeParse({ ...ok, message: 'curta' }).success).toBe(false)
    expect(contactSchema.safeParse({ ...ok, message: 'x'.repeat(2001) }).success).toBe(false)
    expect(contactSchema.safeParse({ ...ok, name: '<script>' }).success).toBe(false)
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
