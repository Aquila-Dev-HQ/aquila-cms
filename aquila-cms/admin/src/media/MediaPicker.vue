<script setup lang="ts">
import { ref, watch } from 'vue'
import { ApiError } from '../api/client'
import { listMedia } from '../api/endpoints'
import type { AdminMediaView } from '../api/types'
import MediaGrid from './MediaGrid.vue'
import MediaUpload from './MediaUpload.vue'
import { pickerState, settlePick } from './useMediaPicker'

// The dialog that picks from the media library. AdminLayout mounts the only one; useMediaPicker's pick() opens it,
// and Select or Cancel answers that call through settlePick. A file uploaded here is selected straight away.
const toast = useToast()
const items = ref<AdminMediaView[]>([])
const selected = ref<number[]>([])

// Every time it opens: nothing selected, and the library fetched again.
watch(
  () => pickerState.open,
  async (open) => {
    if (!open) return
    selected.value = []
    try {
      items.value = await listMedia()
    } catch (e) {
      toast.add({ title: e instanceof ApiError ? e.detail : 'Could not load media', color: 'error' })
    }
  },
)

function confirm() {
  // Keep the order the user clicked in.
  settlePick(selected.value.map((id) => items.value.find((m) => m.id === id)).filter((m): m is AdminMediaView => !!m))
}
</script>

<template>
  <UModal :open="pickerState.open" title="Choose media" :ui="{ content: 'max-w-4xl' }" @update:open="(o: boolean) => !o && settlePick(null)">
    <template #body>
      <div class="space-y-4">
        <MediaUpload @uploaded="(m) => { items = [m, ...items]; selected = pickerState.multiple ? [...selected, m.id] : [m.id] }" />
        <MediaGrid v-model:selected="selected" :items="items" :selectable="pickerState.multiple ? 'multiple' : 'single'" />
      </div>
    </template>
    <template #footer>
      <UButton color="neutral" variant="outline" label="Cancel" @click="settlePick(null)" />
      <UButton label="Select" :disabled="selected.length === 0" data-test="select" @click="confirm" />
    </template>
  </UModal>
</template>
