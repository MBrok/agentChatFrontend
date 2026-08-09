import { useState } from 'react'

export interface ToolCall {
  id: string
  serverKey: string
  toolName: string
  args: unknown
  /** Absent while the tool is still running. */
  result?: unknown
  ok?: boolean | null
  durationMs?: number | null
}

/**
 * A tool call as a collapsible card: server badge, tool name, arguments, result
 * and duration. This is the main thing that makes MCP feel real to the user
 * (PLAN.md §10), so it renders while the call is still in flight rather than
 * only afterwards.
 */
export function ToolCallCard({ call }: { call: ToolCall }) {
  const [open, setOpen] = useState(false)
  const running = call.result === undefined && call.ok == null

  // The server prefix is already in the name the model called; show the bare
  // name next to the badge instead of repeating it.
  const bareName = call.toolName.startsWith(`${call.serverKey}__`)
    ? call.toolName.slice(call.serverKey.length + 2)
    : call.toolName

  const state = running ? 'running' : call.ok ? 'ok' : 'failed'

  return (
    <div className={`tool-card ${state}`}>
      <button type="button" className="tool-head" onClick={() => setOpen((o) => !o)}>
        <span className="tool-caret" aria-hidden="true">
          {open ? '▾' : '▸'}
        </span>
        <span className="tool-server">{call.serverKey}</span>
        <code className="tool-name">{bareName}</code>
        {running && <span className="tool-state">läuft…</span>}
        {!running && call.ok === false && <span className="tool-state">fehlgeschlagen</span>}
        {typeof call.durationMs === 'number' && (
          <span className="tool-duration">{call.durationMs} ms</span>
        )}
      </button>

      {open && (
        <div className="tool-body">
          <div className="tool-section">
            <span className="tool-label">Argumente</span>
            <pre>{format(call.args)}</pre>
          </div>
          {!running && (
            <div className="tool-section">
              <span className="tool-label">Ergebnis</span>
              <pre>{format(call.result)}</pre>
            </div>
          )}
        </div>
      )}
    </div>
  )
}

function format(value: unknown): string {
  if (value === null || value === undefined) return '—'
  if (typeof value === 'string') return value
  try {
    return JSON.stringify(value, null, 2)
  } catch {
    return String(value)
  }
}
