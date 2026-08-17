import { apiGet, apiSend } from './client'

export type UserType = 'ENDKUNDE' | 'MITARBEITER'

export interface Session {
  sessionId: string
  username: string
  userType: UserType
  createdAt: string
}

export const signIn = (username: string, password: string, userType: UserType) =>
  apiSend<Session>('POST', '/session', { username, password, userType })

/** 404 once the server has restarted — that is what forces a fresh sign-in. */
export const currentSession = (sessionId: string, signal?: AbortSignal) =>
  apiGet<Session>('/session', signal, { 'X-Session-Id': sessionId })

export const signOut = (sessionId: string) =>
  apiSend<void>('DELETE', '/session', undefined, { 'X-Session-Id': sessionId })

export const USER_TYPE_LABEL: Record<UserType, string> = {
  ENDKUNDE: 'Endkunde',
  MITARBEITER: 'Mitarbeiter',
}
