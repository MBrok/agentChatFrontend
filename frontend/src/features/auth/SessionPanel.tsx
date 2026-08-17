import { useState } from 'react'
import { USER_TYPE_LABEL, type UserType } from '../../api/session'
import { useSession } from './SessionContext'

/**
 * Identity in the sidebar: who you are, or that you are nobody.
 *
 * Anonymous is a first-class choice rather than a failure to sign in — the form
 * can always be dismissed, and signing in later is the same button.
 */
export function SessionPanel({ collapsed }: { collapsed: boolean }) {
  const { session, checking, signInAs, signOutNow } = useSession()
  const [open, setOpen] = useState(false)

  if (checking) {
    return <div className="session-panel muted small">…</div>
  }

  if (collapsed) {
    return (
      <div className="session-panel" title={session ? session.username : 'Anonym'}>
        <span className={session ? 'session-dot on' : 'session-dot'} aria-hidden="true" />
      </div>
    )
  }

  if (open && !session) {
    return <SignInForm onDone={() => setOpen(false)} onSubmit={signInAs} />
  }

  return (
    <div className="session-panel">
      {session ? (
        <>
          <div className="session-who">
            <span className="session-dot on" aria-hidden="true" />
            <span className="session-name">{session.username}</span>
          </div>
          <div className="session-meta">
            <span>{USER_TYPE_LABEL[session.userType]}</span>
            <button type="button" className="linklike" onClick={() => void signOutNow()}>
              abmelden
            </button>
          </div>
        </>
      ) : (
        <>
          <div className="session-who">
            <span className="session-dot" aria-hidden="true" />
            <span className="session-name muted">Anonym</span>
          </div>
          <div className="session-meta">
            <span className="muted">kein Token an Werkzeuge</span>
            <button type="button" className="linklike" onClick={() => setOpen(true)}>
              anmelden
            </button>
          </div>
        </>
      )}
    </div>
  )
}

function SignInForm({
  onDone,
  onSubmit,
}: {
  onDone: () => void
  onSubmit: (username: string, password: string, userType: UserType) => Promise<void>
}) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [userType, setUserType] = useState<UserType>('ENDKUNDE')
  const [error, setError] = useState<string | null>(null)
  const [pending, setPending] = useState(false)

  return (
    <form
      className="session-form"
      onSubmit={async (event) => {
        event.preventDefault()
        setPending(true)
        setError(null)
        try {
          await onSubmit(username.trim(), password, userType)
          onDone()
        } catch (e) {
          setError(e instanceof Error ? e.message : 'Anmeldung fehlgeschlagen')
        } finally {
          setPending(false)
        }
      }}
    >
      <input
        placeholder="Benutzername"
        value={username}
        onChange={(e) => setUsername(e.target.value)}
        autoFocus
        required
      />
      <input
        type="password"
        placeholder="Passwort"
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        autoComplete="off"
        required
      />
      <select value={userType} onChange={(e) => setUserType(e.target.value as UserType)}>
        <option value="ENDKUNDE">Endkunde</option>
        <option value="MITARBEITER">Mitarbeiter</option>
      </select>

      <div className="session-form-actions">
        <button type="button" className="linklike" onClick={onDone}>
          anonym bleiben
        </button>
        <button type="submit" disabled={pending || !username.trim() || !password}>
          {pending ? '…' : 'Anmelden'}
        </button>
      </div>

      {error && <p className="probe-error small">{error}</p>}
    </form>
  )
}
