/** The `data` of an entry: field key to value. Any field may be null. */
export type EntryData = Record<string, unknown>

/** Mirrors the Java record `PublicEntry`. */
export interface PublicEntry<T = EntryData> {
  id: number
  /** The server sends null for a type that is not publishable. */
  slug: string
  /** An ISO-8601 instant. The server sends null for a type that is not publishable. */
  publishedAt: string
  /** An ISO-8601 instant. */
  updatedAt: string
  data: T
}

/** Mirrors the Java record `EntryPage`. */
export interface EntryList<T = EntryData> {
  items: PublicEntry<T>[]
  /** Counts every match, ignoring `limit` and `offset`. */
  total: number
}

/** The kinds of field, by the names the API uses (the JSON names of the Java enum `CmsFieldType`). */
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
  /** Depends on `type`: a select's values, a text's length, a number's bounds, a link's target, a list's classes. */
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
  /** The key of the field that holds an entry's title. */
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

/** What to ask a list for. Everything is optional. */
export interface EntryQuery {
  /** The page size. The server takes 20 when it is left out, and gives at most 100. */
  limit?: number
  /** How many matches to skip. */
  offset?: number
  /** A field key, with `-` in front for descending order. Left out, the type's default order applies. */
  sort?: string
  /** Field key to wanted value, for the fields the type allows filtering on. An undefined one is left out. */
  filters?: Record<string, string | number | boolean | undefined>
}

/** The options of `createCmsClient` and `configureCms`. */
export interface CmsOptions {
  /** Where the CMS API lives. Defaults to '/cms/api' (same origin). */
  baseUrl?: string
}

/** Per-request options, the last argument of every client function. */
export interface RequestOptions {
  /** Aborts the request. The promise then rejects with the browser's own AbortError, not with a CmsError. */
  signal?: AbortSignal
}
