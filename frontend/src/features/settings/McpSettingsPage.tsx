import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import {
  createMcpServer,
  deleteMcpServer,
  listMcpServers,
  reconnectMcpServer,
  testMcpServer,
  updateMcpServer,
  type McpServer,
  type McpServerRequest,
  type ProbeResult,
} from '../../api/mcp'
import { McpServerForm } from './McpServerForm'

const STATUS_LABEL: Record<McpServer['status'], string> = {
  READY: 'bereit',
  CONNECTING: 'verbindet',
  FAILED: 'fehlgeschlagen',
  DISCONNECTED: 'getrennt',
}

export function McpSettingsPage() {
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState<McpServer | 'new' | null>(null)
  const [testResults, setTestResults] = useState<Record<string, ProbeResult>>({})

  const { data: servers, isPending } = useQuery({
    queryKey: ['mcp-servers'],
    queryFn: ({ signal }) => listMcpServers(signal),
    // Statuses settle asynchronously after a save, so poll while the page is open.
    refetchInterval: 4000,
  })

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ['mcp-servers'] })

  const save = useMutation({
    mutationFn: (body: McpServerRequest) =>
      editing && editing !== 'new'
        ? updateMcpServer(editing.id, body)
        : createMcpServer(body),
    onSuccess: () => {
      void invalidate()
      setEditing(null)
    },
  })

  const remove = useMutation({
    mutationFn: deleteMcpServer,
    onSuccess: () => void invalidate(),
  })

  const reconnect = useMutation({
    mutationFn: reconnectMcpServer,
    onSuccess: () => void invalidate(),
  })

  const test = useMutation({
    mutationFn: async (id: string) => ({ id, result: await testMcpServer(id) }),
    onSuccess: ({ id, result }) => setTestResults((c) => ({ ...c, [id]: result })),
  })

  return (
    <section className="settings">
      <header className="settings-header">
        <div>
          <h1>MCP-Server</h1>
          <p className="muted small">
            Werkzeuge, die dem Modell zur Verfügung stehen. Noch nicht mit dem Chat
            verbunden — das kommt in Phase 3.
          </p>
        </div>
        <Link to="/" className="secondary-link">
          ← Zum Chat
        </Link>
      </header>

      {isPending && <p className="muted">Lade…</p>}

      <ul className="mcp-list">
        {servers?.map((server) => (
          <li key={server.id} className="mcp-item">
            <div className="mcp-item-head">
              <span className={`badge ${server.status.toLowerCase()}`}>
                {STATUS_LABEL[server.status]}
              </span>
              <strong>{server.displayName}</strong>
              <code className="muted small">{server.key}</code>
              {!server.enabled && <span className="muted small">(deaktiviert)</span>}
            </div>

            <div className="muted small mcp-url">{server.url}</div>

            {server.lastError && <div className="probe-error small">{server.lastError}</div>}

            {server.tools.length > 0 && (
              <details>
                <summary>{server.tools.length} Tool(s)</summary>
                <ul className="tool-list">
                  {server.tools.map((tool) => (
                    <li key={tool.name}>
                      <code>{tool.name}</code>
                      {tool.description && <span className="muted"> — {tool.description}</span>}
                    </li>
                  ))}
                </ul>
              </details>
            )}

            {testResults[server.id] && (
              <div className={testResults[server.id].ok ? 'probe-result ok' : 'probe-result failed'}>
                {testResults[server.id].ok
                  ? `Test erfolgreich — ${testResults[server.id].tools.length} Tool(s)`
                  : `Test fehlgeschlagen: ${testResults[server.id].error}`}
              </div>
            )}

            <div className="mcp-item-actions">
              <button type="button" className="secondary" onClick={() => setEditing(server)}>
                Bearbeiten
              </button>
              <button
                type="button"
                className="secondary"
                onClick={() => test.mutate(server.id)}
                disabled={test.isPending}
              >
                Testen
              </button>
              <button
                type="button"
                className="secondary"
                onClick={() => reconnect.mutate(server.id)}
                disabled={reconnect.isPending}
              >
                Neu verbinden
              </button>
              <button
                type="button"
                className="secondary danger"
                onClick={() => remove.mutate(server.id)}
              >
                Löschen
              </button>
            </div>
          </li>
        ))}
      </ul>

      {editing ? (
        <McpServerForm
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
          + Server hinzufügen
        </button>
      )}
    </section>
  )
}
