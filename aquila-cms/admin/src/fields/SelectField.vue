<script setup lang="ts">
import { computed } from 'vue'
import type { FieldEditorProps } from './registry'

// select: one of field.options.values, shown as field.options.labels[value] when there is a label. Optional fields get a button to clear the choice.
const props = defineProps<FieldEditorProps>()
const emit = defineEmits<{ 'update:modelValue': [value: string | null] }>()

const items = computed(() => {
  const values = props.field.options?.values
  const labels = (props.field.options?.labels ?? {}) as Record<string, string>
  return Array.isArray(values) ? values.map(String).map((value) => ({ label: labels[value] ?? value, value })) : []
})
const selected = computed(() => (typeof props.modelValue === 'string' && props.modelValue ? props.modelValue : undefined))
</script>

<template>
  <div class="flex gap-2">
    <USelect :model-value="selected" :items="items" placeholder="Select..." class="w-full" @update:model-value="emit('update:modelValue', $event ?? null)" />
    <UButton
      v-if="!field.required && selected"
      icon="i-lucide-x"
      color="neutral"
      variant="ghost"
      aria-label="Clear selection"
      @click="emit('update:modelValue', null)"
    />
  </div>
</template>
