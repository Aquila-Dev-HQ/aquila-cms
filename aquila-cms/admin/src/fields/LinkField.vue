<script setup lang="ts">
import { computed } from 'vue'
import type { LinkValue } from '../api/types'
import { toItem, toLinkValue, useLinkSearch, type LinkItem } from './useLinkSearch'
import type { FieldEditorProps } from './registry'

// link: one item of the field's target type, picked from a searchable menu. Optional fields get a button to clear it.
const props = defineProps<FieldEditorProps<LinkValue | null>>()
const emit = defineEmits<{ 'update:modelValue': [value: LinkValue | null] }>()

const { items, loading, search, opened } = useLinkSearch(() => props.field)
const selected = computed(() => (props.modelValue ? toItem(props.modelValue) : undefined))
</script>

<template>
  <div class="flex gap-2">
    <USelectMenu
      :model-value="selected"
      :items="items"
      :loading="loading"
      by="value"
      ignore-filter
      placeholder="Search..."
      class="w-full"
      @update:search-term="search"
      @update:open="opened"
      @update:model-value="(i: LinkItem | undefined) => emit('update:modelValue', i ? toLinkValue(i) : null)"
    />
    <UButton
      v-if="!field.required && modelValue"
      icon="i-lucide-x"
      color="neutral"
      variant="ghost"
      aria-label="Clear selection"
      @click="emit('update:modelValue', null)"
    />
  </div>
</template>
