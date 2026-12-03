import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'

/**
 * Preferências de cookies e recursos de terceiros.
 *
 * O AgendAI usa apenas cookies essenciais (sessão e proteção CSRF), que não
 * podem ser desativados. O único recurso opcional é o VLibras, carregado dos
 * servidores do Governo Federal. Ele vem ativado por ser um recurso de
 * acessibilidade (Lei Brasileira de Inclusão), e a pessoa pode desativá-lo a
 * qualquer momento. A escolha fica no próprio navegador (localStorage).
 */
export interface ConsentState {
  /** Carregar o widget VLibras (gov.br). */
  vlibras: boolean
  /** Data da escolha; null enquanto o aviso não foi respondido. */
  decidedAt: string | null
}

const KEY = 'agendai-consent'
const DEFAULT: ConsentState = { vlibras: true, decidedAt: null }

function read(): ConsentState {
  try {
    const raw = localStorage.getItem(KEY)
    if (!raw) return DEFAULT
    const parsed = JSON.parse(raw) as Partial<ConsentState>
    return { vlibras: parsed.vlibras !== false, decidedAt: typeof parsed.decidedAt === 'string' ? parsed.decidedAt : null }
  } catch {
    return DEFAULT
  }
}

function write(state: ConsentState) {
  try {
    localStorage.setItem(KEY, JSON.stringify(state))
  } catch {
    /* navegação privada ou armazenamento bloqueado: a escolha vale só nesta visita */
  }
}

interface ConsentApi {
  consent: ConsentState
  save: (choice: { vlibras: boolean }) => void
}

const ConsentContext = createContext<ConsentApi | null>(null)

export function ConsentProvider({ children }: { children: ReactNode }) {
  const [consent, setConsent] = useState<ConsentState>(read)

  const save = useCallback((choice: { vlibras: boolean }) => {
    const next = { vlibras: choice.vlibras, decidedAt: new Date().toISOString() }
    const wasLoaded = consent.vlibras && vlibrasLoaded()
    write(next)
    setConsent(next)
    // Retirar um script de terceiros já executado exige recarregar a página.
    if (wasLoaded && !next.vlibras) window.location.reload()
  }, [consent.vlibras])

  useEffect(() => {
    if (consent.vlibras) loadVLibras()
  }, [consent.vlibras])

  const value = useMemo(() => ({ consent, save }), [consent, save])
  return <ConsentContext.Provider value={value}>{children}</ConsentContext.Provider>
}

export function useConsent(): ConsentApi {
  const ctx = useContext(ConsentContext)
  if (!ctx) throw new Error('useConsent fora do ConsentProvider')
  return ctx
}

// ------------------------------------------------------------------ VLibras

const VLIBRAS_ROOT = 'https://vlibras.gov.br/app'

declare global {
  interface Window {
    VLibras?: { Widget: new (options: { rootPath: string; position?: 'R' | 'L' }) => unknown }
  }
}

function vlibrasLoaded(): boolean {
  return document.getElementById('vlibras-loader') !== null
}

/**
 * Widget oficial do VLibras (https://www.gov.br/governodigital/pt-br/vlibras).
 * A versão 7 cria sozinha o botão (em shadow DOM), fixo na lateral direita e
 * no centro vertical. Os ajustes de tamanho e de espaço livre para o botão não
 * cobrir o conteúdo ficam no index.css (seção "VLibras").
 */
export function loadVLibras() {
  if (typeof document === 'undefined' || vlibrasLoaded()) return
  document.documentElement.classList.add('vlibras-on')
  const script = document.createElement('script')
  script.id = 'vlibras-loader'
  script.src = `${VLIBRAS_ROOT}/vlibras-plugin.js`
  script.async = true
  script.onload = () => {
    if (window.VLibras) new window.VLibras.Widget({ rootPath: VLIBRAS_ROOT, position: 'R' })
  }
  script.onerror = () => document.documentElement.classList.remove('vlibras-on')
  document.body.appendChild(script)
}
