<script setup lang="ts">
import { ref } from 'vue'
import { ApiError } from '../api/client'
import { uploadMedia } from '../api/endpoints'
import type { AdminMediaView } from '../api/types'

// An upload area for the media library, on the media page and in the media picker. Each chosen file is uploaded at
// once and gets a row that shows how it went; `uploaded` is emitted for every file that arrived.
const emit = defineEmits<{ uploaded: [media: AdminMediaView] }>()

// One line of the progress list. `message` says why an upload failed.
interface Row { name: string; state: 'uploading' | 'done' | 'error'; message?: string }
const rows = ref<Row[]>([])
const files = ref<File[]>([])

// Uploads one file and keeps its row up to date. A failure only marks that row; the other files carry on.
async function uploadOne(file: File) {
  const row: Row = { name: file.name, state: 'uploading' }
  rows.value.push(row)
  const live = rows.value[rows.value.length - 1]! // the reactive proxy, so changes re-render
  try {
    emit('uploaded', await uploadMedia(file))
    live.state = 'done'
  } catch (e) {
    live.state = 'error'
    if (e instanceof ApiError) live.message = e.status === 413 ? 'File is too large' : e.detail
    else live.message = 'Upload failed'
  }
}

// The upload area hands over the chosen files. Its own value is emptied again, so it never shows or repeats them;
// the files are uploaded side by side.
async function onFiles(picked: File[] | null | undefined) {
  const batch = picked ?? []
  files.value = []
  await Promise.all(batch.map(uploadOne))
}
</script>

<template>
  <div class="space-y-2">
    <UFileUpload :model-value="files" multiple label="Drop files here or click to upload" :preview="false" class="w-full min-h-24" @update:model-value="onFiles" />
    <ul v-if="rows.length" class="space-y-1 text-sm">
      <li v-for="(row, i) in rows" :key="i" class="flex items-center gap-2" data-test="upload-row">
        <UIcon v-if="row.state === 'uploading'" name="i-lucide-loader-circle" class="animate-spin" data-test="spinner" />
        <UIcon v-else-if="row.state === 'done'" name="i-lucide-circle-check" class="text-success" />
        <UIcon v-else name="i-lucide-circle-alert" class="text-error" />
        <span class="truncate">{{ row.name }}</span>
        <span v-if="row.state === 'done'" class="text-success">Uploaded</span>
        <span v-else-if="row.state === 'error'" class="text-error">{{ row.message }}</span>
      </li>
    </ul>
  </div>
</template>
