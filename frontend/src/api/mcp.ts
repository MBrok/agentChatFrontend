import { apiGet, apiSend } from './client'

export type McpTransport = 'STREAMABLE_HTTP' | 'SSE'
export type McpStatus = 'DISCONNECTED' | 'CONNECTING' | 'READY' | 'FAILED'

export interface ToolView {
  name: string
  title: string | null
  description: string | null
}

export interface McpServer {
  id: string
  key: string
  displayName: string
  transport: McpTransport
  url: string
  enabled: boolean
  /** Names only — the API never returns header values. */
  headerNames: string[]
  headerValues: string | null
  status: McpStatus
  lastError: string | null
  lastCheckedAt: string | null
  tools: ToolView[]
}

export interface McpServerRequest {
  key: string
  displayName: string
  transport: McpTransport
  url: string
  /** Omit to keep stored headers; empty object clears them. */
  headers?: Record<string, string>
  enabled: boolean
}

export interface ProbeResult {
  ok: boolean
  error: string | null
  tools: ToolView[]
}

export interface ConnectionHealth {
  id: string
  key: string
  displayName: string
  status: McpStatus
  lastError: string | null
  lastCheckedAt: string | null
  toolCount: number
}

const BASE = '/settings/mcp-servers'

export const listMcpServers = (signal?: AbortSignal) => apiGet<McpServer[]>(BASE, signal)

export const createMcpServer = (body: McpServerRequest) =>
  apiSend<McpServer>('POST', BASE, body)

export const updateMcpServer = (id: string, body: McpServerRequest) =>
  apiSend<McpServer>('PUT', `${BASE}/${id}`, body)

export const deleteMcpServer = (id: string) => apiSend<void>('DELETE', `${BASE}/${id}`)

/** Tests an unsaved definition. Never persists. */
export const probeMcpServer = (body: Omit<McpServerRequest, 'enabled' | 'displayName'>) =>
  apiSend<ProbeResult>('POST', `${BASE}/probe`, body)

/** Re-tests a stored server using its saved headers. */
export const testMcpServer = (id: string) =>
  apiSend<ProbeResult>('POST', `${BASE}/${id}/test`)

export const reconnectMcpServer = (id: string) =>
  apiSend<McpServer>('POST', `${BASE}/${id}/reconnect`)

export const listConnectionHealth = (signal?: AbortSignal) =>
  apiGet<ConnectionHealth[]>('/health/connections', signal)
