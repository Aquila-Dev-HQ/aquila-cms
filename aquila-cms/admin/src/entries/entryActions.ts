import type { AdminItem, EntryStatus, TypeView } from '../api/types'

/** What `entryActions` decides from. */
export interface EntryState {
  /** False for an entry that has not been saved yet. */
  exists: boolean
  /** Null when the type is not publishable (the item has no publication). */
  status: EntryStatus | null
  hasUnpublishedChanges: boolean
  /** The form has edits that are not saved. */
  dirty: boolean
}

/** What the editor may do in a state. A `hint` is the tooltip that says why the button is disabled. */
export interface EntryActions {
  saveDraft: boolean
  publish: { enabled: boolean; hint?: string }
  discard: boolean
  unpublish: { enabled: boolean; hint?: string }
  statusLabel: string
}

/** Which buttons the entry editor shows or enables. Pure, so it is easy to test. */
export function entryActions(s: EntryState): EntryActions {
  const published = s.status === 'PUBLISHED'
  return {
    saveDraft: true,
    publish: {
      enabled: s.exists && !s.dirty && (!published || s.hasUnpublishedChanges),
      ...(s.dirty ? { hint: 'Save your changes first' } : {}),
    },
    discard: s.exists && published && s.hasUnpublishedChanges,
    // Unpublish reloads the entry from the server, which would replace unsaved edits.
    unpublish: { enabled: published && !s.dirty, ...(s.dirty ? { hint: 'Save your changes first' } : {}) },
    statusLabel: s.status === null ? '' : !published ? 'Draft' : s.hasUnpublishedChanges ? 'Published, with unpublished changes' : 'Published',
  }
}

/** The buttons the entry editor can show. */
export type ActionName = 'save' | 'publish' | 'unpublish' | 'discard' | 'trash' | 'restore' | 'deletePermanently' | 'delete'

/**
 * Which buttons the editor offers for this type and item, by capability and state. Pure, like entryActions above,
 * which then says whether each shown button is enabled.
 * - A trashed item can only be restored or deleted for good.
 * - Publishable: Publish for a draft (a new item counts as one) or a published item with pending changes;
 *   Unpublish only when published; Discard only when there are pending changes.
 * - SoftDeletable: Move to trash. A type without a trash gets Delete, once the item exists.
 */
export function availableActions(type: TypeView, item: AdminItem | null): ActionName[] {
  if (item?.trashed) return ['restore', 'deletePermanently']
  const out: ActionName[] = ['save']
  if (type.publishable) {
    const published = item?.publication?.status === 'PUBLISHED'
    const pending = item?.hasPendingRevision ?? false
    if (!published || pending) out.push('publish')
    if (published) out.push('unpublish')
    if (published && pending) out.push('discard')
  }
  if (item) out.push(type.softDeletable ? 'trash' : 'delete')
  return out
}
