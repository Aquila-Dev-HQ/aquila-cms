<script setup lang="ts">
import { computed, inject, provide, readonly } from 'vue'
import type { FieldView, RecordValue, RecordView, SectionView } from '../api/types'
import { editorIn, FORM_CONTEXT, type FieldPlace } from './registry'

// The entry form: one editor per field, grouped in the type's sections (the type's own fields first, then each
// extension's group under its label). The slug and the other capability controls live in the page's side panel.
// A repeater uses it too, for the fields of one record.
const props = defineProps<{
  fields: FieldView[]
  sections: SectionView[]
  modelValue: Record<string, unknown>
  /** Messages keyed by field key. */
  errors?: Record<string, string>
  /** Messages about something inside a field's value: by field key, then by path below the field. */
  nested?: Record<string, Record<string, string>>
  /** The type's record classes, for the repeater fields. */
  records: Record<string, RecordView>
  /** The whole item's values, when this form draws only a part of the item (a record). */
  form?: Readonly<Record<string, unknown>>
  /** The record this form draws the fields of, for the editors in it. */
  record?: Readonly<RecordValue>
  /** The content type, to find the editors that modules registered for its fields. Without it every field has its kind's. */
  typeApiId?: string
  /** For the form of a record: the path of the list it is in, such as `sections`. */
  path?: string
  /** Start with the cards of every list open, for a form in which they can't be opened by hand. Holds for the forms inside too. */
  expandAll?: boolean
}>()
const emit = defineEmits<{ 'update:modelValue': [value: Record<string, unknown>] }>()

// A field changed: emit a copy of the values with that one replaced.
function set(key: string, value: unknown) {
  emit('update:modelValue', { ...props.modelValue, [key]: value })
}

// Editors get it read-only: a change has to go through update:modelValue.
const whole = computed(() => props.form ?? readonly(props.modelValue))
const enclosing = computed(() => props.record && readonly(props.record))

// Where this form is in the content type, by which the editors of its fields are found; undefined without a type.
const place = computed<FieldPlace | undefined>(() =>
  props.typeApiId === undefined ? undefined : { typeApiId: props.typeApiId, path: props.path ?? '' },
)
// What the lists inside are told, however deep they are: this form's place, and expandAll, which a form inside
// another takes over from the outer one.
const outer = inject(FORM_CONTEXT, undefined)
provide(FORM_CONTEXT, computed(() => ({ place: place.value, expandAll: props.expandAll || (outer?.value.expandAll ?? false) })))

// The sections name their fields by key, in the order to draw them; a key that is no field is skipped.
const byKey = computed(() => new Map(props.fields.map((f) => [f.key, f])))
const groups = computed(() =>
  props.sections.map((s) => ({ label: s.label, fields: s.keys.map((k) => byKey.value.get(k)).filter((f): f is FieldView => !!f) })),
)
</script>

<template>
  <div class="space-y-6">
    <section v-for="(g, i) in groups" :key="g.label ?? i" class="space-y-4">
      <h2 v-if="g.label" class="text-lg font-semibold border-b border-default pb-1" data-test="section-heading">{{ g.label }}</h2>
      <UFormField v-for="f in g.fields" :key="f.key" :label="f.label" :name="f.key" :required="f.required" :help="f.help ?? undefined" :error="errors?.[f.key]">
        <component
          :is="editorIn(place, f).component"
          :field="f"
          :model-value="modelValue[f.key]"
          :error="errors?.[f.key]"
          :errors="nested?.[f.key]"
          :records="records"
          :form="whole"
          :record="enclosing"
          @update:model-value="set(f.key, $event)"
        />
      </UFormField>
    </section>
  </div>
</template>
