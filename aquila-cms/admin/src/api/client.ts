// The one place that talks to the admin JSON API: adds the CSRF header, turns errors into ApiError and,
// when the session has expired, asks the user to log in again and then repeats the same request.

const BASE = '/cms/api/admin'
const CSRF_COOKIE = 'CMS-XSRF-TOKEN'
const CSRF_HEADER = 'X-CMS-XSRF-TOKEN'

/** A non-2xx answer from the admin API. `detail` is the server's message, or the status text when it sent none. */
export class ApiError extends Error {
  status: number
  detail: string
  /** Field errors from the server's ProblemDetail, keyed by field key. */
  errors: Record<string, string>

  constructor(status: number, detail: string, errors: Record<string, string> = {}) {
    super(detail)
    this.name = 'ApiError'
    this.status = status
    this.detail = detail
    this.errors = errors
  }
}

type Method = 'GET' | 'POST' | 'PUT' | 'DELETE'

export interface ApiOptions {
  /** Set false for calls where a 401 is an answer, not an expired session (login, the /me probe). Default true. */
  reauth?: boolean
}

let onUnauthorized: () => Promise<void> = () => Promise.reject(new Error('No login handler registered'))

/** Registers what to do on a 401: resolve once the user has logged in again, reject if they give up. */
export function setUnauthorizedHandler(fn: () => Promise<void>): void {
  onUnauthorized = fn
}

// The token the server put in its CSRF cookie, or null when the cookie is not there yet.
function csrfToken(): string | null {
  for (const part of document.cookie.split('; ')) {
    const eq = part.indexOf('=')
    if (part.slice(0, eq) === CSRF_COOKIE) return decodeURIComponent(part.slice(eq + 1))
  }
  return null
}

// Reads the problem the server answered with (JSON with a `detail` and perhaps per-field `errors`) into an ApiError.
async function toApiError(res: Response): Promise<ApiError> {
  let detail = res.statusText || `HTTP ${res.status}`
  let errors: Record<string, string> = {}
  try {
    const problem = await res.json()
    if (typeof problem.detail === 'string') detail = problem.detail
    if (problem.errors && typeof problem.errors === 'object') errors = problem.errors
  } catch {
    // not JSON: keep the status text
  }
  return new ApiError(res.status, detail, errors)
}

/**
 * Sends one request to a path below /cms/api/admin and answers the parsed JSON, or undefined for a 204. A plain value
 * is sent as JSON and a FormData as it is. Throws an ApiError when the request fails; before that, a 401 is retried
 * once after the user has logged in again, and a 403 on a write once with a fresh CSRF token.
 */
export async function api<T>(method: Method, path: string, body?: unknown, options: ApiOptions = {}): Promise<T> {
  // The body is serialised once, so a retry after re-login sends exactly the same bytes.
  const isForm = body instanceof FormData
  const payload = body === undefined ? undefined : isForm ? body : JSON.stringify(body)

  const send = (): Promise<Response> => {
    const headers: Record<string, string> = { Accept: 'application/json' }
    if (payload !== undefined && !isForm) headers['Content-Type'] = 'application/json'
    if (method !== 'GET') {
      const token = csrfToken()
      if (token) headers[CSRF_HEADER] = token
    }
    return fetch(BASE + path, { method, headers, body: payload, credentials: 'same-origin' })
  }

  let res = await send()
  let reLoggedIn = false
  let csrfRefreshed = false
  while (!res.ok) {
    const error = await toApiError(res)
    if (error.status === 401 && options.reauth !== false && !reLoggedIn) {
      reLoggedIn = true
      try {
        await onUnauthorized()
      } catch {
        throw error // the user cancelled the login: report the original 401
      }
    } else if (error.status === 403 && method !== 'GET' && !csrfRefreshed) {
      // The CSRF cookie may be stale. Any admin request sets a fresh one; /config is public, so it works logged out too.
      csrfRefreshed = true
      await fetch(`${BASE}/config`, { credentials: 'same-origin' })
    } else {
      throw error
    }
    res = await send()
  }
  if (res.status === 204) return undefined as T
  return (await res.json()) as T
}
