<script setup lang="ts">
import type { FieldEditorProps } from './registry'

// number: a JSON number, or null while the input is empty. options.integer steps by 1; min and max bound it when set.
defineProps<FieldEditorProps>()
defineEmits<{ 'update:modelValue': [value: number | null] }>()
</script>

<template>
  <UInputNumber
    :model-value="(modelValue as number | null) ?? undefined"
    :step="field.options?.integer ? 1 : undefined"
    :min="(field.options?.min as number | null | undefined) ?? undefined"
    :max="(field.options?.max as number | null | undefined) ?? undefined"
    class="w-full"
    @update:model-value="$emit('update:modelValue', typeof $event === 'number' && !Number.isNaN($event) ? $event : null)"
  />
</template>
