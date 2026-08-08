import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react'

interface ModelKeyContextValue {
  key: string | null
  setKey: (key: string) => void
  clearKey: () => void
}

const ModelKeyContext = createContext<ModelKeyContextValue | null>(null)

/**
 * Holds the user's model key for the lifetime of the tab.
 *
 * Deliberately React state and nothing else: no localStorage, no sessionStorage,
 * no cookie. The key never touches disk on either side — the server does not
 * store it either, it only forwards it upstream. Reloading the tab means
 * entering it again, which is the price of that guarantee.
 */
export function ModelKeyProvider({ children }: { children: ReactNode }) {
  const [key, setKeyState] = useState<string | null>(null)

  const setKey = useCallback((next: string) => setKeyState(next.trim() || null), [])
  const clearKey = useCallback(() => setKeyState(null), [])

  const value = useMemo(() => ({ key, setKey, clearKey }), [key, setKey, clearKey])

  return <ModelKeyContext.Provider value={value}>{children}</ModelKeyContext.Provider>
}

export function useModelKey(): ModelKeyContextValue {
  const context = useContext(ModelKeyContext)
  if (!context) {
    throw new Error('useModelKey muss innerhalb von ModelKeyProvider verwendet werden')
  }
  return context
}
