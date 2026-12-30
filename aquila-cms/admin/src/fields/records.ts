// The records of a repeater field: making one, sending one, and naming one in a heading.
import type { FieldType, RecordValue, RecordView } from '../api/types'
import { valuesToRequest } from './form'
import { editorIn, type FieldPlace } from './registry'

const ID_CHARACTERS = 'abcdefghijklmnopqrstuvwxyz0123456789'
const ID_LENGTH = 12

/** An id like the ones the server gives (RecordModel.newId). It only has to be unique within the item. */
export function newRecordId(): string {
  return Array.from({ length: ID_LENGTH }, () => ID_CHARACTERS[Math.floor(Math.random() * ID_CHARACTERS.length)]).join('')
}

/** A new record, each field with its editor's empty value. `place` is that of the list the record is for. */
export function emptyRecord(type: RecordView, place?: FieldPlace): RecordValue {
  const record: RecordValue = { _type: type.name, _id: newRecordId() }
  for (const f of type.fields) record[f.key] = editorIn(place, f).empty(f)
  return record
}

/** Whether the server could not read the record, or its type is not one we have: it can't be edited, only removed. */
export function isUnread(value: RecordValue, type: RecordView | undefined): boolean {
  return value._unknown === true || !type
}

/**
 * Turns a record into what the API expects, at any depth: `type` describes it, `records` the ones nested in it. A
 * record that could not be read is sent as it came, because the server only keeps it when nothing in it has changed.
 * `place` is that of the list the record is in.
 */
export function recordToRequest(
  value: RecordValue,
  type: RecordView | undefined,
  records: Record<string, RecordView>,
  place?: FieldPlace,
): RecordValue {
  if (!type || isUnread(value, type)) return value
  return { ...valuesToRequest(type.fields, value, records, place), _type: value._type, _id: value._id }
}

// The kinds of field a summary can be taken from, and the length beyond which it is cut and ends in an ellipsis.
const TEXT_LIKE: FieldType[] = ['text', 'longText', 'richText']
const SUMMARY_LENGTH = 60

// A block's end counts as a space, so two paragraphs don't run together. Parsing this way loads and runs nothing.
function textOf(html: string): string {
  const spaced = html.replace(/<br\b[^>]*>|<\/(?:p|h[1-6]|li|blockquote|pre)>/gi, ' $&')
  return new DOMParser().parseFromString(spaced, 'text/html').body.textContent ?? ''
}

/** A few words that tell the record apart: its first text-like field that has a value, or '' when none has. */
export function recordSummary(value: Record<string, unknown>, type: RecordView): string {
  for (const f of type.fields) {
    const raw = value[f.key]
    if (!TEXT_LIKE.includes(f.type) || typeof raw !== 'string') continue
    const text = (f.type === 'richText' ? textOf(raw) : raw).replace(/\s+/g, ' ').trim()
    if (!text) continue
    const characters = [...text]
    return characters.length > SUMMARY_LENGTH ? characters.slice(0, SUMMARY_LENGTH - 1).join('').trimEnd() + '…' : text
  }
  return ''
}
