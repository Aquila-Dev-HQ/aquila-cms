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

/** The public, read-only API of one CMS: its published entries and the schemas of their types. */
export interface CmsClient {
  /** A page of a type's published entries, with the total number of matches. */
  listEntries<T = EntryData>(apiId: string, query?: EntryQuery, options?: RequestOptions): Promise<EntryList<T>>
  /**
   * One published entry: by its slug or, for a type that is not publishable, by its id. Rejects with a CmsError of
   * status 404 when there is none, also for a draft or a trashed one.
   */
  getEntry<T = EntryData>(apiId: string, slug: string, options?: RequestOptions): Promise<PublicEntry<T>>
  /** The public schema of a content type: its fields and the record classes of its repeater fields. */
  getType(apiId: string, options?: RequestOptions): Promise<PublicType>
}

const DEFAULT_BASE_URL = '/cms/api'

// One GET that answers JSON. Every failure is thrown as a CmsError (status 0 when no response arrived), except an
// abort, which is rethrown as it came.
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

// The query string of a list request with its "?", or '' when nothing is asked for. Filters are plain parameters,
// named after the field.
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

/**
 * A client of its own, for example for a CMS on another origin beside the default one. Slashes at the end of
 * `baseUrl` are dropped.
 */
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
/** `listEntries` of the default client; see CmsClient. */
export const listEntries: CmsClient['listEntries'] = (apiId, query, options) =>
  current.listEntries(apiId, query, options)
/** `getEntry` of the default client; see CmsClient. */
export const getEntry: CmsClient['getEntry'] = (apiId, slug, options) =>
  current.getEntry(apiId, slug, options)
/** `getType` of the default client; see CmsClient. */
export const getType: CmsClient['getType'] = (apiId, options) => current.getType(apiId, options)
