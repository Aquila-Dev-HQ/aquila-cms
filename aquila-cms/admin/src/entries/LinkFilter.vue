<script setup lang="ts">
import { ref } from 'vue'
import type { FieldView } from '../api/types'
import { useLinkSearch, type LinkItem } from '../fields/useLinkSearch'

// A list filter on a link field: the same server-side search as the edit form's LinkField, but the value is the
// target's id as a string (the list API takes link filters as `key=<target id>`).
const props = defineProps<{ field: FieldView; modelValue: string }>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const { items, loading, search, opened } = useLinkSearch(() => props.field)
// Remember the picked item: the menu's options change as the user types, but the chosen label must stay.
const picked = ref<LinkItem | undefined>()

function pick(i: LinkItem | undefined) {
  picked.value = i
  emit('update:modelValue', i ? String(i.value) : '')
}
</script>

<template>
  <div class="flex items-center gap-1">
    <USelectMenu
      :model-value="modelValue ? picked : undefined"
      :items="items"
      :loading="loading"
      by="value"
      ignore-filter
      :placeholder="field.label"
      class="w-44"
      @update:search-term="search"
      @update:open="opened"
      @update:model-value="pick"
    />
    <UButton v-if="modelValue" icon="i-lucide-x" color="neutral" variant="ghost" :aria-label="`Clear ${field.label}`" @click="pick(undefined)" />
  </div>
</template>
