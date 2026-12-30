<script setup lang="ts">
import { computed, ref } from 'vue'
import { CalendarDate, Time } from '@internationalized/date'
import { fromLocalParts, toLocalParts } from './dateTime'
import type { FieldEditorProps } from './registry'

// dateTime: an ISO-8601 string with an offset (the server stores it as UTC). The user edits it in local time.
const props = defineProps<FieldEditorProps>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const parts = computed(() => (typeof props.modelValue === 'string' && props.modelValue ? toLocalParts(props.modelValue) : null))
const date = computed(() => (parts.value ? new CalendarDate(parts.value.year, parts.value.month, parts.value.day) : undefined))
// A time typed before any date is chosen is kept here until the date arrives.
const pendingTime = ref<Time | undefined>()
const time = computed(() => (parts.value ? new Time(parts.value.hour, parts.value.minute) : pendingTime.value))

// Called with the half that changed (null when it was cleared); the other half is taken from the current value.
function change(next: { date?: CalendarDate | null; time?: Time | null }) {
  const d = next.date === undefined ? date.value : next.date
  const t = next.time === undefined ? time.value : next.time
  if (next.time !== undefined) pendingTime.value = next.time ?? undefined
  // A date with no time yet means midnight; a time without a date is not a value.
  emit('update:modelValue', d ? fromLocalParts(d.year, d.month, d.day, t?.hour ?? 0, t?.minute ?? 0) : '')
}
</script>

<template>
  <div class="flex gap-2">
    <UInputDate :model-value="date" @update:model-value="change({ date: ($event as CalendarDate | null | undefined) ?? null })" />
    <UInputTime :model-value="time" @update:model-value="change({ time: ($event as Time | null | undefined) ?? null })" />
  </div>
</template>
