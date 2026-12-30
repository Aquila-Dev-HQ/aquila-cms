import type { Component, ComputedRef, InjectionKey } from 'vue'
import type { FieldView, RecordValue, RecordView } from '../api/types'
import BooleanField from './BooleanField.vue'
import DateField from './DateField.vue'
import DateTimeField from './DateTimeField.vue'
import MediaField from './MediaField.vue'
import MediaListField from './MediaListField.vue'
import LinkField from './LinkField.vue'
import LinksField from './LinksField.vue'
import LongTextField from './LongTextField.vue'
import RichTextField from './RichTextField.vue'
import NumberField from './NumberField.vue'
import { recordToRequest } from './records'
import RepeaterField from './RepeaterField.vue'
import SelectField from './SelectField.vue'
import TagsField from './TagsField.vue'
import TextField from './TextField.vue'

/**
 * What the form gives every editor. An editor declares all of these, also the ones it has no use for: Vue would put an
 * undeclared one on the editor's outer element as an HTML attribute.
 */
export interface FieldEditorProps<Value = unknown> {
  field: FieldView
  modelValue: Value
  /** The message about the field itself; the form already shows it. */
  error?: string
  /** The messages about something inside the value, by path below the field, such as `[1].heading`. */
  errors?: Record<string, string>
  /** The record classes of the content type, by name. */
  records: Record<string, RecordView>
  /** The values of the whole item's form, for an editor that depends on another field. Not to be changed. */
  form: Readonly<Record<string, unknown>>
  /** The current values of the record the field is in, with its `_type` and `_id`; absent at the top level. Not to be changed. */
  record?: Readonly<RecordValue>
}

/**
 * A place in a content type: a field, or the form around it. `path` holds field keys joined by dots, such as
 * `sections.links` for the `links` of every record in `sections`; it names no record class and no position. The item's
 * own form has the path ''.
 */
export interface FieldPlace {
  typeApiId: string
  path: string
}

/**
 * How the admin edits one field type. Mirrors the backend's FieldTypeRegistry.
 * The component takes FieldEditorProps and emits `update:modelValue`.
 */
export interface FieldEditorDef {
  component: Component
  /** The value a new entry starts with. */
  empty: (field: FieldView) => unknown
  /**
   * Converts the form value to what the API expects (e.g. a media object to its id). `place` is the field's own; a list
   * hands it on, so that the editors registered for fields inside its records are found.
   */
  toRequest?: (value: unknown, field: FieldView, records: Record<string, RecordView>, place?: FieldPlace) => unknown
}

// The editor of each kind of field, by the kind's JSON name. Filled at the end of this file.
const editors = new Map<string, FieldEditorDef>()

/** Sets the editor for a kind of field, replacing the one it had. */
export function registerField(type: string, def: FieldEditorDef): void {
  editors.set(type, def)
}

/** The editor for a kind of field. Throws for a kind that has none. */
export function fieldEditor(type: string): FieldEditorDef {
  const def = editors.get(type)
  if (!def) throw new Error(`No editor registered for field type "${type}"`)
  return def
}

// ---- editors that modules register for one field of one content type

/** By content type and path. Filled by the modules' bundles, before the app starts. */
export const fieldOverrides = new Map<string, FieldEditorDef>()
const overrideKey = (typeApiId: string, fieldPath: string) => `${typeApiId}:${fieldPath}`

/**
 * Adds a module's editor for one field of one content type; this is window.AquilaAdmin.registerFieldEditor. The first
 * one stays: a second for the same field is refused and logged to the console.
 */
export function registerFieldEditor(typeApiId: string, fieldPath: string, def: FieldEditorDef): void {
  const key = overrideKey(typeApiId, fieldPath)
  if (fieldOverrides.has(key)) {
    console.error(`The editor for the field "${fieldPath}" of "${typeApiId}" was not added: the field already has one`)
    return
  }
  fieldOverrides.set(key, def)
}

/**
 * The editor a module registered for the field, else the one for its kind. A registered one without a toRequest edits
 * the value in the kind's own shape, so it gets the kind's: media objects would otherwise be sent instead of their ids.
 */
export function fieldEditorFor(typeApiId: string, fieldPath: string, type: string): FieldEditorDef {
  const def = fieldOverrides.get(overrideKey(typeApiId, fieldPath))
  if (!def) return fieldEditor(type)
  return def.toRequest ? def : { ...def, toRequest: fieldEditor(type).toRequest }
}

/** The place of a field in the form at `form`. */
export function placeOf(form: FieldPlace, key: string): FieldPlace {
  return { typeApiId: form.typeApiId, path: form.path ? `${form.path}.${key}` : key }
}

/** The editor of a field in the form at `form`. A form whose place is not known has the editors of the kinds. */
export function editorIn(form: FieldPlace | undefined, field: FieldView): FieldEditorDef {
  return form ? fieldEditorFor(form.typeApiId, placeOf(form, field.key).path, field.type) : fieldEditor(field.type)
}

/** What an EntryForm tells the lists drawn in it, however deep in a module's editor they are. */
export interface FormContext {
  place: FieldPlace | undefined
  expandAll: boolean
}
// Provided rather than passed as props: a module's editor would have to declare them and hand them on.
export const FORM_CONTEXT: InjectionKey<ComputedRef<FormContext>> = Symbol('the form around a field')

registerField('text', { component: TextField, empty: () => '' })
registerField('longText', { component: LongTextField, empty: () => '' })
registerField('number', { component: NumberField, empty: () => null })
registerField('boolean', { component: BooleanField, empty: () => false })
registerField('date', { component: DateField, empty: () => '' })
registerField('dateTime', { component: DateTimeField, empty: () => '' })
registerField('select', { component: SelectField, empty: () => null })
registerField('richText', { component: RichTextField, empty: () => '' })
registerField('tags', { component: TagsField, empty: () => [] })

// Media values arrive as objects; the API wants ids.
registerField('media', {
  component: MediaField,
  empty: () => null,
  toRequest: (v) => (v as { id: number } | null)?.id ?? null,
})
registerField('mediaList', {
  component: MediaListField,
  empty: () => [],
  toRequest: (v) => ((v as { id: number }[] | null) ?? []).map((m) => m.id),
})

// Link values arrive as {id, title, slug}; the API wants ids.
registerField('link', {
  component: LinkField,
  empty: () => null,
  toRequest: (v) => (v as { id: number } | null)?.id ?? null,
})
registerField('links', {
  component: LinksField,
  empty: () => [],
  toRequest: (v) => ((v as { id: number }[] | null) ?? []).map((x) => x.id),
})

// Records arrive in the shape the form edits; each inner value is converted as its own kind asks.
registerField('repeater', {
  // Read when it is drawn, not now: a repeater draws forms and a form draws repeaters, so these files import each other,
  // and RepeaterField may not be loaded yet when this line runs.
  get component() {
    return RepeaterField
  },
  empty: () => [],
  toRequest: (v, _field, records, place) =>
    ((v as RecordValue[] | null) ?? []).map((r) => recordToRequest(r, records[r._type], records, place)),
})
