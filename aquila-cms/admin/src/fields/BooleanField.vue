<script setup lang="ts">
import type { FieldEditorProps } from './registry'

// boolean: a switch. false is a real value, not "empty".
defineProps<FieldEditorProps>()
defineEmits<{ 'update:modelValue': [value: boolean] }>()
</script>

<template>
  <USwitch :model-value="modelValue === true" @update:model-value="$emit('update:modelValue', $event)" />
</template>
