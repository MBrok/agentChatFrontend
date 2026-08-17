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
export async function apiGet<T>(
  path: string,
  signal?: AbortSignal,
  extraHeaders?: Record<string, string>,
): Promise<T> {
  const response = await fetch(`/api${path}`, {
    headers: { Accept: 'application/json', ...extraHeaders },
    signal,
  })
  if (!response.ok) {
    throw new ApiError(response.status, await errorMessage(response, `GET ${path}`))
  }
  return (await response.json()) as T
}

export async function apiSend<T>(
  method: 'POST' | 'PATCH' | 'PUT' | 'DELETE',
  path: string,
  body?: unknown,
  extraHeaders?: Record<string, string>,
): Promise<T> {
  const response = await fetch(`/api${path}`, {
    method,
    headers: {
      Accept: 'application/json',
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
      ...extraHeaders,
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) {
    throw new ApiError(response.status, await errorMessage(response, `${method} ${path}`))
  }
  // 204 and empty bodies are normal for DELETE and cancel.
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

/** Surfaces the backend's error taxonomy instead of a bare status code. */
async function errorMessage(response: Response, what: string): Promise<string> {
  try {
    const body = (await response.json()) as { message?: string }
    if (body.message) return body.message
  } catch {
    // Non-JSON error body; fall through to the generic message.
  }
  return `${what} failed with ${response.status}`
}
