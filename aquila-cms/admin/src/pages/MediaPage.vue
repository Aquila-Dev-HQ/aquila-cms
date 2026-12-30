<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ApiError } from '../api/client'
import { listMedia } from '../api/endpoints'
import type { AdminMediaView } from '../api/types'
import MediaDetail from '../media/MediaDetail.vue'
import MediaGrid from '../media/MediaGrid.vue'
import MediaUpload from '../media/MediaUpload.vue'

// The media library page: an upload area, the grid of every file, and a panel with the details of the file clicked.
const toast = useToast()
const items = ref<AdminMediaView[]>([])
const current = ref<AdminMediaView | null>(null)
const open = ref(false)

onMounted(async () => {
  try {
    items.value = await listMedia()
  } catch (e) {
    toast.add({ title: e instanceof ApiError ? e.detail : 'Could not load media', color: 'error' })
  }
})

function show(item: AdminMediaView) {
  current.value = item
  open.value = true
}
// The panel saved a change: put the new version in the grid and in the panel.
function updated(m: AdminMediaView) {
  items.value = items.value.map((i) => (i.id === m.id ? m : i))
  current.value = m
}
// The panel deleted the file: take it out of the grid and close the panel.
function deleted(id: number) {
  items.value = items.value.filter((i) => i.id !== id)
  open.value = false
}
</script>

<template>
  <div class="space-y-6">
    <MediaUpload @uploaded="(m) => (items = [m, ...items])" />
    <MediaGrid :items="items" selectable="none" @open="show" />
    <USlideover v-model:open="open" title="Media details">
      <template #body>
        <MediaDetail v-if="current" :key="current.id" :media="current" @updated="updated" @deleted="deleted" />
      </template>
    </USlideover>
  </div>
</template>
