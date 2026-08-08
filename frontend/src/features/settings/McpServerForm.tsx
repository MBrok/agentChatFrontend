import { useState } from 'react'
import {
  probeMcpServer,
  type McpServer,
  type McpServerRequest,
  type McpTransport,
  type ProbeResult,
} from '../../api/mcp'

interface HeaderRow {
  name: string
  value: string
}

interface Props {
  existing?: McpServer
  onSubmit: (body: McpServerRequest) => void
  onCancel: () => void
  pending: boolean
  error?: string | null
}

export function McpServerForm({ existing, onSubmit, onCancel, pending, error }: Props) {
  const [key, setKey] = useState(existing?.key ?? '')
  const [displayName, setDisplayName] = useState(existing?.displayName ?? '')
  const [transport, setTransport] = useState<McpTransport>(
    existing?.transport ?? 'STREAMABLE_HTTP',
  )
  const [url, setUrl] = useState(existing?.url ?? '')
  const [enabled, setEnabled] = useState(existing?.enabled ?? true)
  const [rows, setRows] = useState<HeaderRow[]>([])
  // Editing a server whose headers we cannot read back: leave them alone unless
  // the user actively touches them.
  const [headersTouched, setHeadersTouched] = useState(!existing)
  const [probe, setProbe] = useState<ProbeResult | null>(null)
  const [probing, setProbing] = useState(false)

  const headers = () =>
    Object.fromEntries(
      rows.filter((r) => r.name.trim()).map((r) => [r.name.trim(), r.value]),
    )

  const updateRow = (index: number, patch: Partial<HeaderRow>) => {
    setHeadersTouched(true)
    setRows((current) => current.map((row, i) => (i === index ? { ...row, ...patch } : row)))
  }

  const runProbe = async () => {
    setProbing(true)
    setProbe(null)
    try {
      setProbe(await probeMcpServer({ key: key || 'probe', transport, url, headers: headers() }))
    } catch (e) {
      setProbe({ ok: false, error: e instanceof Error ? e.message : String(e), tools: [] })
    } finally {
      setProbing(false)
    }
  }

  return (
    <form
      className="mcp-form"
      onSubmit={(event) => {
        event.preventDefault()
        onSubmit({
          key: key.trim(),
          displayName: displayName.trim(),
          transport,
          url: url.trim(),
          headers: headersTouched ? headers() : undefined,
          enabled,
        })
      }}
    >
      <h3>{existing ? 'Server bearbeiten' : 'Neuer MCP-Server'}</h3>

      <label>
        Anzeigename
        <input value={displayName} onChange={(e) => setDisplayName(e.target.value)} required />
      </label>

      <label>
        Schlüssel
        <input
          value={key}
          onChange={(e) => setKey(e.target.value)}
          pattern="[a-z0-9_]+"
          title="Nur Kleinbuchstaben, Ziffern und Unterstriche"
          required
        />
        <span className="hint">
          Wird den Toolnamen vorangestellt, damit zwei Server mit gleichnamigen Tools
          nicht kollidieren.
        </span>
      </label>

      <label>
        Transport
        <select value={transport} onChange={(e) => setTransport(e.target.value as McpTransport)}>
          <option value="STREAMABLE_HTTP">Streamable HTTP</option>
          <option value="SSE">SSE (veraltet)</option>
        </select>
      </label>

      <label>
        URL
        <input
          type="url"
          value={url}
          onChange={(e) => setUrl(e.target.value)}
          placeholder="http://localhost:3001/mcp"
          required
        />
      </label>

      <fieldset className="headers">
        <legend>Header</legend>
        {existing && existing.headerNames.length > 0 && !headersTouched && (
          <p className="hint">
            Gespeichert: {existing.headerNames.join(', ')} (Werte werden nie zurückgegeben).
            Unverändert lassen oder unten neu setzen.
          </p>
        )}
        {rows.map((row, index) => (
          <div className="header-row" key={index}>
            <input
              placeholder="Name"
              value={row.name}
              onChange={(e) => updateRow(index, { name: e.target.value })}
            />
            <input
              placeholder="Wert"
              type="password"
              value={row.value}
              onChange={(e) => updateRow(index, { value: e.target.value })}
            />
            <button
              type="button"
              onClick={() => {
                setHeadersTouched(true)
                setRows((current) => current.filter((_, i) => i !== index))
              }}
              aria-label="Header entfernen"
            >
              ×
            </button>
          </div>
        ))}
        <button
          type="button"
          className="secondary"
          onClick={() => {
            setHeadersTouched(true)
            setRows((current) => [...current, { name: '', value: '' }])
          }}
        >
          + Header
        </button>
      </fieldset>

      <label className="inline">
        <input type="checkbox" checked={enabled} onChange={(e) => setEnabled(e.target.checked)} />
        Aktiviert
      </label>

      <div className="mcp-form-actions">
        <button type="button" className="secondary" onClick={runProbe} disabled={!url || probing}>
          {probing ? 'Teste…' : 'Verbindung testen'}
        </button>
        <span className="spacer" />
        <button type="button" className="secondary" onClick={onCancel}>
          Abbrechen
        </button>
        <button type="submit" disabled={pending}>
          {pending ? 'Speichere…' : 'Speichern'}
        </button>
      </div>

      {error && <p className="probe-error">{error}</p>}

      {probe && (
        <div className={probe.ok ? 'probe-result ok' : 'probe-result failed'}>
          {probe.ok ? (
            <>
              <strong>Verbindung erfolgreich — {probe.tools.length} Tool(s)</strong>
              <ul>
                {probe.tools.map((tool) => (
                  <li key={tool.name}>
                    <code>{tool.name}</code>
                    {tool.description && <span> — {tool.description}</span>}
                  </li>
                ))}
              </ul>
            </>
          ) : (
            <>
              <strong>Verbindung fehlgeschlagen</strong>
              <p>{probe.error}</p>
            </>
          )}
        </div>
      )}
    </form>
  )
}
