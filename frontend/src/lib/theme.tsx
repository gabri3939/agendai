import { Monitor, Moon, Sun } from 'lucide-react'
import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react'
import { cn } from './cn'

export type ThemePreference = 'light' | 'dark' | 'system'
const KEY = 'agendai-theme'

interface ThemeCtx {
  preference: ThemePreference
  setPreference: (p: ThemePreference) => void
}

const ThemeContext = createContext<ThemeCtx | null>(null)

function readPreference(): ThemePreference {
  try {
    const v = localStorage.getItem(KEY)
    return v === 'light' || v === 'dark' ? v : 'system'
  } catch {
    return 'system'
  }
}

function apply(pref: ThemePreference) {
  const dark = pref === 'dark' || (pref === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches)
  document.documentElement.classList.toggle('dark', dark)
}

/** Preferência de tema (claro, escuro ou do sistema), lembrada no navegador. */
export function ThemeProvider({ children }: { children: ReactNode }) {
  const [preference, setPref] = useState<ThemePreference>(readPreference)

  useEffect(() => {
    apply(preference)
    if (preference !== 'system') return
    const mq = window.matchMedia('(prefers-color-scheme: dark)')
    const listener = () => apply('system')
    mq.addEventListener('change', listener)
    return () => mq.removeEventListener('change', listener)
  }, [preference])

  const setPreference = useCallback((p: ThemePreference) => {
    setPref(p)
    try {
      localStorage.setItem(KEY, p)
    } catch {
      /* navegação privada: apenas não persiste */
    }
  }, [])

  return <ThemeContext.Provider value={{ preference, setPreference }}>{children}</ThemeContext.Provider>
}

export function useTheme() {
  const ctx = useContext(ThemeContext)
  if (!ctx) throw new Error('useTheme fora do ThemeProvider')
  return ctx
}

const ORDER: ThemePreference[] = ['light', 'dark', 'system']
const LABEL: Record<ThemePreference, string> = { light: 'Tema claro', dark: 'Tema escuro', system: 'Tema do sistema' }

export function ThemeToggle({ className }: { className?: string }) {
  const { preference, setPreference } = useTheme()
  const next = ORDER[(ORDER.indexOf(preference) + 1) % ORDER.length]
  const Icon = preference === 'light' ? Sun : preference === 'dark' ? Moon : Monitor
  return (
    <button
      type="button"
      onClick={() => setPreference(next)}
      className={cn('grid size-10 place-items-center rounded-xl text-muted transition-colors hover:bg-surface-2 hover:text-fg', className)}
      aria-label={`${LABEL[preference]} (alternar para ${LABEL[next].toLowerCase()})`}
      title={LABEL[preference]}
    >
      <Icon className="size-[1.15rem]" />
    </button>
  )
}
