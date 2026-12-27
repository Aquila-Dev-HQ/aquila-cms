<script setup lang="ts">
import type { FieldEditorProps } from './registry'

// tags: a list of strings.
defineProps<FieldEditorProps>()
defineEmits<{ 'update:modelValue': [value: string[]] }>()
</script>

<template>
  <UInputTags :model-value="Array.isArray(modelValue) ? (modelValue as string[]) : []" class="w-full" @update:model-value="$emit('update:modelValue', $event)" />
</template>
