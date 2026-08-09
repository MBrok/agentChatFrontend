import { apiGet, apiSend } from './client'

export type ChatMode = 'DIRECT' | 'A2A'

export interface ConversationSummary {
  id: string
  title: string | null
  mode: ChatMode
  modelProfileId: string | null
  updatedAt: string
}

export interface ToolInvocationView {
  id: string
  serverKey: string
  toolName: string
  args: Record<string, unknown> | null
  result: Record<string, unknown> | null
  ok: boolean | null
  durationMs: number | null
}

export interface MessageView {
  id: string
  seq: number
  role: 'USER' | 'ASSISTANT' | 'SYSTEM' | 'TOOL'
  text: string
  finishReason: string | null
  createdAt: string
  toolInvocations: ToolInvocationView[]
}

export interface TurnAccepted {
  turnId: string
  conversationId: string
}

export const listConversations = (signal?: AbortSignal) =>
  apiGet<ConversationSummary[]>('/conversations', signal)

export const createConversation = () =>
  apiSend<ConversationSummary>('POST', '/conversations', {})

export const renameConversation = (id: string, title: string) =>
  apiSend<ConversationSummary>('PATCH', `/conversations/${id}`, { title })

export const deleteConversation = (id: string) =>
  apiSend<void>('DELETE', `/conversations/${id}`)

export const getConversation = (id: string, signal?: AbortSignal) =>
  apiGet<ConversationSummary>(`/conversations/${id}`, signal)

export const listMessages = (id: string, signal?: AbortSignal) =>
  apiGet<MessageView[]>(`/conversations/${id}/messages`, signal)


/**
 * The only call that needs the model key. The SSE stream that follows attaches
 * to an already-running turn and carries no credential — which is just as well,
 * since EventSource cannot set headers.
 */
export const startTurn = (conversationId: string, text: string, modelKey: string) =>
  apiSend<TurnAccepted>('POST', `/conversations/${conversationId}/turns`, { text }, {
    'X-LiteLLM-Key': modelKey,
  })

export const cancelTurn = (turnId: string) =>
  apiSend<void>('POST', `/turns/${turnId}/cancel`)

/** Which MCP servers this conversation may draw tools from. */
export const getConversationMcpServers = (id: string, signal?: AbortSignal) =>
  apiGet<{ serverIds: string[] }>(`/conversations/${id}/mcp-servers`, signal)

export const setConversationMcpServers = (id: string, serverIds: string[]) =>
  apiSend<{ serverIds: string[] }>('PUT', `/conversations/${id}/mcp-servers`, { serverIds })
