<script setup lang="ts">
import { computed } from 'vue'
import { parseDate } from '@internationalized/date'
import type { FieldEditorProps } from './registry'

// date: "YYYY-MM-DD", or '' when not set.
const props = defineProps<FieldEditorProps>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

// The stored string as the calendar date UInputDate works with; undefined when it is empty or not a date.
const date = computed(() => {
  try {
    return typeof props.modelValue === 'string' && props.modelValue ? parseDate(props.modelValue) : undefined
  } catch {
    return undefined
  }
})

// Duck-typed so a CalendarDate from another copy of the library still counts.
function isDate(v: unknown): v is { toString(): string } {
  const d = v as { year?: unknown; month?: unknown; day?: unknown } | null
  return !!d && typeof d.year === 'number' && typeof d.month === 'number' && typeof d.day === 'number'
}

// The input changed or was cleared: back to "YYYY-MM-DD", or '' for no date.
function onChange(value: unknown) {
  emit('update:modelValue', isDate(value) ? value.toString() : '')
}
</script>

<template>
  <UInputDate :model-value="date" @update:model-value="onChange" />
</template>
