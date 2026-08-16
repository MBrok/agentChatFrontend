import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import {
  createA2aAgent,
  deleteA2aAgent,
  listA2aAgents,
  refreshAgentCard,
  updateA2aAgent,
  type A2aAgent,
  type A2aAgentRequest,
  type A2aAuthType,
  type CardProbeResult,
} from '../../api/agents'

/**
 * Remote agents (PLAN.md §6). The counterpart to the local ones: those run
 * here with a prompt and tools, these own their own model entirely.
 */
export function A2aAgentPage() {
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState<A2aAgent | 'new' | null>(null)
  const [probes, setProbes] = useState<Record<string, CardProbeResult>>({})

  const { data: agents, isPending } = useQuery({
    queryKey: ['a2a-agents'],
    queryFn: ({ signal }) => listA2aAgents(signal),
  })

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ['a2a-agents'] })

  const save = useMutation({
    mutationFn: (body: A2aAgentRequest) =>
      editing && editing !== 'new' ? updateA2aAgent(editing.id, body) : createA2aAgent(body),
    onSuccess: () => {
      void invalidate()
      setEditing(null)
    },
  })

  const remove = useMutation({ mutationFn: deleteA2aAgent, onSuccess: () => void invalidate() })

  const refresh = useMutation({
    mutationFn: async (id: string) => ({ id, result: await refreshAgentCard(id) }),
    onSuccess: ({ id, result }) => {
      setProbes((current) => ({ ...current, [id]: result }))
      void invalidate()
    },
  })

  return (
    <section className="settings">
      <header className="settings-header">
        <div>
          <h1>Remote-Agenten</h1>
          <p className="muted small">
            Agenten nach dem A2A-Protokoll. Sie bringen ihr eigenes Modell und ihre
            eigenen Werkzeuge mit — hier läuft dann kein lokaler Modellaufruf mehr.
          </p>
        </div>
        <Link to="/" className="secondary-link">
          ← Zum Chat
        </Link>
      </header>

      {isPending && <p className="muted">Lade…</p>}
      {agents?.length === 0 && <p className="muted small">Noch keine Remote-Agenten.</p>}

      <ul className="mcp-list">
        {agents?.map((agent) => (
          <li key={agent.id} className="mcp-item">
            <div className="mcp-item-head">
              <span className={agent.card ? 'badge ready' : 'badge failed'}>
                {agent.card ? 'Karte geladen' : 'keine Karte'}
              </span>
              <strong>{agent.name}</strong>
              {agent.streaming && <span className="muted small">Streaming</span>}
              {agent.credential && <span className="muted small">mit Zugangsdaten</span>}
            </div>

            <div className="muted small mcp-url">{agent.baseUrl}</div>

            {agent.skills.length > 0 && (
              <details>
                <summary>{agent.skills.length} Fähigkeit(en)</summary>
                <ul className="tool-list">
                  {agent.skills.map((skill) => (
                    <li key={skill}>{skill}</li>
                  ))}
                </ul>
              </details>
            )}

            {probes[agent.id] && (
              <div className={probes[agent.id].ok ? 'probe-result ok' : 'probe-result failed'}>
                {probes[agent.id].ok
                  ? `Karte geladen: ${probes[agent.id].name ?? agent.name}`
                  : `Nicht erreichbar: ${probes[agent.id].error}`}
              </div>
            )}

            <div className="mcp-item-actions">
              <button type="button" className="secondary" onClick={() => setEditing(agent)}>
                Bearbeiten
              </button>
              <button
                type="button"
                className="secondary"
                onClick={() => refresh.mutate(agent.id)}
                disabled={refresh.isPending}
              >
                Karte neu laden
              </button>
              <button
                type="button"
                className="secondary danger"
                onClick={() => remove.mutate(agent.id)}
              >
                Löschen
              </button>
            </div>
          </li>
        ))}
      </ul>

      {editing ? (
        <AgentForm
          existing={editing === 'new' ? undefined : editing}
          onSubmit={(body) => save.mutate(body)}
          onCancel={() => {
            save.reset()
            setEditing(null)
          }}
          pending={save.isPending}
          error={save.error instanceof Error ? save.error.message : null}
        />
      ) : (
        <button type="button" onClick={() => setEditing('new')}>
          + Remote-Agenten hinzufügen
        </button>
      )}
    </section>
  )
}

function AgentForm({
  existing,
  onSubmit,
  onCancel,
  pending,
  error,
}: {
  existing?: A2aAgent
  onSubmit: (body: A2aAgentRequest) => void
  onCancel: () => void
  pending: boolean
  error: string | null
}) {
  const [name, setName] = useState(existing?.name ?? '')
  const [baseUrl, setBaseUrl] = useState(existing?.baseUrl ?? '')
  const [authType, setAuthType] = useState<A2aAuthType>(existing?.authType ?? 'NONE')
  const [credential, setCredential] = useState('')

  return (
    <form
      className="mcp-form"
      onSubmit={(event) => {
        event.preventDefault()
        onSubmit({
          name: name.trim(),
          baseUrl: baseUrl.trim(),
          authType,
          // Empty means unchanged, so an existing credential is not wiped by
          // saving the form without retyping it.
          credential: credential.trim() || undefined,
        })
      }}
    >
      <h3>{existing ? 'Remote-Agenten bearbeiten' : 'Neuer Remote-Agent'}</h3>

      <label>
        Name
        <input value={name} onChange={(e) => setName(e.target.value)} required />
      </label>

      <label>
        Basis-URL
        <input
          type="url"
          value={baseUrl}
          onChange={(e) => setBaseUrl(e.target.value)}
          placeholder="http://localhost:9999"
          required
        />
        <span className="hint">
          Ohne Pfad. Die Agent-Karte wird unter <code>/.well-known/agent-card.json</code>{' '}
          gesucht und danach zwischengespeichert.
        </span>
      </label>

      <label>
        Authentifizierung
        <select value={authType} onChange={(e) => setAuthType(e.target.value as A2aAuthType)}>
          <option value="NONE">keine</option>
          <option value="BEARER">Bearer-Token</option>
          <option value="API_KEY">API-Key</option>
        </select>
      </label>

      {authType !== 'NONE' && (
        <label>
          Zugangsdaten
          <input
            type="password"
            value={credential}
            onChange={(e) => setCredential(e.target.value)}
            placeholder={existing?.credential ? '•••••••• (unverändert)' : ''}
            autoComplete="off"
          />
          <span className="hint">
            Verschlüsselt gespeichert und nie zurückgeliefert. Leer lassen behält den
            bisherigen Wert.
          </span>
        </label>
      )}

      <div className="mcp-form-actions">
        <span className="spacer" />
        <button type="button" className="secondary" onClick={onCancel}>
          Abbrechen
        </button>
        <button type="submit" disabled={pending || !name.trim() || !baseUrl.trim()}>
          {pending ? 'Speichere…' : 'Speichern'}
        </button>
      </div>

      {error && <p className="probe-error">{error}</p>}
      <p className="hint">
        Ein Agent, der gerade nicht erreichbar ist, lässt sich trotzdem speichern — die
        Karte wird dann beim nächsten „Karte neu laden“ geholt.
      </p>
    </form>
  )
}
