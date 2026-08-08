/** Thrown for any non-2xx response, so callers can branch on status. */
export class ApiError extends Error {
  // Declared explicitly rather than as a constructor parameter property: the
  // template enables `erasableSyntaxOnly`, which disallows that syntax.
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

/**
 * All paths are relative to `/api`. In dev this goes through the Vite proxy; in
 * production the SPA is served by the same Boot app, so it is same-origin either
 * way.
 */
export async function apiGet<T>(path: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(`/api${path}`, {
    headers: { Accept: 'application/json' },
    signal,
  })
  if (!response.ok) {
    throw new ApiError(response.status, `GET ${path} failed with ${response.status}`)
  }
  return (await response.json()) as T
}
