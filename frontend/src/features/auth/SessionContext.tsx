import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react'
import { currentSession, signIn, signOut, type Session, type UserType } from '../../api/session'
import { ApiError } from '../../api/client'

interface SessionContextValue {
  session: Session | null
  /** True until the stored id has been checked against the server. */
  checking: boolean
  signInAs: (username: string, password: string, userType: UserType) => Promise<void>
  signOutNow: () => Promise<void>
}

const SessionContext = createContext<SessionContextValue | null>(null)

const STORAGE_KEY = 'session-id'

/**
 * Holds the signed-in session.
 *
 * The session id is kept in sessionStorage so a page reload does not sign you
 * out — but it is only an id, not a token: the bearer token never leaves the
 * server. On mount the id is checked against the server, which is what makes a
 * server restart force a fresh sign-in rather than leaving a dead id in place.
 */
export function SessionProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null)
  const [checking, setChecking] = useState(true)

  useEffect(() => {
    const stored = sessionStorage.getItem(STORAGE_KEY)
    if (!stored) {
      setChecking(false)
      return
    }
    let cancelled = false
    currentSession(stored)
      .then((found) => {
        if (!cancelled) setSession(found)
      })
      .catch((error) => {
        // 404 means the server has restarted since. Anything else is not worth
        // holding a possibly dead id for either.
        if (!(error instanceof ApiError) || error.status === 404) {
          sessionStorage.removeItem(STORAGE_KEY)
        }
      })
      .finally(() => {
        if (!cancelled) setChecking(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  const signInAs = useCallback(
    async (username: string, password: string, userType: UserType) => {
      const created = await signIn(username, password, userType)
      sessionStorage.setItem(STORAGE_KEY, created.sessionId)
      setSession(created)
    },
    [],
  )

  const signOutNow = useCallback(async () => {
    const id = session?.sessionId
    setSession(null)
    sessionStorage.removeItem(STORAGE_KEY)
    if (id) {
      try {
        await signOut(id)
      } catch {
        // Already gone server-side; the local state is what matters here.
      }
    }
  }, [session])

  const value = useMemo(
    () => ({ session, checking, signInAs, signOutNow }),
    [session, checking, signInAs, signOutNow],
  )

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>
}

export function useSession(): SessionContextValue {
  const context = useContext(SessionContext)
  if (!context) {
    throw new Error('useSession muss innerhalb von SessionProvider verwendet werden')
  }
  return context
}
