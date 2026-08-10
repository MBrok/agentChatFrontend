/**
 * The event protocol emitted by both engines (PLAN.md §3).
 *
 * Mode differences show up as absent event types, never as a different shape —
 * which is what lets one reducer serve both direct and A2A conversations.
 */
export type ChatEvent =
  | { type: 'message_start'; messageId: string }
  | { type: 'text_delta'; text: string }
  | { type: 'thinking_delta'; text: string }
  | { type: 'tool_call'; id: string; server: string; tool: string; args: unknown }
  | { type: 'tool_result'; id: string; ok: boolean; result: unknown; millis: number }
  | { type: 'task_status'; taskId: string; state: string }
  | { type: 'artifact'; id: string; name: string; mediaType: string; href: string }
  | { type: 'usage'; inputTokens: number; outputTokens: number }
  | { type: 'failure'; code: string; message: string }
  | { type: 'message_end'; messageId: string; finishReason: string }

export interface TurnStreamHandlers {
  onEvent: (event: ChatEvent) => void
  /** Called once the stream ends, for any reason. May be async. */
  onClose: (error?: Error) => void | Promise<void>
}

/**
 * Subscribes to a turn's event stream.
 *
 * EventSource cannot issue a POST, which is why the turn is started separately
 * and only its id is streamed here. It also reconnects on its own, so the
 * server keeps finished turns attachable for a few minutes.
 */
export function openTurnStream(turnId: string, handlers: TurnStreamHandlers): () => void {
  const source = new EventSource(`/api/turns/${turnId}/stream`)
  let closed = false

  const close = (error?: Error) => {
    if (closed) return
    closed = true
    source.close()
    void handlers.onClose(error)
  }

  source.addEventListener('chat', (raw) => {
    let event: ChatEvent
    try {
      event = JSON.parse((raw as MessageEvent).data) as ChatEvent
    } catch {
      return
    }
    handlers.onEvent(event)
    // Terminal events: the server closes right after, and letting EventSource
    // see that close would trigger its automatic reconnect.
    if (event.type === 'message_end' || event.type === 'failure') {
      close()
    }
  })

  source.onerror = () => {
    // Fires both on a genuine failure and on the normal end of stream. Anything
    // still open at this point had no terminal event, so it is a real drop.
    close(new Error('Verbindung zum Stream verloren'))
  }

  return () => close()
}
