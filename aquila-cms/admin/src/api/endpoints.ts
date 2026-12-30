// One function per route of the admin API (the controllers in dev.aquilacms.cms.controller.admin). Each rejects with
// an ApiError when the server refuses.
import { api } from './client'
import type {
  AdminItem,
  AdminMediaView,
  BulkAction,
  BulkResult,
  ConfigResponse,
  ItemList,
  ItemRequest,
  LinkOption,
  MeResponse,
  MediaUsage,
  StatusFilter,
  TypeView,
} from './types'

// Session. A 401 from login or /me is an answer, not an expired session, so they skip the re-login modal.
/** The site name and the modules' bundle files. Public; a 404 means the CMS is switched off on this site. */
export const getConfig = () => api<ConfigResponse>('GET', '/config', undefined, { reauth: false })
/** Who is logged in; a 401 when nobody is. */
export const getMe = () => api<MeResponse>('GET', '/me', undefined, { reauth: false })
/** Starts the session; a 401 for a wrong username or password. */
export const login = (username: string, password: string) =>
  api<MeResponse>('POST', '/login', { username, password }, { reauth: false })
/** Ends the CMS session. */
export const logout = () => api<void>('POST', '/logout', undefined, { reauth: false })

// Content types are entities in the site's code, so the admin only reads them.
/** Every content type, with its fields. */
export const listTypes = () => api<TypeView[]>('GET', '/types')
/** One content type, with its fields. */
export const getType = (apiId: string) => api<TypeView>('GET', `/types/${encodeURIComponent(apiId)}`)

// Items
const itemsPath = (apiId: string) => `/types/${encodeURIComponent(apiId)}`

/** What the item list can be asked for; see toParams in entries/listQuery.ts for how the page fills it. */
export interface ListParams {
  /** Search text, matched against the type's searchable fields. */
  q?: string
  status?: StatusFilter
  /** A field key, with `-` in front for descending order. */
  sort?: string
  offset?: number
  limit?: number
  /** Field filters, sent as plain query parameters (the server treats every unreserved one as a filter). */
  filters?: Record<string, string>
}

/** One page of a type's items, with the total number of matches. */
export function listItems(apiId: string, params: ListParams = {}) {
  const query = new URLSearchParams()
  for (const [k, v] of Object.entries(params.filters ?? {})) query.set(k, v)
  if (params.q) query.set('q', params.q)
  if (params.status) query.set('status', params.status)
  if (params.sort) query.set('sort', params.sort)
  if (params.offset !== undefined) query.set('offset', String(params.offset))
  if (params.limit !== undefined) query.set('limit', String(params.limit))
  const qs = query.size ? `?${query}` : ''
  return api<ItemList>('GET', `${itemsPath(apiId)}/items${qs}`)
}
/** Creates an item and answers it, with its new id. A 400 carries the messages per field. */
export const createItem = (apiId: string, req: ItemRequest) => api<AdminItem>('POST', `${itemsPath(apiId)}/items`, req)
/** One item as the editor shows it: the working copy, so with the edits that are not published yet. */
export const getItem = (apiId: string, id: number) => api<AdminItem>('GET', `${itemsPath(apiId)}/items/${id}`)
/** Saves an item's form and answers the item as it then is. A 400 carries the messages per field. */
export const updateItem = (apiId: string, id: number, req: ItemRequest) =>
  api<AdminItem>('PUT', `${itemsPath(apiId)}/items/${id}`, req)
/**
 * Without `permanent`: moves the item to the trash, or deletes it for good when its type has no trash. With it:
 * deletes an item that is already in the trash for good.
 */
export const deleteItem = (apiId: string, id: number, permanent = false) =>
  api<void>('DELETE', `${itemsPath(apiId)}/items/${id}${permanent ? '?permanent=true' : ''}`)
/** Makes the item's current edits the live version. */
export const publishItem = (apiId: string, id: number) => api<AdminItem>('POST', `${itemsPath(apiId)}/items/${id}/publish`)
/** Takes the item off the public site; it becomes a draft again. */
export const unpublishItem = (apiId: string, id: number) => api<AdminItem>('POST', `${itemsPath(apiId)}/items/${id}/unpublish`)
/** Drops the edits that are not published yet and answers the live version. */
export const discardItem = (apiId: string, id: number) => api<AdminItem>('POST', `${itemsPath(apiId)}/items/${id}/discard`)
/** Takes the item out of the trash. */
export const restoreItem = (apiId: string, id: number) => api<AdminItem>('POST', `${itemsPath(apiId)}/items/${id}/restore`)
/** Runs one action on many items. The answer says, per item, which succeeded and why the others failed. */
export const bulk = (apiId: string, action: BulkAction, ids: number[]) =>
  api<BulkResult>('POST', `${itemsPath(apiId)}/bulk`, { action, ids })
/** The items a link picker offers: those of the type `apiId` that are not trashed and match `q`, sorted by title. */
export const linkOptions = (apiId: string, q: string) =>
  api<LinkOption[]>('GET', `${itemsPath(apiId)}/options${q ? `?q=${encodeURIComponent(q)}` : ''}`)

// Media
/** Every file in the media library. */
export const listMedia = () => api<AdminMediaView[]>('GET', '/media')
/** Uploads one file as a multipart form and answers the new media item. A 413 means the file is too large. */
export function uploadMedia(file: File, altText?: string) {
  const form = new FormData()
  form.append('file', file)
  if (altText) form.append('altText', altText)
  return api<AdminMediaView>('POST', '/media', form)
}
/** Changes a file's alt text and answers the media item as it then is. */
export const updateMediaAlt = (id: number, altText: string) =>
  api<AdminMediaView>('PUT', `/media/${id}`, { altText })
/** Every place that uses the file; empty when nothing does. */
export const mediaUsage = (id: number) => api<MediaUsage[]>('GET', `/media/${id}/usage`)
/** Deletes the file for good. The server refuses while something uses it. */
export const deleteMedia = (id: number) => api<void>('DELETE', `/media/${id}`)
