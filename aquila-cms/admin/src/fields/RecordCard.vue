<script lang="ts">
/** The messages about one record: about the record itself, and those its form shows beside the fields. */
export interface CardErrors {
  own: string[]
  byField: Record<string, string>
  nested: Record<string, Record<string, string>>
}
</script>

<script setup lang="ts">
import { computed, nextTick, ref, useId, useTemplateRef, watch } from 'vue'
import type { RecordValue, RecordView } from '../api/types'
import EntryForm from './EntryForm.vue'
import { isUnread, recordSummary } from './records'
import type { FieldPlace } from './registry'

// One record of a RepeaterField: a heading with its buttons and, when open, the form for its fields. A record that could
// not be read says so and can only be removed.
const props = defineProps<{
  record: RecordValue
  /** The record's class; undefined when it is gone. */
  type: RecordView | undefined
  /** The record classes of the content type, by name, for the form inside. */
  records: Record<string, RecordView>
  /** The whole item's values, passed on to the editors. */
  form: Readonly<Record<string, unknown>>
  /** Where the list is that the record is in. */
  place?: FieldPlace
  /** The messages about this record; absent when there are none. */
  errors?: CardErrors
  /** Whether the form is showing. The list keeps this; the card asks for a change with `toggle`. */
  expanded: boolean
  /** The first and the last card of the list cannot move up and down. */
  first: boolean
  last: boolean
}>()
const emit = defineEmits<{
  /** The record with a field changed. */
  'update:record': [value: RecordValue]
  toggle: []
  /** Asks to move the record one place up (-1) or down (1). */
  move: [by: -1 | 1]
  remove: []
  /** A drag by the handle starts, and ends (also when it is given up). */
  grab: []
  release: []
}>()

const bodyId = useId()
const unread = computed(() => isUnread(props.record, props.type))
// What the card is called, in the two parts the heading styles differently.
const label = computed(() => props.type?.label ?? `Unknown type ${props.record._type ?? ''}`.trim())
const summary = computed(() => {
  const text = props.type && !unread.value ? recordSummary(props.record, props.type) : ''
  return text && ` · "${text}"`
})
// The form of a record has one group without a label: all its fields, in the order of the class.
const sections = computed(() => [{ label: null, keys: (props.type?.fields ?? []).map((f) => f.key) }])

// The form is made when the card first opens (a long list of rich text would be slow) and only hidden after that, so what
// the editors in it remember, such as the undo history and which nested cards are open, survives a collapse.
const drawn = ref(props.expanded)
watch(() => props.expanded, (open) => { if (open) drawn.value = true })

// A move button: asks the list to move the record, then focuses the button again, or its neighbour if it got disabled.
async function move(by: -1 | 1, event: MouseEvent) {
  const pressed = event.currentTarget as HTMLButtonElement
  const other = (by === -1 ? pressed.nextElementSibling : pressed.previousElementSibling) as HTMLElement
  emit('move', by)
  await nextTick()
  // The browser drops the focus of an element that changes place, and of a button that becomes disabled.
  if (pressed.disabled) other.focus()
  else pressed.focus()
}

const card = useTemplateRef<HTMLElement>('card')
// The handle's dragstart: marks the drag as a move, shows the whole card under the pointer, and tells the list.
function grab(event: DragEvent) {
  const data = event.dataTransfer
  if (data && card.value) {
    data.effectAllowed = 'move'
    data.setData('application/x-aquila-record', '') // some browsers start no drag without data
    data.setDragImage(card.value, 16, 16) // the whole card, not just its handle
  }
  emit('grab')
}
</script>

<template>
  <div ref="card" role="group" :aria-label="label + summary" class="rounded-md border border-default" data-test="record-card">
    <div class="flex items-center gap-1 px-2 py-1">
      <template v-if="unread">
        <UIcon name="i-lucide-triangle-alert" class="size-4 shrink-0 text-warning" />
        <p class="flex-1 min-w-0 text-sm break-words">
          <template v-if="record._reason"><span v-if="type" class="font-medium">{{ type.label }} · </span>Can't be read: {{ record._reason }}</template>
          <template v-else>Unknown type <code>{{ record._type }}</code></template>
        </p>
      </template>
      <template v-else>
        <!-- Not for the keyboard: the move buttons do the same there. -->
        <span draggable="true" title="Drag to reorder" aria-hidden="true" class="flex p-1 cursor-grab text-muted" data-test="drag-handle" @dragstart="grab" @dragend="emit('release')">
          <UIcon name="i-lucide-grip-vertical" class="size-4" />
        </span>
        <button type="button" class="flex flex-1 min-w-0 items-center gap-2 py-1 text-left text-sm" :aria-expanded="expanded" :aria-controls="bodyId" data-test="toggle" @click="emit('toggle')">
          <span class="truncate" data-test="heading"><span class="font-medium">{{ label }}</span><span class="text-muted">{{ summary }}</span></span>
          <template v-if="errors">
            <!-- Icons are hidden from screen readers, so the mark is also there as text. -->
            <UIcon name="i-lucide-circle-alert" class="size-4 shrink-0 text-error" />
            <span class="sr-only">Has errors</span>
          </template>
          <UIcon :name="expanded ? 'i-lucide-chevron-down' : 'i-lucide-chevron-right'" class="ml-auto size-4 shrink-0 text-muted" />
        </button>
        <UButton icon="i-lucide-arrow-up" size="xs" color="neutral" variant="ghost" aria-label="Move up" :disabled="first" @click="move(-1, $event)" />
        <UButton icon="i-lucide-arrow-down" size="xs" color="neutral" variant="ghost" aria-label="Move down" :disabled="last" @click="move(1, $event)" />
      </template>
      <UButton icon="i-lucide-x" size="xs" color="neutral" variant="ghost" aria-label="Remove" @click="emit('remove')" />
    </div>
    <ul v-if="errors?.own.length" class="px-3 pb-2 text-sm text-error" data-test="record-errors">
      <li v-for="m in errors.own" :key="m">{{ m }}</li>
    </ul>
    <div v-if="!unread" v-show="expanded" :id="bodyId" class="border-t border-default p-3">
      <EntryForm
        v-if="drawn"
        :model-value="record"
        :fields="type!.fields"
        :sections="sections"
        :records="records"
        :form="form"
        :record="record"
        :type-api-id="place?.typeApiId"
        :path="place?.path"
        :errors="errors?.byField"
        :nested="errors?.nested"
        @update:model-value="emit('update:record', $event as RecordValue)"
      />
    </div>
  </div>
</template>
