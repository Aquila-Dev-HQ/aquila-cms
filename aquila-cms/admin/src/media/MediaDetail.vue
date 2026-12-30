<script setup lang="ts">
import { adminMediaSrc } from './mediaPath'
import { computed, onMounted, ref } from 'vue'
import { ApiError } from '../api/client'
import { deleteMedia, mediaUsage, updateMediaAlt } from '../api/endpoints'
import type { AdminMediaView, MediaUsage } from '../api/types'

// The details of one media file, in the media page's side panel: a preview, its alt text, where it is used, and
// Delete, which is disabled while anything uses the file. Emits the changed media item, or the id it deleted.
const props = defineProps<{ media: AdminMediaView }>()
const emit = defineEmits<{ updated: [media: AdminMediaView]; deleted: [id: number] }>()
const toast = useToast()

const confirmOpen = ref(false)
const alt = ref(props.media.altText ?? '')
const usage = ref<MediaUsage[]>([])
const inUse = computed(() => usage.value.length > 0)

onMounted(async () => {
  try {
    usage.value = await mediaUsage(props.media.id)
  } catch (e) {
    toast.add({ title: e instanceof ApiError ? e.detail : 'Could not load usage', color: 'error' })
  }
})

// Runs when the alt text input loses focus; saves only when the text has changed.
async function saveAlt() {
  if (alt.value === (props.media.altText ?? '')) return
  try {
    emit('updated', await updateMediaAlt(props.media.id, alt.value))
  } catch (e) {
    toast.add({ title: e instanceof ApiError ? e.detail : 'Could not save alt text', color: 'error' })
  }
}

// Copies the file's public URL as an absolute one, also when the server sent only a path.
async function copyUrl() {
  await navigator.clipboard.writeText(new URL(props.media.url, window.location.origin).toString())
  toast.add({ title: 'URL copied' })
}

async function remove() {
  confirmOpen.value = false
  try {
    await deleteMedia(props.media.id)
    emit('deleted', props.media.id)
  } catch (e) {
    // e.g. 409: someone started using it since we looked
    toast.add({ title: e instanceof ApiError ? e.detail : 'Could not delete', color: 'error' })
  }
}

// A file size to read: whole kilobytes (at least 1) below one megabyte, else megabytes with one decimal.
function size(bytes: number) {
  return bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`
}
</script>

<template>
  <div class="space-y-4">
    <img v-if="media.mimeType.startsWith('image/')" :src="adminMediaSrc(media.url)" :alt="media.altText ?? media.filename" class="w-full max-h-64 object-contain bg-elevated rounded-md" />
    <UIcon v-else name="i-lucide-file-text" class="size-16 text-muted" />
    <dl class="text-sm space-y-1">
      <div><dt class="inline text-muted">File: </dt><dd class="inline">{{ media.filename }}</dd></div>
      <div><dt class="inline text-muted">Size: </dt><dd class="inline">{{ size(media.sizeBytes) }}</dd></div>
      <div v-if="media.width && media.height"><dt class="inline text-muted">Dimensions: </dt><dd class="inline">{{ media.width }} x {{ media.height }}</dd></div>
    </dl>
    <UFormField label="Alt text">
      <UInput v-model="alt" class="w-full" data-test="alt" @blur="saveAlt" />
    </UFormField>
    <UButton icon="i-lucide-copy" color="neutral" variant="outline" label="Copy URL" @click="copyUrl" />
    <div>
      <h3 class="text-sm font-medium mb-1">Used by</h3>
      <p v-if="!inUse" class="text-sm text-muted">Not used by any entry.</p>
      <ul v-else class="text-sm space-y-1">
        <li v-for="u in usage" :key="`${u.typeApiId}-${u.itemId}-${u.via}`">
          <!-- typeApiId is null for an entity the CMS doesn't manage: there is no admin page to link to. -->
          <RouterLink v-if="u.typeApiId" :to="`/types/${u.typeApiId}/items/${u.itemId}`" class="text-primary hover:underline">{{ u.title || `${u.typeApiId} #${u.itemId}` }}</RouterLink>
          <span v-else>{{ u.title || `#${u.itemId}` }} ({{ u.via }})</span>
        </li>
      </ul>
    </div>
    <UTooltip :text="`In use by ${usage.length} ${usage.length === 1 ? 'entry' : 'entries'}`" :disabled="!inUse">
      <span class="inline-block">
        <UButton icon="i-lucide-trash-2" color="error" variant="soft" label="Delete" :disabled="inUse" data-test="delete" @click="confirmOpen = true" />
      </span>
    </UTooltip>
    <UModal v-model:open="confirmOpen" title="Delete this file?" description="The file is removed for good.">
      <template #footer>
        <UButton label="Cancel" color="neutral" variant="outline" @click="confirmOpen = false" />
        <UButton label="Delete" color="error" data-test="confirm-delete" @click="remove" />
      </template>
    </UModal>
  </div>
</template>
