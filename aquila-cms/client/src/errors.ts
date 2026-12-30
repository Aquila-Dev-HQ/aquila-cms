/** Any failed request: an HTTP error (status 4xx/5xx) or a network failure (status 0). */
export class CmsError extends Error {
  /** The HTTP status, or 0 when no usable response arrived. */
  readonly status: number
  /** The server's explanation when it sent one, else the status text. The same as `message`. */
  readonly detail: string
  /** Field-level problems from a 400 response, when the server sent them. */
  readonly errors?: Record<string, string>

  constructor(status: number, detail: string, errors?: Record<string, string>) {
    super(detail)
    this.name = 'CmsError'
    this.status = status
    this.detail = detail
    if (errors) this.errors = errors
  }
}

/** Builds a CmsError from a non-2xx response, reading the problem+json body when there is one. */
export async function errorFromResponse(res: Response): Promise<CmsError> {
  const fallback = res.statusText || `Request failed with status ${res.status}`
  if (!(res.headers.get('Content-Type') ?? '').includes('json')) {
    return new CmsError(res.status, fallback)
  }
  try {
    const body = await res.json()
    const detail = typeof body?.detail === 'string' && body.detail ? body.detail : fallback
    const errors = body?.errors && typeof body.errors === 'object' ? body.errors : undefined
    return new CmsError(res.status, detail, errors)
  } catch {
    return new CmsError(res.status, fallback)
  }
}
