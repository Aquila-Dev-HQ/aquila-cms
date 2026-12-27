<script setup lang="ts">
import type { FieldEditorProps } from './registry'

// text: a single-line string. The browser stops typing at options.maxLength; the server enforces it too.
defineProps<FieldEditorProps>()
defineEmits<{ 'update:modelValue': [value: string] }>()
</script>

<template>
  <UInput :maxlength="(field.options?.maxLength as number | undefined) ?? undefined" :model-value="(modelValue as string) ?? ''" class="w-full" @update:model-value="$emit('update:modelValue', String($event ?? ''))" />
</template>
