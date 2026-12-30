<script setup lang="ts">
import { computed, ref } from 'vue'
import type { AdminMediaView } from '../api/types'
import { useMediaPicker } from '../media/useMediaPicker'
import type { FieldEditorProps } from './registry'

// mediaList: an ordered list of media; thumbnails can be dragged to reorder.
const props = defineProps<FieldEditorProps>()
const emit = defineEmits<{ 'update:modelValue': [value: AdminMediaView[]] }>()
const { pick } = useMediaPicker()

const items = computed(() => (Array.isArray(props.modelValue) ? (props.modelValue as AdminMediaView[]) : []))
// The position of the thumbnail that is being dragged; null when none is.
const dragFrom = ref<number | null>(null)

// Opens the shared media picker and adds what was picked to the end, without the items the list already has.
async function choose() {
  const picked = await pick({ multiple: true })
  if (picked) emit('update:modelValue', [...items.value, ...picked.filter((p) => !items.value.some((i) => i.id === p.id))])
}
function remove(index: number) {
  emit('update:modelValue', items.value.filter((_, i) => i !== index))
}
// Moves the dragged thumbnail to the position of the one it was dropped on.
function drop(to: number) {
  const from = dragFrom.value
  dragFrom.value = null
  if (from === null || from === to) return
  const next = [...items.value]
  const [moved] = next.splice(from, 1)
  next.splice(to, 0, moved!)
  emit('update:modelValue', next)
}
</script>

<template>
  <div class="flex flex-wrap items-center gap-3">
    <div
      v-for="(item, i) in items"
      :key="item.id"
      draggable="true"
      class="relative size-20 rounded-md border border-default bg-elevated flex items-center justify-center overflow-hidden cursor-grab"
      @dragstart="dragFrom = i"
      @dragover.prevent
      @drop.prevent="drop(i)"
    >
      <img v-if="item.mimeType?.startsWith('image/')" :src="item.url" :alt="item.altText ?? ''" class="w-full h-full object-contain" />
      <UIcon v-else name="i-lucide-file-text" class="size-8 text-muted" />
      <UButton icon="i-lucide-x" size="xs" color="neutral" variant="solid" class="absolute top-0.5 right-0.5" aria-label="Remove" data-test="remove" @click="remove(i)" />
    </div>
    <UButton color="neutral" variant="outline" label="Choose…" data-test="choose" @click="choose" />
  </div>
</template>
