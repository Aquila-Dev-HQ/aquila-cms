import type { AdminItem, FieldView, ItemRequest, RecordView } from '../api/types'
import type { ApiError } from '../api/client'
import { editorIn, placeOf, type FieldPlace } from './registry'

/** The place of an item's own form. Without the type, no editors that modules registered are looked up. */
const itemPlace = (typeApiId?: string): FieldPlace | undefined => (typeApiId === undefined ? undefined : { typeApiId, path: '' })

/** Builds the form state, keyed by field key. A field with no stored value gets its editor's empty value. */
export function formFromItem(fields: FieldView[], item?: AdminItem, typeApiId?: string): Record<string, unknown> {
  const place = itemPlace(typeApiId)
  const form: Record<string, unknown> = {}
  for (const f of fields) {
    const stored = item?.data?.[f.key]
    form[f.key] = stored === undefined || stored === null ? editorIn(place, f).empty(f) : stored
  }
  return form
}

// What counts as no value when saving: null, undefined, '' and an empty list. false and 0 are values.
function isEmpty(v: unknown): boolean {
  return v === null || v === undefined || v === '' || (Array.isArray(v) && v.length === 0)
}

/** Turns form values into what the API expects. Each editor's toRequest runs first; an empty value is sent as null, which clears it. `place` is that of the form the values come from. */
export function valuesToRequest(
  fields: FieldView[],
  values: Record<string, unknown>,
  records: Record<string, RecordView>,
  place?: FieldPlace,
): Record<string, unknown> {
  const data: Record<string, unknown> = {}
  for (const f of fields) {
    const def = editorIn(place, f)
    const raw = values[f.key]
    const value = def.toRequest ? def.toRequest(raw, f, records, place && placeOf(place, f.key)) : raw
    data[f.key] = isEmpty(value) ? null : value
  }
  return data
}

/** Builds the save body. `records` are the type's record classes, which a repeater needs to convert its records. */
export function itemRequest(
  fields: FieldView[],
  form: Record<string, unknown>,
  slug: string,
  records: Record<string, RecordView>,
  typeApiId?: string,
): ItemRequest {
  return { slug: slug === '' ? null : slug, data: valuesToRequest(fields, form, records, itemPlace(typeApiId)) }
}

/** A server's messages sorted for a form, which shows the two kinds in different places. */
export interface FieldErrors {
  /** The message about each field itself, by field key. */
  byField: Record<string, string>
  /** The messages about something inside a field's value: by field key, then by the rest of the path (`[1].url`). */
  nested: Record<string, Record<string, string>>
}

/** Sorts messages, keyed as the server keys them, by the field they belong to. `rest` holds those of no field. */
export function sortErrors(fields: FieldView[], errors: Record<string, string>): FieldErrors & { rest: Record<string, string> } {
  const byField: Record<string, string> = {}
  const nested: Record<string, Record<string, string>> = {}
  const rest: Record<string, string> = {}
  for (const [key, message] of Object.entries(errors)) {
    const field = fields.find((f) => key === f.key || key.startsWith(`${f.key}[`))
    if (!field) rest[key] = message
    else if (key === field.key) byField[key] = message
    else (nested[field.key] ??= {})[key.slice(field.key.length)] = message
  }
  return { byField, nested, rest }
}

/**
 * Sorts server errors into per-field messages and general ones. The item form has a slug input,
 * so "slug" counts as a field here.
 */
export function splitErrors(fields: FieldView[], err: ApiError): FieldErrors & { general: string[] } {
  const { byField, nested, rest } = sortErrors(fields, err.errors ?? {})
  const general: string[] = []
  for (const [key, message] of Object.entries(rest)) {
    if (key === 'slug') byField.slug = message
    else general.push(`${key}: ${message}`)
  }
  return { byField, nested, general }
}
