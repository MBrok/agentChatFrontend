import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import {
  createModelProfile,
  deleteModelProfile,
  listModelProfiles,
  updateModelProfile,
  type ModelProfile,
  type ModelProfileRequest,
} from '../../api/profiles'

export function ModelProfilePage() {
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState<ModelProfile | 'new' | null>(null)

  const { data: profiles, isPending } = useQuery({
    queryKey: ['model-profiles'],
    queryFn: ({ signal }) => listModelProfiles(signal),
  })

  const invalidate = () => queryClient.invalidateQueries({ queryKey: ['model-profiles'] })

  const save = useMutation({
    mutationFn: (body: ModelProfileRequest) =>
      editing && editing !== 'new' ? updateModelProfile(editing.id, body) : createModelProfile(body),
    onSuccess: () => {
      void invalidate()
      setEditing(null)
    },
  })

  const remove = useMutation({
    mutationFn: deleteModelProfile,
    onSuccess: () => void invalidate(),
  })

  return (
    <section className="settings">
      <header className="settings-header">
        <div>
          <h1>Lokale Agenten</h1>
          <p className="muted small">
            Systemprompt und Modelleinstellungen für den lokalen Agenten. Eine
            Unterhaltung ohne Agenten läuft auf den Standardwerten.
          </p>
        </div>
        <Link to="/" className="secondary-link">
          ← Zum Chat
        </Link>
      </header>

      {isPending && <p className="muted">Lade…</p>}
      {profiles?.length === 0 && <p className="muted small">Noch keine lokalen Agenten.</p>}

      <ul className="mcp-list">
        {profiles?.map((profile) => (
          <li key={profile.id} className="mcp-item">
            <div className="mcp-item-head">
              <strong>{profile.name}</strong>
              <code className="muted small">{profile.modelId}</code>
              {profile.temperature != null && (
                <span className="muted small">T {profile.temperature}</span>
              )}
              {profile.maxTokens != null && (
                <span className="muted small">max {profile.maxTokens}</span>
              )}
            </div>
            {profile.systemPrompt ? (
              <details>
                <summary>Systemprompt</summary>
                <pre className="prompt-preview">{profile.systemPrompt}</pre>
              </details>
            ) : (
              <div className="muted small">Kein Systemprompt</div>
            )}
            <div className="mcp-item-actions">
              <button type="button" className="secondary" onClick={() => setEditing(profile)}>
                Bearbeiten
              </button>
              <button
                type="button"
                className="secondary danger"
                onClick={() => remove.mutate(profile.id)}
              >
                Löschen
              </button>
            </div>
          </li>
        ))}
      </ul>

      {editing ? (
        <ProfileForm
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
          + Lokalen Agenten hinzufügen
        </button>
      )}
    </section>
  )
}

function ProfileForm({
  existing,
  onSubmit,
  onCancel,
  pending,
  error,
}: {
  existing?: ModelProfile
  onSubmit: (body: ModelProfileRequest) => void
  onCancel: () => void
  pending: boolean
  error: string | null
}) {
  const [name, setName] = useState(existing?.name ?? '')
  const [modelId, setModelId] = useState(existing?.modelId ?? '')
  const [systemPrompt, setSystemPrompt] = useState(existing?.systemPrompt ?? '')
  const [temperature, setTemperature] = useState(existing?.temperature?.toString() ?? '')
  const [maxTokens, setMaxTokens] = useState(existing?.maxTokens?.toString() ?? '')

  return (
    <form
      className="mcp-form"
      onSubmit={(event) => {
        event.preventDefault()
        onSubmit({
          name: name.trim(),
          modelId: modelId.trim() || undefined,
          systemPrompt: systemPrompt.trim() || undefined,
          temperature: temperature === '' ? null : Number(temperature),
          maxTokens: maxTokens === '' ? null : Number(maxTokens),
        })
      }}
    >
      <h3>{existing ? 'Lokalen Agenten bearbeiten' : 'Neuer lokaler Agent'}</h3>

      <label>
        Name
        <input value={name} onChange={(e) => setName(e.target.value)} required />
      </label>

      <label>
        Modell
        <input
          value={modelId}
          onChange={(e) => setModelId(e.target.value)}
          placeholder="gemma-4-31B-it"
        />
        <span className="hint">Leer lassen für das Standardmodell der Installation.</span>
      </label>

      <label>
        Systemprompt
        <textarea
          value={systemPrompt}
          onChange={(e) => setSystemPrompt(e.target.value)}
          rows={7}
          placeholder="Du bist…"
        />
      </label>

      <div className="field-row">
        <label>
          Temperatur
          <input
            type="number"
            step="0.1"
            min="0"
            max="2"
            value={temperature}
            onChange={(e) => setTemperature(e.target.value)}
            placeholder="0.7"
          />
        </label>
        <label>
          Max. Tokens
          <input
            type="number"
            min="1"
            value={maxTokens}
            onChange={(e) => setMaxTokens(e.target.value)}
            placeholder="unbegrenzt"
          />
        </label>
      </div>

      <div className="mcp-form-actions">
        <span className="spacer" />
        <button type="button" className="secondary" onClick={onCancel}>
          Abbrechen
        </button>
        <button type="submit" disabled={pending || !name.trim()}>
          {pending ? 'Speichere…' : 'Speichern'}
        </button>
      </div>

      {error && <p className="probe-error">{error}</p>}
    </form>
  )
}
