import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { apiGet, apiSend } from '../../api/client'

interface ModelBaseConfig {
  baseUrl: string
  model: string
  temperature: number
}

const getModelBase = (signal?: AbortSignal) => apiGet<ModelBaseConfig>('/settings/model', signal)

const updateModelBase = (body: Partial<ModelBaseConfig>) =>
  apiSend<ModelBaseConfig>('PUT', '/settings/model', body)

/**
 * The defaults every conversation without an agent falls back to.
 *
 * Changing these takes effect immediately — no restart — which is the whole
 * point of them living in the database rather than in a config file.
 */
export function ModelBaseSettingsPage() {
  const queryClient = useQueryClient()

  const { data, isPending } = useQuery({
    queryKey: ['model-base'],
    queryFn: ({ signal }) => getModelBase(signal),
  })

  const [baseUrl, setBaseUrl] = useState('')
  const [model, setModel] = useState('')
  const [temperature, setTemperature] = useState('')

  // Seeded from the server rather than kept in sync with it: this is a form,
  // and overwriting what someone is typing would be worse than a stale field.
  useEffect(() => {
    if (data) {
      setBaseUrl(data.baseUrl)
      setModel(data.model)
      setTemperature(String(data.temperature))
    }
  }, [data])

  const save = useMutation({
    mutationFn: () =>
      updateModelBase({
        baseUrl: baseUrl.trim(),
        model: model.trim(),
        temperature: temperature === '' ? undefined : Number(temperature),
      }),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ['model-base'] }),
  })

  return (
    <section className="settings">
      <header className="settings-header">
        <div>
          <h1>Modell</h1>
          <p className="muted small">
            Standardwerte für Unterhaltungen ohne eigenen Agenten. Änderungen greifen
            sofort, ein Neustart ist nicht nötig.
          </p>
        </div>
        <Link to="/" className="secondary-link">
          ← Zum Chat
        </Link>
      </header>

      {isPending && <p className="muted">Lade…</p>}

      {data && (
        <form
          className="mcp-form"
          onSubmit={(event) => {
            event.preventDefault()
            save.mutate()
          }}
        >
          <label>
            Basis-URL
            <input
              type="url"
              value={baseUrl}
              onChange={(e) => setBaseUrl(e.target.value)}
              placeholder="http://spark-3182:4000"
              required
            />
            <span className="hint">
              Der LiteLLM-Proxy. Wird sie geändert, verwirft die Anwendung ihre
              zwischengespeicherten Verbindungen — sonst würden sie weiter auf die alte
              Adresse zeigen.
            </span>
          </label>

          <label>
            Standardmodell
            <input value={model} onChange={(e) => setModel(e.target.value)} required />
          </label>

          <label>
            Standard-Temperatur
            <input
              type="number"
              step="0.1"
              min="0"
              max="2"
              value={temperature}
              onChange={(e) => setTemperature(e.target.value)}
            />
          </label>

          <div className="mcp-form-actions">
            <span className="spacer" />
            <button type="submit" disabled={save.isPending}>
              {save.isPending ? 'Speichere…' : 'Speichern'}
            </button>
          </div>

          {save.isSuccess && !save.isPending && (
            <p className="probe-result ok">Gespeichert. Der nächste Turn nutzt die neuen Werte.</p>
          )}
          {save.error && (
            <p className="probe-error">
              {save.error instanceof Error ? save.error.message : 'Speichern fehlgeschlagen.'}
            </p>
          )}

          <p className="hint">
            Der API-Key steht hier bewusst nicht: er kommt pro Anfrage aus dem Browser
            und wird nirgends gespeichert.
          </p>
        </form>
      )}
    </section>
  )
}
