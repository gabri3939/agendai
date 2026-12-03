import { z } from 'zod'

/**
 * Validações do frontend: melhoram a experiência (feedback imediato), mas
 * NUNCA substituem as do backend, que é quem decide.
 */

export const email = z.string().trim().min(1, 'Informe o e-mail.').max(254).email('E-mail inválido.')

/** Mesma política do backend: de 10 a 128 caracteres, sem regras arbitrárias de composição. */
export const newPassword = z
  .string()
  .min(10, 'Use pelo menos 10 caracteres.')
  .max(128, 'Use no máximo 128 caracteres.')
  .refine((v) => new Set(v).size >= 4, 'A senha é muito repetitiva.')

export const fullName = z
  .string()
  .trim()
  .min(2, 'Informe seu nome.')
  .max(120)
  .regex(/^[^\p{Cc}<>]+$/u, 'Use apenas letras, números e pontuação comum.')

/** Telefone opcional: aceita máscara e normaliza para dígitos (com + opcional). */
export const optionalPhone = z
  .string()
  .trim()
  .transform((v) => v.replace(/[\s().-]/g, ''))
  .refine((v) => v === '' || /^\+?\d{8,15}$/.test(v), 'Telefone inválido (8 a 15 dígitos).')

export const loginSchema = z.object({
  email,
  password: z.string().min(1, 'Informe a senha.').max(128),
})

export const registerSchema = z
  .object({
    fullName,
    email,
    password: newPassword,
    confirm: z.string(),
    phone: optionalPhone,
    acceptTerms: z.boolean().refine((v) => v, 'Para criar a conta, aceite os Termos de Uso e a Política de Privacidade.'),
  })
  .refine((v) => v.password === v.confirm, { path: ['confirm'], message: 'As senhas não conferem.' })

export const contactSchema = z.object({
  name: fullName,
  email,
  subject: z.enum(['DUVIDA', 'SUPORTE', 'PRIVACIDADE', 'DIREITOS_TITULAR', 'OUTRO'], { message: 'Escolha um assunto.' }),
  message: z.string().trim().min(10, 'Escreva pelo menos 10 caracteres.').max(2000, 'Use no máximo 2000 caracteres.'),
})
export type ContactForm = z.infer<typeof contactSchema>

export const resetSchema = z
  .object({ password: newPassword, confirm: z.string() })
  .refine((v) => v.password === v.confirm, { path: ['confirm'], message: 'As senhas não conferem.' })

export type LoginForm = z.infer<typeof loginSchema>
export type RegisterForm = z.input<typeof registerSchema>
