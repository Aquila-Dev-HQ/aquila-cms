import { CmsError, errorFromResponse } from './errors.js'
import type {
  CmsOptions,
  EntryData,
  EntryList,
  EntryQuery,
  PublicEntry,
  PublicType,
  RequestOptions,
} from './types.js'

export interface CmsClient {
  listEntries<T = EntryData>(apiId: string, query?: EntryQuery, options?: RequestOptions): Promise<EntryList<T>>
  getEntry<T = EntryData>(apiId: string, slug: string, options?: RequestOptions): Promise<PublicEntry<T>>
  getType(apiId: string, options?: RequestOptions): Promise<PublicType>
}

const DEFAULT_BASE_URL = '/cms/api'

async function request<R>(baseUrl: string, path: string, options?: RequestOptions): Promise<R> {
  let res: Response
  try {
    res = await fetch(baseUrl + path, {
      headers: { Accept: 'application/json' },
      signal: options?.signal,
    })
  } catch (e) {
    // An aborted request is the caller's doing, not a failure: let it through untouched.
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new CmsError(0, e instanceof Error && e.message ? e.message : 'Network error')
  }
  if (!res.ok) throw await errorFromResponse(res)
  try {
    return (await res.json()) as R
  } catch (e) {
    // Aborting while the body is read is still the caller's doing.
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new CmsError(res.status, 'Response was not JSON')
  }
}

function queryString(query?: EntryQuery): string {
  if (!query) return ''
  const params = new URLSearchParams()
  if (query.limit !== undefined) params.set('limit', String(query.limit))
  if (query.offset !== undefined) params.set('offset', String(query.offset))
  if (query.sort !== undefined) params.set('sort', query.sort)
  for (const [key, value] of Object.entries(query.filters ?? {})) {
    if (value !== undefined) params.set(key, String(value))
  }
  const s = params.toString()
  return s ? `?${s}` : ''
}

export function createCmsClient(options: CmsOptions = {}): CmsClient {
  const baseUrl = (options.baseUrl ?? DEFAULT_BASE_URL).replace(/\/+$/, '')
  return {
    listEntries: (apiId, query, opts) =>
      request(baseUrl, `/content/${encodeURIComponent(apiId)}${queryString(query)}`, opts),
    getEntry: (apiId, slug, opts) =>
      request(baseUrl, `/content/${encodeURIComponent(apiId)}/${encodeURIComponent(slug)}`, opts),
    getType: (apiId, opts) => request(baseUrl, `/types/${encodeURIComponent(apiId)}`, opts),
  }
}

let current: CmsClient = createCmsClient()

/** The client the top-level functions and (later) the composables use. */
export function defaultClient(): CmsClient {
  return current
}

/** Replaces the default client, e.g. to point at another origin. */
export function configureCms(options: CmsOptions): void {
  current = createCmsClient(options)
}

// Delegate at call time so configureCms after import still applies.
export const listEntries: CmsClient['listEntries'] = (apiId, query, options) =>
  current.listEntries(apiId, query, options)
export const getEntry: CmsClient['getEntry'] = (apiId, slug, options) =>
  current.getEntry(apiId, slug, options)
export const getType: CmsClient['getType'] = (apiId, options) => current.getType(apiId, options)
