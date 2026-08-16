import { apiGet, apiSend } from './client'

export type A2aAuthType = 'NONE' | 'BEARER' | 'API_KEY'

export interface A2aAgent {
  id: string
  name: string
  baseUrl: string
  authType: A2aAuthType
  /** Masked placeholder when one is stored, null otherwise. Never the value. */
  credential: string | null
  card: Record<string, unknown> | null
  cardFetchedAt: string | null
  skills: string[]
  streaming: boolean
}

export interface A2aAgentRequest {
  name: string
  baseUrl: string
  authType: A2aAuthType
  /** Omit to leave the stored credential untouched. */
  credential?: string
}

export interface CardProbeResult {
  ok: boolean
  error: string | null
  name: string | null
  skills: string[]
  streaming: boolean
}

const BASE = '/settings/a2a-agents'

export const listA2aAgents = (signal?: AbortSignal) => apiGet<A2aAgent[]>(BASE, signal)

export const createA2aAgent = (body: A2aAgentRequest) => apiSend<A2aAgent>('POST', BASE, body)

export const updateA2aAgent = (id: string, body: A2aAgentRequest) =>
  apiSend<A2aAgent>('PUT', `${BASE}/${id}`, body)

export const deleteA2aAgent = (id: string) => apiSend<void>('DELETE', `${BASE}/${id}`)

export const refreshAgentCard = (id: string) =>
  apiSend<CardProbeResult>('POST', `${BASE}/${id}/refresh-card`)

/** Switches a conversation between the local loop and a remote agent. */
export const setConversationMode = (
  conversationId: string,
  mode: 'DIRECT' | 'A2A',
  a2aAgentId: string | null,
) => apiSend<unknown>('PUT', `/conversations/${conversationId}/mode`, { mode, a2aAgentId })
