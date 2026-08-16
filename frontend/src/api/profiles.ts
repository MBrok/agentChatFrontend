import { apiGet, apiSend } from './client'

export interface ModelProfile {
  id: string
  name: string
  modelId: string
  systemPrompt: string | null
  temperature: number | null
  maxTokens: number | null
  mcpServerIds: string[]
}

export interface ModelProfileRequest {
  name: string
  modelId?: string
  systemPrompt?: string
  temperature?: number | null
  maxTokens?: number | null
  mcpServerIds?: string[]
}

const BASE = '/settings/model-profiles'

export const listModelProfiles = (signal?: AbortSignal) =>
  apiGet<ModelProfile[]>(BASE, signal)

export const createModelProfile = (body: ModelProfileRequest) =>
  apiSend<ModelProfile>('POST', BASE, body)

export const updateModelProfile = (id: string, body: ModelProfileRequest) =>
  apiSend<ModelProfile>('PUT', `${BASE}/${id}`, body)

export const deleteModelProfile = (id: string) => apiSend<void>('DELETE', `${BASE}/${id}`)

/** null clears the assignment and falls back to the deployment defaults. */
export const setConversationProfile = (conversationId: string, modelProfileId: string | null) =>
  apiSend<{ modelProfileId: string | null }>(
    'PUT',
    `/conversations/${conversationId}/model-profile`,
    { modelProfileId },
  )
