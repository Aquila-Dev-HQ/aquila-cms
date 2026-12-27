<script setup lang="ts">
import { computed } from 'vue'
import type { LinkValue } from '../api/types'
import { toItem, toLinkValue, useLinkSearch, type LinkItem } from './useLinkSearch'
import type { FieldEditorProps } from './registry'

// links: an ordered list of items of the field's target type, picked from a searchable multi-select.
// Items already in the list keep their slug; newly picked ones get it from the server on the next load.
const props = defineProps<FieldEditorProps<LinkValue[] | null>>()
const emit = defineEmits<{ 'update:modelValue': [value: LinkValue[]] }>()

const { items, loading, search, opened } = useLinkSearch(() => props.field)
const selected = computed(() => (props.modelValue ?? []).map(toItem))

function change(chosen: LinkItem[]) {
  const existing = new Map((props.modelValue ?? []).map((v) => [v.id, v]))
  emit('update:modelValue', chosen.map((i) => existing.get(i.value) ?? toLinkValue(i)))
}
</script>

<template>
  <div class="flex gap-2">
    <USelectMenu
      :model-value="selected"
      :items="items"
      :loading="loading"
      by="value"
      multiple
      ignore-filter
      placeholder="Search..."
      class="w-full"
      @update:search-term="search"
      @update:open="opened"
      @update:model-value="change"
    />
    <UButton
      v-if="!field.required && selected.length"
      icon="i-lucide-x"
      color="neutral"
      variant="ghost"
      aria-label="Clear selection"
      @click="emit('update:modelValue', [])"
    />
  </div>
</template>
