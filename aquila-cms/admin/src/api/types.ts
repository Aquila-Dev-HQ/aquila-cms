// Hand-written mirrors of the backend's JSON shapes. Each type names the Java record it mirrors.
// Instants arrive as ISO-8601 strings.

/** Mirrors the JSON names of dev.aquilacms.cms.content.CmsFieldType (its jsonName(), 14 of them). */
export type FieldType =
  | 'text'
  | 'longText'
  | 'richText'
  | 'number'
  | 'boolean'
  | 'date'
  | 'dateTime'
  | 'select'
  | 'tags'
  | 'media'
  | 'mediaList'
  | 'link'
  | 'links'
  | 'repeater'

/** Whether a publishable item is live. One that is live and has newer edits waiting is still PUBLISHED. */
export type EntryStatus = 'DRAFT' | 'PUBLISHED'

/** Mirrors dev.aquilacms.cms.controller.dto.AdminTypeView.FieldView. `options` depends on `type`: select {values, labels}, text/longText {maxLength}, number {integer, min, max}, link/links {target}, repeater {records: string[], mixed: boolean}. */
export interface FieldView {
  key: string
  label: string
  /** A hint for the editor, shown with the field in the form. */
  help: string | null
  type: FieldType
  required: boolean
  /** Gets a column in the item list. */
  listed: boolean
  /** Covered by the item list's text search. */
  searchable: boolean
  /** Can be filtered on; the list page offers a filter for a select, boolean or link field. */
  filterable: boolean
  options: Record<string, unknown> | null
}

/** Mirrors dev.aquilacms.cms.controller.dto.AdminTypeView.SectionView. `label` is null for the type's own group. */
export interface SectionView {
  label: string | null
  keys: string[]
}

/** Mirrors dev.aquilacms.cms.controller.dto.AdminTypeView.RecordView: a class of the records a repeater field holds. */
export interface RecordView {
  name: string
  label: string
  fields: FieldView[]
}

/**
 * One entry of a repeater field, in the shape an item's data has it: its fields beside `_type` and `_id`.
 *
 * With `_unknown` the server could not read the record: its class is gone or, when there is a `_reason`, a stored
 * value no longer fits. It then holds the raw stored values, perhaps without an `_id`, and has to be sent back as it
 * came; leaving it out removes it.
 */
export interface RecordValue {
  _type: string
  _id?: string
  _unknown?: true
  _reason?: string
  [key: string]: unknown
}

/** Mirrors dev.aquilacms.cms.controller.dto.AdminTypeView. */
export interface TypeView {
  apiId: string
  name: string
  /** The name of the list of items, as in the sidebar. */
  plural: string
  description: string | null
  /** The key of the field that holds an item's title. */
  titleFieldKey: string | null
  /** Items have a draft stage and a slug, and are published and unpublished. */
  publishable: boolean
  /** Deleting an item moves it to the trash, from where it can be restored. */
  softDeletable: boolean
  /** Whether the public read API serves this type. */
  publicApi: boolean
  /** The order of the list when no sort is asked for; without one the server uses its own default. */
  defaultSort: string | null
  fields: FieldView[]
  sections: SectionView[]
  /** The record classes of the repeater fields, also nested ones, by name. Empty for a type without any. */
  records: Record<string, RecordView>
}

/** Mirrors dev.aquilacms.cms.controller.dto.AdminItemResponse.PublicationView. */
export interface PublicationView {
  slug: string | null
  status: EntryStatus
  publishedAt: string | null
}

/**
 * Mirrors dev.aquilacms.cms.controller.dto.AdminItemResponse. A single GET and the mutations return the working copy;
 * a list row carries the live data with `hasPendingRevision` set. `publication` is null for a type that cannot be published.
 */
export interface AdminItem {
  id: number
  typeApiId: string
  title: string | null
  data: Record<string, unknown>
  publication: PublicationView | null
  hasPendingRevision: boolean
  trashed: boolean
  createdAt: string
  updatedAt: string
}

/** Mirrors dev.aquilacms.cms.controller.dto.ItemRequest. */
export interface ItemRequest {
  slug?: string | null
  data: Record<string, unknown>
}

/** Mirrors dev.aquilacms.cms.controller.dto.ItemListResponse. `total` counts every match, ignoring offset and limit. */
export interface ItemList {
  items: AdminItem[]
  total: number
}

/** The `status` query values of the item list. */
export type StatusFilter = 'ANY' | 'DRAFT' | 'PUBLISHED' | 'TRASHED'

/** Mirrors the actions of dev.aquilacms.cms.controller.dto.BulkRequest. */
export type BulkAction = 'publish' | 'delete' | 'restore' | 'deletePermanently'

/** Mirrors dev.aquilacms.cms.controller.dto.BulkResult (and its Failure record). `title` is null when the item does not exist. */
export interface BulkResult {
  succeeded: number[]
  failed: { id: number; title: string | null; error: string }[]
}

/** Mirrors dev.aquilacms.cms.controller.dto.LinkOption. */
export interface LinkOption {
  id: number
  /** null when the target type has no title field or the item's title is empty. */
  title: string | null
}

/** Mirrors dev.aquilacms.cms.controller.dto.LinkView: a linked item as shown in item data. `slug` is only set when the target is publishable. */
export interface LinkValue {
  id: number
  /** null when the target type has no title field or the item's title is empty. */
  title: string | null
  slug: string | null
}

/** Mirrors dev.aquilacms.cms.controller.dto.AdminMediaView. */
export interface AdminMediaView {
  id: number
  /** May be absolute, when the site sets aquila.cms.public-base-url; see media/mediaPath.ts. */
  url: string
  altText: string | null
  width: number | null
  height: number | null
  mimeType: string
  filename: string
  sizeBytes: number
}

/** Mirrors dev.aquilacms.cms.service.MediaService.MediaUsage. */
export interface MediaUsage {
  /** null for an entity that the CMS does not manage. */
  typeApiId: string | null
  itemId: number
  title: string | null
  /** How the file is used: "field", "rich text", "pending edit" or "a list field". */
  via: string
}

/** Mirrors AuthController's /config response (a Map). */
export interface ConfigResponse {
  siteName: string
  /** URLs of the stylesheets and scripts of the modules' admin bundles, in the order to load them. */
  plugins: string[]
}

/** Mirrors AuthController's /me and /login responses (a Map). */
export interface MeResponse {
  username: string
}
