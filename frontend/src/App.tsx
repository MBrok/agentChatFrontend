import { useQuery } from '@tanstack/react-query'
import { fetchHealth } from './api/health'
import './App.css'

/**
 * Phase 0 shell: proves SPA -> proxy -> Boot -> Postgres end to end. The chat
 * UI replaces this in phase 1.
 */
function App() {
  const { data, error, isPending, refetch, isFetching } = useQuery({
    queryKey: ['health'],
    queryFn: ({ signal }) => fetchHealth(signal),
  })

  return (
    <main className="shell">
      <header>
        <h1>ChatFrontend</h1>
        <p className="subtitle">Phase 0 — toolchain check</p>
      </header>

      {isPending && <p className="muted">Contacting backend…</p>}

      {error && (
        <div className="card status-down">
          <h2>Backend unreachable</h2>
          <p className="muted">{error.message}</p>
          <p className="muted">Is the Boot app running on :8080?</p>
        </div>
      )}

      {data && (
        <div className={data.status === 'UP' ? 'card status-up' : 'card status-down'}>
          <h2>{data.status}</h2>
          <dl>
            <dt>Application</dt>
            <dd>{data.application}</dd>
            <dt>Database</dt>
            <dd>{data.database}</dd>
            <dt>Java</dt>
            <dd>{data.javaVersion}</dd>
            <dt>Checked</dt>
            <dd>{new Date(data.timestamp).toLocaleTimeString()}</dd>
          </dl>
        </div>
      )}

      <button type="button" onClick={() => refetch()} disabled={isFetching}>
        {isFetching ? 'Checking…' : 'Re-check'}
      </button>
    </main>
  )
}

export default App
