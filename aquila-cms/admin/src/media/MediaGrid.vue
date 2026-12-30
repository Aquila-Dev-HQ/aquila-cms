<script setup lang="ts">
import { adminMediaSrc } from './mediaPath'
import type { AdminMediaView } from '../api/types'

// A grid of media thumbnails, for the media page and the media picker. `selectable` decides what a click does:
// 'none' emits `open` with the item, 'single' makes it the selection, 'multiple' adds it to or takes it out of the
// selection. The selection is the v-model `selected`: media ids, in the order they were clicked.
const props = defineProps<{ items: AdminMediaView[]; selectable: 'none' | 'single' | 'multiple' }>()
const selected = defineModel<number[]>('selected', { default: () => [] })
const emit = defineEmits<{ open: [item: AdminMediaView] }>()

function click(item: AdminMediaView) {
  if (props.selectable === 'none') emit('open', item)
  else if (props.selectable === 'single') selected.value = [item.id]
  else selected.value = selected.value.includes(item.id) ? selected.value.filter((i) => i !== item.id) : [...selected.value, item.id]
}
</script>

<template>
  <div class="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-3">
    <button
      v-for="item in items"
      :key="item.id"
      type="button"
      data-test="media-item"
      class="relative aspect-square rounded-md border bg-elevated overflow-hidden flex items-center justify-center"
      :class="selected.includes(item.id) ? 'border-primary ring-2 ring-primary' : 'border-default'"
      :title="item.filename"
      @click="click(item)"
    >
      <img v-if="item.mimeType.startsWith('image/')" :src="adminMediaSrc(item.url)" :alt="item.altText ?? item.filename" class="w-full h-full object-contain" />
      <UIcon v-else name="i-lucide-file-text" class="size-10 text-muted" />
      <UIcon v-if="selected.includes(item.id)" name="i-lucide-circle-check" class="absolute top-1 right-1 size-5 text-primary" />
    </button>
  </div>
</template>
