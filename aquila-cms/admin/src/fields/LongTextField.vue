<script setup lang="ts">
import type { FieldEditorProps } from './registry'

// longText: a multi-line string that grows with its content, capped at options.maxLength when the field has one.
defineProps<FieldEditorProps>()
defineEmits<{ 'update:modelValue': [value: string] }>()
</script>

<template>
  <UTextarea
    :model-value="(modelValue as string) ?? ''"
    autoresize
    :maxlength="(field.options?.maxLength as number | undefined) ?? undefined"
    :rows="3"
    class="w-full"
    @update:model-value="$emit('update:modelValue', String($event ?? ''))"
  />
</template>
