import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useNavigate, useParams } from 'react-router-dom'
import { getConversation, listMessages } from '../../api/chat'
import { ApiError } from '../../api/client'
import { useModelKey } from '../auth/ModelKeyContext'
import { useSession } from '../auth/SessionContext'
import { USER_TYPE_LABEL } from '../../api/session'
import { ModelKeyPrompt } from '../auth/ModelKeyPrompt'
import { ModelProfilePicker } from './ModelProfilePicker'
import { Markdown } from './Markdown'
import { ToolCallCard } from './ToolCallCard'
import { useTurnStream } from './useTurnStream'

export function ChatView() {
  const { id: conversationId } = useParams()
  const navigate = useNavigate()
  const [draft, setDraft] = useState('')
  const bottomRef = useRef<HTMLDivElement>(null)

  // The message list answers 200 with [] for a conversation that no longer
  // exists, so a stale URL looks like an empty chat until the send fails with a
  // 404. Asking for the conversation itself is what actually detects it —
  // routine in the memory profile, where a restart empties the database.
  const { data: conversation, error: conversationError } = useQuery({
    queryKey: ['conversation', conversationId],
    queryFn: ({ signal }) => getConversation(conversationId!, signal),
    enabled: Boolean(conversationId),
    retry: false,
  })

  useEffect(() => {
    if (conversationError instanceof ApiError && conversationError.status === 404) {
      navigate('/', { replace: true })
    }
  }, [conversationError, navigate])

  const { data: messages } = useQuery({
    queryKey: ['messages', conversationId],
    queryFn: ({ signal }) => listMessages(conversationId!, signal),
    enabled: Boolean(conversationId),
  })

  const { key: modelKey } = useModelKey()
  const { session } = useSession()

  // Nur Zierde, aber eine falsche Uhr faellt sofort auf.
  const [now, setNow] = useState(() => new Date())
  useEffect(() => {
    const id = setInterval(() => setNow(new Date()), 30_000)
    return () => clearInterval(id)
  }, [])
  const { streamingText, status, error, usage, toolCalls, pendingUserText, send, cancel } =
    useTurnStream(conversationId)

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [messages, streamingText])

  if (!conversationId) {
    return (
      <section className="chat empty phoneless">
        <p className="muted">Wähle links eine Unterhaltung oder lege eine neue an.</p>
      </section>
    )
  }

  const streaming = status === 'streaming'

  const submit = (event: React.FormEvent) => {
    event.preventDefault()
    const text = draft.trim()
    if (!text || streaming) return
    setDraft('')
    void send(conversationId, text)
  }

  const clock = now.toLocaleTimeString('de-DE', { hour: '2-digit', minute: '2-digit' })

  return (
    <div className="stage">
      <div className="phone">
        <div className="phone-status">
          <span>{clock}</span>
          <span className="phone-island" aria-hidden="true" />
          <span className="phone-icons" aria-hidden="true">
            ▮▮▮ ▲ ▰
          </span>
        </div>
        <section className="chat">
      <div className="messages">
        {conversation?.userType && (
          <div
            className={
              session && session.userType !== conversation.userType
                ? 'pin-note mismatch'
                : 'pin-note'
            }
          >
            {session && session.userType !== conversation.userType
              ? `Diese Unterhaltung gehört zu ${USER_TYPE_LABEL[conversation.userType]}, ` +
                `angemeldet bist du als ${USER_TYPE_LABEL[session.userType]} — ` +
                'es wird kein Token an Werkzeuge gesendet.'
              : `${USER_TYPE_LABEL[conversation.userType]}`}
          </div>
        )}
        {messages?.map((message) => (
          <article key={message.id} className={`msg ${message.role.toLowerCase()}`}>
            <div className="msg-role">{message.role === 'USER' ? 'Du' : 'Assistent'}</div>
            {message.toolInvocations?.map((invocation) => (
              <ToolCallCard
                key={invocation.id}
                call={{
                  id: invocation.id,
                  serverKey: invocation.serverKey,
                  toolName: invocation.toolName,
                  args: invocation.args,
                  result: invocation.result,
                  ok: invocation.ok,
                  durationMs: invocation.durationMs,
                }}
              />
            ))}
            <div className="msg-text">
              {message.role === 'USER' ? (
                // Was der Nutzer getippt hat, bleibt wörtlich: Sternchen und
                // Rauten sind dort Zeichen, keine Auszeichnung.
                message.text
              ) : (
                <Markdown>{message.text}</Markdown>
              )}
            </div>
            {message.finishReason === 'cancelled' && (
              <div className="msg-note">abgebrochen</div>
            )}
          </article>
        ))}

        {pendingUserText !== null && (
          <article className="msg user">
            <div className="msg-text">{pendingUserText}</div>
          </article>
        )}

        {streaming && (
          <article className="msg assistant">
            {toolCalls.map((call) => (
              <ToolCallCard key={call.id} call={call} />
            ))}
            {streamingText === '' ? (
              // Nothing has arrived yet. A silent gap reads as a hang, so the
              // wait gets its own shape rather than an empty bubble.
              <div className="msg-text thinking" aria-label="Agent denkt nach">
                <span className="dot" />
                <span className="dot" />
                <span className="dot" />
              </div>
            ) : (
              <div className="msg-text">
                <Markdown>{streamingText}</Markdown>
                <span className="cursor" aria-hidden="true" />
              </div>
            )}
          </article>
        )}

        {error && (
          <div className="msg-error" role="alert">
            {error}
          </div>
        )}

        <div ref={bottomRef} />
      </div>

      {!modelKey ? (
        <div className="composer">
          <ModelKeyPrompt reason={status === 'error' ? error : null} />
        </div>
      ) : (
      <form className="composer" onSubmit={submit}>
        {/* The agent is chosen once, at the start. After the first message its
            prompt and tools have shaped the history, so it is fixed and the
            control goes away rather than sitting there disabled. */}
        {(messages?.length ?? 0) === 0 && (
          <ModelProfilePicker conversationId={conversationId} />
        )}
        <textarea
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={(event) => {
            // Enter sends, Shift+Enter inserts a newline.
            if (event.key === 'Enter' && !event.shiftKey) {
              event.preventDefault()
              submit(event)
            }
          }}
          placeholder="Nachricht… (Enter sendet, Shift+Enter für neue Zeile)"
          rows={3}
          disabled={streaming}
        />
        <div className="composer-actions">
          {usage && (
            <span className="muted small">
              {usage.inputTokens} in / {usage.outputTokens} out
            </span>
          )}
          {streaming ? (
            <button type="button" onClick={() => void cancel()}>
              Abbrechen
            </button>
          ) : (
            <button type="submit" disabled={!draft.trim()}>
              Senden
            </button>
          )}
        </div>
      </form>
      )}
        </section>
        <div className="phone-home" aria-hidden="true" />
      </div>
    </div>
  )
}
