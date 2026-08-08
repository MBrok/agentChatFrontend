import { apiGet } from './client'

export interface Health {
  application: string
  status: string
  database: string
  javaVersion: string
  timestamp: string
}

export const fetchHealth = (signal?: AbortSignal) => apiGet<Health>('/health', signal)
