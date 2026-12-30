<script setup lang="ts">
import type { AdminMediaView } from '../api/types'
import { useMediaPicker } from '../media/useMediaPicker'
import type { FieldEditorProps } from './registry'

// media: one image or file, or null.
defineProps<FieldEditorProps>()
const emit = defineEmits<{ 'update:modelValue': [value: AdminMediaView | null] }>()
const { pick } = useMediaPicker()

// Opens the shared media picker for one item. Cancelling leaves the value as it is.
async function choose() {
  const picked = await pick({ multiple: false })
  if (picked && picked[0]) emit('update:modelValue', picked[0])
}
</script>

<template>
  <div class="flex items-center gap-3">
    <div v-if="modelValue" class="relative size-20 rounded-md border border-default bg-elevated flex items-center justify-center overflow-hidden">
      <img v-if="(modelValue as AdminMediaView).mimeType?.startsWith('image/')" :src="(modelValue as AdminMediaView).url" :alt="(modelValue as AdminMediaView).altText ?? ''" class="w-full h-full object-contain" />
      <UIcon v-else name="i-lucide-file-text" class="size-8 text-muted" />
      <UButton icon="i-lucide-x" size="xs" color="neutral" variant="solid" class="absolute top-0.5 right-0.5" aria-label="Remove" data-test="remove" @click="emit('update:modelValue', null)" />
    </div>
    <UButton color="neutral" variant="outline" label="Choose…" data-test="choose" @click="choose" />
  </div>
</template>
