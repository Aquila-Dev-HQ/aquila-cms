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
export const getConfig = () => api<ConfigResponse>('GET', '/config', undefined, { reauth: false })
export const getMe = () => api<MeResponse>('GET', '/me', undefined, { reauth: false })
export const login = (username: string, password: string) =>
  api<MeResponse>('POST', '/login', { username, password }, { reauth: false })
export const logout = () => api<void>('POST', '/logout', undefined, { reauth: false })

// Content types are entities in the site's code, so the admin only reads them.
export const listTypes = () => api<TypeView[]>('GET', '/types')
export const getType = (apiId: string) => api<TypeView>('GET', `/types/${encodeURIComponent(apiId)}`)

// Items
const itemsPath = (apiId: string) => `/types/${encodeURIComponent(apiId)}`

export interface ListParams {
  q?: string
  status?: StatusFilter
  sort?: string
  offset?: number
  limit?: number
  /** Field filters, sent as plain query parameters (the server treats every unreserved one as a filter). */
  filters?: Record<string, string>
}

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
export const createItem = (apiId: string, req: ItemRequest) => api<AdminItem>('POST', `${itemsPath(apiId)}/items`, req)
export const getItem = (apiId: string, id: number) => api<AdminItem>('GET', `${itemsPath(apiId)}/items/${id}`)
export const updateItem = (apiId: string, id: number, req: ItemRequest) =>
  api<AdminItem>('PUT', `${itemsPath(apiId)}/items/${id}`, req)
export const deleteItem = (apiId: string, id: number, permanent = false) =>
  api<void>('DELETE', `${itemsPath(apiId)}/items/${id}${permanent ? '?permanent=true' : ''}`)
export const publishItem = (apiId: string, id: number) => api<AdminItem>('POST', `${itemsPath(apiId)}/items/${id}/publish`)
export const unpublishItem = (apiId: string, id: number) => api<AdminItem>('POST', `${itemsPath(apiId)}/items/${id}/unpublish`)
export const discardItem = (apiId: string, id: number) => api<AdminItem>('POST', `${itemsPath(apiId)}/items/${id}/discard`)
export const restoreItem = (apiId: string, id: number) => api<AdminItem>('POST', `${itemsPath(apiId)}/items/${id}/restore`)
export const bulk = (apiId: string, action: BulkAction, ids: number[]) =>
  api<BulkResult>('POST', `${itemsPath(apiId)}/bulk`, { action, ids })
export const linkOptions = (apiId: string, q: string) =>
  api<LinkOption[]>('GET', `${itemsPath(apiId)}/options${q ? `?q=${encodeURIComponent(q)}` : ''}`)

// Media
export const listMedia = () => api<AdminMediaView[]>('GET', '/media')
export function uploadMedia(file: File, altText?: string) {
  const form = new FormData()
  form.append('file', file)
  if (altText) form.append('altText', altText)
  return api<AdminMediaView>('POST', '/media', form)
}
export const updateMediaAlt = (id: number, altText: string) =>
  api<AdminMediaView>('PUT', `/media/${id}`, { altText })
export const mediaUsage = (id: number) => api<MediaUsage[]>('GET', `/media/${id}/usage`)
export const deleteMedia = (id: number) => api<void>('DELETE', `/media/${id}`)
