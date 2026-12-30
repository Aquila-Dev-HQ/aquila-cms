<script setup lang="ts">
import { computed, inject, nextTick, ref, shallowRef, toRaw, useTemplateRef, watch } from 'vue'
import type { RecordValue } from '../api/types'
import { sortErrors } from './form'
import RecordCard, { type CardErrors } from './RecordCard.vue'
import { emptyRecord, isUnread, newRecordId } from './records'
import { FORM_CONTEXT, placeOf, type FieldEditorProps } from './registry'

// repeater: an ordered list of records, each a card with its own form. A record may hold a repeater again, which is
// this same component inside the card.
const props = defineProps<FieldEditorProps>()
const emit = defineEmits<{ 'update:modelValue': [value: RecordValue[]] }>()

const context = inject(FORM_CONTEXT, undefined)
/** Where this list is, which is what the editors of its records' fields are looked up by. */
const place = computed(() => context?.value.place && placeOf(context.value.place, props.field.key))

/** A list longer than this starts with its cards collapsed. */
const OPEN_UP_TO = 3

const items = computed(() => (Array.isArray(props.modelValue) ? (props.modelValue as RecordValue[]) : []))
// The class of a record; undefined when the content type no longer has it.
const typeOf = (record: RecordValue) => props.records[record._type]

// What the list knows about a record (open, errors) is kept by key, so it follows the record when it moves. The key is
// the record's id. A record that could not be read may lack one or repeat another's, and must not be given one; it is
// never edited, so the object itself stands for it.
const unreadKeys = new WeakMap<object, string>()
function keyOf(record: RecordValue): string {
  if (record._id && !isUnread(record, typeOf(record))) return record._id
  const object = toRaw(record)
  if (!unreadKeys.has(object)) unreadKeys.set(object, `unread-${newRecordId()}`)
  return unreadKeys.get(object)!
}

// ---- open and collapsed
// `known` holds the keys of the records seen so far, `expanded` those whose card is open.
const known = new Set<string>()
const expanded = ref(new Set<string>())
// Decided once per record, when it first appears: adding a fourth record must not collapse the other three.
watch(
  items,
  (list) => {
    for (const key of list.map(keyOf)) {
      if (!known.has(key) && (list.length <= OPEN_UP_TO || context?.value.expandAll)) expanded.value.add(key)
      known.add(key)
    }
  },
  { immediate: true },
)
// Opens a collapsed card and collapses an open one.
function toggle(key: string) {
  if (!expanded.value.delete(key)) expanded.value.add(key)
}

// ---- errors
// The messages for each card, by record key, and those that name no record of this list, shown below it.
const cardErrors = shallowRef(new Map<string, CardErrors>())
const otherErrors = shallowRef<string[]>([])
// The server names a record by its position in the list that was sent. The user may move or remove records before the
// next save, so the positions are resolved once, when the errors arrive.
watch(
  () => props.errors,
  (errors) => {
    const byRecord = new Map<RecordValue, Record<string, string>>()
    const other: string[] = []
    for (const [path, message] of Object.entries(errors ?? {})) {
      const [, index, rest] = /^\[(\d+)\]\.?(.*)$/.exec(path) ?? []
      const record = items.value[Number(index)]
      if (record) byRecord.set(record, { ...byRecord.get(record), [rest]: message })
      else other.push(`${path}: ${message}`)
    }
    const cards = new Map<string, CardErrors>()
    for (const [record, messages] of byRecord) {
      const type = typeOf(record)
      const { byField, nested, rest } = sortErrors(isUnread(record, type) ? [] : type.fields, messages)
      const own = Object.entries(rest).map(([path, message]) => (path ? `${path}: ${message}` : message))
      cards.set(keyOf(record), { own, byField, nested })
      expanded.value.add(keyOf(record))
    }
    cardErrors.value = cards
    otherErrors.value = other
  },
  { immediate: true },
)

// ---- changing the list
const root = useTemplateRef<HTMLElement>('root')
const list = useTemplateRef<HTMLElement>('list')

// A card's form changed its record: put the new one in its place.
function update(index: number, record: RecordValue) {
  emit('update:modelValue', items.value.map((r, i) => (i === index ? record : r)))
}

// The names of the record classes this list may hold. A mixed list offers them in a menu under Add; any other list
// adds a record of the first.
const names = computed(() => (Array.isArray(props.field.options?.records) ? (props.field.options.records as string[]) : []))
const choices = computed(() =>
  names.value.filter((name) => props.records[name]).map((name) => ({ label: props.records[name].label, onSelect: () => add(name) })),
)
// Adds a new record of the class at the end, with its card open, and scrolls it into view.
async function add(name: string) {
  const record = emptyRecord(props.records[name], place.value)
  known.add(record._id!)
  expanded.value.add(record._id!)
  emit('update:modelValue', [...items.value, record])
  await nextTick()
  // The button is above the list, so the new card may be out of sight. (The test DOM has no scrollIntoView.)
  list.value?.lastElementChild?.scrollIntoView?.({ block: 'nearest' })
}

// Removes the record at the position and moves the keyboard focus on.
async function remove(index: number) {
  emit('update:modelValue', items.value.filter((_, i) => i !== index))
  await nextTick()
  // The pressed button is gone; keyboard users continue at the card that took its place, or at Add.
  const next = list.value?.children[Math.min(index, items.value.length - 1)] ?? root.value
  next?.querySelector('button')?.focus()
}

// Moves the record at `from` to the position `to`.
function move(from: number, to: number) {
  const next = [...items.value]
  const [moved] = next.splice(from, 1)
  next.splice(to, 0, moved)
  emit('update:modelValue', next)
}

// Drag events bubble: a card also hears those of a list nested in it, of a media list, and of text dropped in an input.
// Only a drag that started at one of this list's own handles sets dragFrom; everything else is left alone.
const dragFrom = ref<number | null>(null)
function dragOver(event: DragEvent) {
  if (dragFrom.value !== null) event.preventDefault()
}
function drop(event: DragEvent, to: number) {
  const from = dragFrom.value
  if (from === null) return
  event.preventDefault()
  dragFrom.value = null
  if (from !== to) move(from, to)
}
</script>

<template>
  <div ref="root" role="group" :aria-label="field.label" class="space-y-2">
    <div class="flex justify-end">
      <UDropdownMenu v-if="field.options?.mixed" :items="choices" :content="{ align: 'end' }">
        <UButton icon="i-lucide-plus" label="Add" size="sm" color="neutral" variant="outline" data-test="add" />
      </UDropdownMenu>
      <UButton v-else icon="i-lucide-plus" label="Add" size="sm" color="neutral" variant="outline" data-test="add" @click="add(names[0])" />
    </div>
    <div ref="list" class="space-y-2">
      <RecordCard
        v-for="(record, i) in items"
        :key="keyOf(record)"
        :record="record"
        :type="typeOf(record)"
        :records="records"
        :form="form"
        :place="place"
        :errors="cardErrors.get(keyOf(record))"
        :expanded="expanded.has(keyOf(record))"
        :first="i === 0"
        :last="i === items.length - 1"
        :class="{ 'opacity-50': dragFrom === i }"
        @update:record="update(i, $event)"
        @toggle="toggle(keyOf(record))"
        @move="move(i, i + $event)"
        @remove="remove(i)"
        @grab="dragFrom = i"
        @release="dragFrom = null"
        @dragover="dragOver"
        @drop="drop($event, i)"
      />
    </div>
    <ul v-if="otherErrors.length" class="text-sm text-error" data-test="other-errors">
      <li v-for="m in otherErrors" :key="m">{{ m }}</li>
    </ul>
  </div>
</template>
