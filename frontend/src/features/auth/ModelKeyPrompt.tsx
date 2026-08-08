import { useState } from 'react'
import { useModelKey } from './ModelKeyContext'

/** Asks for the key once per session, before the first turn can be sent. */
export function ModelKeyPrompt({ reason }: { reason?: string | null }) {
  const { setKey } = useModelKey()
  const [draft, setDraft] = useState('')

  return (
    <form
      className="key-prompt"
      onSubmit={(event) => {
        event.preventDefault()
        if (draft.trim()) setKey(draft)
      }}
    >
      <h2>LiteLLM-Key</h2>
      {reason ? (
        <p className="muted small">{reason}</p>
      ) : (
        <p className="muted small">
          Wird nur für diese Sitzung im Arbeitsspeicher gehalten — nicht gespeichert,
          weder im Browser noch auf dem Server.
        </p>
      )}
      <div className="key-row">
        <input
          type="password"
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
          placeholder="sk-…"
          autoFocus
          autoComplete="off"
        />
        <button type="submit" disabled={!draft.trim()}>
          Weiter
        </button>
      </div>
    </form>
  )
}
