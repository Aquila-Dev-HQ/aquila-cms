/** The `data` of an entry: field key to value. Any field may be null. */
export type EntryData = Record<string, unknown>

/** Mirrors the Java record `PublicEntry`. */
export interface PublicEntry<T = EntryData> {
  id: number
  slug: string
  publishedAt: string
  updatedAt: string
  data: T
}

/** Mirrors the Java record `EntryPage`. */
export interface EntryList<T = EntryData> {
  items: PublicEntry<T>[]
  total: number
}

export type FieldTypeName =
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

/** Mirrors the Java record `PublicType.PublicField`. */
export interface PublicField {
  key: string
  label: string
  type: FieldTypeName
  required: boolean
  options: Record<string, unknown>
}

/** Mirrors the Java record `PublicType.PublicRecord`: a class of the records a repeater field holds. */
export interface RecordView {
  name: string
  label: string
  fields: PublicField[]
}

/** Mirrors the Java record `PublicType`. */
export interface PublicType {
  apiId: string
  name: string
  description: string | null
  titleFieldKey: string | null
  fields: PublicField[]
  /** The record classes of the repeater fields, also nested ones, by name. Empty for a type without any. */
  records: Record<string, RecordView>
}

/**
 * One entry of a repeater field's array: `_type` names its class (a key of `PublicType.records`), `_id` identifies it
 * within its item, and the other keys are the class's fields.
 */
export type CmsRecord<Fields = Record<string, unknown>> = { _type: string; _id: string } & Fields

/** Mirrors the Java record `MediaView`: what a media field holds in an entry's data. */
export interface CmsMedia {
  id: number
  url: string
  altText: string | null
  width: number | null
  height: number | null
  mimeType: string
}

/** Mirrors the Java record `LinkView`: what a link field holds in an item's data (a hidden target comes as null). */
export interface CmsLink {
  id: number
  title: string | null
  slug: string | null
}

export interface EntryQuery {
  limit?: number
  offset?: number
  sort?: string
  filters?: Record<string, string | number | boolean | undefined>
}

export interface CmsOptions {
  /** Where the CMS API lives. Defaults to '/cms/api' (same origin). */
  baseUrl?: string
}

export interface RequestOptions {
  signal?: AbortSignal
}
