import { entryActions } from './entryActions'
import type { ListParams } from '../api/endpoints'
import type { AdminItem, BulkAction, BulkResult, FieldType, FieldView, StatusFilter, TypeView } from '../api/types'

// Pure helpers for the list page: which columns and filters a type has, the query it sends, and the bulk summary.
// Kept out of the component so they can be tested without mounting anything.

export const PAGE_SIZE = 25

export interface ListColumn {
  key: string
  label: string
  kind: 'title' | 'field' | 'status' | 'updated'
  /** The `sort` value the server understands for this column, or null when the column cannot be sorted. */
  sortKey: string | null
}

// The server cannot order by these: they have no single comparable value.
const UNSORTABLE: FieldType[] = ['media', 'mediaList', 'tags', 'links', 'richText', 'repeater']

// A single `link` sorts by the target's title; the multi-valued `links` has no single value to sort by.
const sortKeyOf = (f: FieldView) => (UNSORTABLE.includes(f.type) ? null : f.key)

export function listColumns(type: TypeView): ListColumn[] {
  const titleKey = type.titleFieldKey ?? 'title'
  const cols: ListColumn[] = [{ key: titleKey, label: 'Title', kind: 'title', sortKey: titleKey }]
  for (const f of type.fields) {
    if (f.listed && f.key !== type.titleFieldKey) cols.push({ key: f.key, label: f.label, kind: 'field', sortKey: sortKeyOf(f) })
  }
  if (type.publishable) cols.push({ key: 'status', label: 'Status', kind: 'status', sortKey: null })
  cols.push({ key: 'updatedAt', label: 'Updated', kind: 'updated', sortKey: 'updatedAt' })
  return cols
}

export interface FilterDef {
  key: string
  label: string
  kind: 'select' | 'boolean' | 'link'
  options: { label: string; value: string }[]
  /** The field a link filter searches the target of; null for the status filter. */
  field: FieldView | null
}

/** Stands for "no status filter" in the status menu (a select item cannot have an empty value). */
export const ANY = 'ANY'

export function filterDefs(type: TypeView): FilterDef[] {
  // Only a type with a draft stage has Draft/Published; the server answers 400 to them on any other type.
  const status = [{ label: 'All', value: ANY }]
  if (type.publishable) status.push({ label: 'Draft', value: 'DRAFT' }, { label: 'Published', value: 'PUBLISHED' })
  if (type.softDeletable) status.push({ label: 'Trashed', value: 'TRASHED' })
  const defs: FilterDef[] = [{ key: 'status', label: 'Status', kind: 'select', options: status, field: null }]
  for (const f of type.fields) {
    if (!f.filterable) continue
    if (f.type === 'select') {
      const values = Array.isArray(f.options?.values) ? f.options.values.map(String) : []
      const labels = (f.options?.labels ?? {}) as Record<string, string>
      defs.push({ key: f.key, label: f.label, kind: 'select', options: values.map((v) => ({ label: labels[v] ?? v, value: v })), field: f })
    } else if (f.type === 'boolean') {
      defs.push({ key: f.key, label: f.label, kind: 'boolean', options: [{ label: 'Yes', value: 'true' }, { label: 'No', value: 'false' }], field: f })
    } else if (f.type === 'link') {
      defs.push({ key: f.key, label: f.label, kind: 'link', options: [], field: f })
    }
  }
  return defs
}

export interface ListState {
  q: string
  status: StatusFilter
  filters: Record<string, string>
  sort: string | null
  page: number
}

export function toParams(state: ListState): ListParams {
  const params: ListParams = { offset: (state.page - 1) * PAGE_SIZE, limit: PAGE_SIZE }
  const q = state.q.trim()
  if (q) params.q = q
  if (state.status !== ANY) params.status = state.status
  if (state.sort) params.sort = state.sort
  const filters = Object.fromEntries(Object.entries(state.filters).filter(([, v]) => v !== ''))
  if (Object.keys(filters).length) params.filters = filters
  return params
}

/** Header click: ascending, then descending, then back to the type's default order. */
export function nextSort(current: string | null, key: string): string | null {
  if (current === key) return `-${key}`
  if (current === `-${key}`) return null
  return key
}

/**
 * The note under the list's delete question. Delete only moves items to the trash on a soft-deletable type, which
 * Restore undoes; it is permanent in the Trashed view and on a type without a trash.
 */
export function deleteNote(type: { softDeletable: boolean }, trashedView: boolean): string {
  return trashedView || !type.softDeletable ? 'This cannot be undone.' : 'They can be restored from the trash.'
}

const VERBS: Record<BulkAction, string> = {
  publish: 'published',
  delete: 'deleted',
  restore: 'restored',
  deletePermanently: 'deleted permanently',
}

export function bulkSummary(
  action: BulkAction,
  result: BulkResult,
  type: { name: string; plural: string; softDeletable: boolean },
): string {
  const verb = action === 'delete' && type.softDeletable ? 'moved to trash' : VERBS[action]
  let text = `${result.succeeded.length} ${verb}`
  if (result.failed.length) {
    text += `, ${result.failed.length} failed: ` + result.failed.map((f) => `${f.title ?? `#${f.id}`}: ${f.error}`).join('; ')
  }
  return text
}

/**
 * The list's status badge: null when the item has no publication (a type that cannot be published), so no Draft is
 * invented. The label comes from entryActions' statusLabel, as on the edit page; "changes pending" is its own badge.
 */
export function statusBadge(item: AdminItem): { label: string; color: 'success' | 'neutral' } | null {
  if (!item.publication) return null
  const status = item.publication.status
  const label = entryActions({ exists: true, status, hasUnpublishedChanges: false, dirty: false }).statusLabel
  return { label, color: status === 'PUBLISHED' ? 'success' : 'neutral' }
}
