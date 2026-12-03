/**
 * Dados dos documentos legais. Ao alterar o texto da Política de Privacidade
 * ou dos Termos, atualize LEGAL_VERSION e LegalDocuments.VERSION no backend
 * (o aceite fica registrado com essa versão).
 */
export const LEGAL_VERSION = '2026-12-03'
export const LEGAL_UPDATED = '3 de dezembro de 2026'

/**
 * Identificação do controlador exibida nas políticas. Antes de operar com
 * clientes reais, defina VITE_LEGAL_CONTROLLER (razão social e CNPJ) no build.
 */
export const CONTROLLER: string = import.meta.env.VITE_LEGAL_CONTROLLER || 'AgendAI'

export const LEGAL_LINKS = [
  { to: '/privacidade', label: 'Política de Privacidade' },
  { to: '/termos', label: 'Termos de Uso' },
  { to: '/cookies', label: 'Política de Cookies' },
  { to: '/acessibilidade', label: 'Acessibilidade' },
  { to: '/contato', label: 'Contato' },
] as const
