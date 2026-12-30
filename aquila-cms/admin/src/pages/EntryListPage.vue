<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { TableColumn } from '@nuxt/ui'
import { ApiError } from '../api/client'
import { bulk, listItems } from '../api/endpoints'
import type { AdminItem, AdminMediaView, BulkAction, LinkValue, StatusFilter } from '../api/types'
import LinkFilter from '../entries/LinkFilter.vue'
import { ANY, bulkSummary, deleteNote, filterDefs, listColumns, nextSort, PAGE_SIZE, statusBadge, toParams } from '../entries/listQuery'
import { relativeTime } from '../entries/relativeTime'
import { DEBOUNCE_MS } from '../fields/useLinkSearch'
import { adminMediaSrc } from '../media/mediaPath'
import { useTypes } from '../stores/types'

// The list page of one content type: a table of its items that can be searched, filtered, sorted and paged, with
// bulk actions on the selected rows. A click on a row opens the item's edit page.
const route = useRoute()
const router = useRouter()
const toast = useToast()
const types = useTypes()

const apiId = computed(() => String(route.params.apiId))
const type = computed(() => types.byApiId(apiId.value))
const typeName = computed(() => type.value?.plural ?? apiId.value)

const columns = computed(() => (type.value ? listColumns(type.value) : []))
const defs = computed(() => (type.value ? filterDefs(type.value) : []))
// The status menu is drawn by itself, before the filters on fields; filterDefs always puts it first.
const fieldDefs = computed(() => defs.value.filter((d) => d.key !== 'status'))
const statusDef = computed(() => defs.value[0])

const items = ref<AdminItem[]>([])
const total = ref(0)
const loading = ref(false)
const search = ref('')
const status = ref<StatusFilter>(ANY as StatusFilter)
const filters = ref<Record<string, string>>({})
const sort = ref<string | null>(null)
const page = ref(1)
const selected = ref<number[]>([])

const trashedView = computed(() => status.value === 'TRASHED')

// Only the latest request may fill the table, so a slow earlier answer can't overwrite a newer one.
let requestId = 0
async function load() {
  const mine = ++requestId
  loading.value = true
  try {
    const result = await listItems(
      apiId.value,
      toParams({ q: search.value, status: status.value, filters: filters.value, sort: sort.value, page: page.value }),
    )
    if (mine === requestId) {
      items.value = result.items
      total.value = result.total
      selected.value = []
    }
  } catch (e) {
    if (mine === requestId) toast.add({ title: e instanceof ApiError ? e.detail : 'Could not load items', color: 'error' })
  } finally {
    if (mine === requestId) loading.value = false
  }
}

let timer: ReturnType<typeof setTimeout> | undefined
onBeforeUnmount(() => clearTimeout(timer))
// Typing waits for a pause; every other change reloads at once. Any change to what is asked for goes back to page 1.
watch(search, () => {
  clearTimeout(timer)
  page.value = 1
  timer = setTimeout(load, DEBOUNCE_MS)
})
// `resetting` keeps the type-change reset below from also triggering these watchers: it loads once itself.
let resetting = false
watch([status, filters, sort], () => {
  if (resetting) return
  page.value = 1
  load()
}, { deep: true })
watch(page, () => !resetting && load())
// A different content type (sidebar click) reuses this component: reset everything and reload.
watch(
  apiId,
  () => {
    clearTimeout(timer)
    search.value = ''
    status.value = ANY as StatusFilter
    filters.value = {}
    sort.value = null
    items.value = []
    total.value = 0
    selected.value = []
    page.value = 1
    load()
    // Watchers run before the next render; lift the guard once they have seen the reset values.
    resetting = true
    nextTick(() => (resetting = false))
  },
  { immediate: true },
)

// Sets one field filter. The menu's "any" entry clears it: an empty value is left out of the request.
function setFilter(key: string, value: string) {
  filters.value = { ...filters.value, [key]: value === ANY ? '' : value }
}

const open = (id: number) => router.push(`/types/${apiId.value}/items/${id}`)

// ---- selection
const allSelected = computed(() => items.value.length > 0 && selected.value.length === items.value.length)
const toggleAll = (on: boolean | 'indeterminate') => (selected.value = on === true ? items.value.map((i) => i.id) : [])
const isSelected = (id: number) => selected.value.includes(id)
const toggle = (id: number, on: boolean | 'indeterminate') =>
  (selected.value = on === true ? [...selected.value, id] : selected.value.filter((s) => s !== id))

// ---- bulk actions
const busy = ref(false)
const confirmingDelete = ref(false)
// Runs an action on the selected rows, says in a toast how many succeeded and which failed, and loads the list again.
async function runBulk(action: BulkAction) {
  if (!type.value) return
  busy.value = true
  try {
    const result = await bulk(apiId.value, action, selected.value)
    toast.add({
      title: bulkSummary(action, result, type.value),
      color: result.failed.length ? 'warning' : 'success',
    })
    await load()
  } catch (e) {
    toast.add({ title: e instanceof ApiError ? e.detail : 'The action failed', color: 'error' })
  } finally {
    busy.value = false
  }
}
// The delete dialog's confirm button.
async function confirmedDelete(action: BulkAction) {
  confirmingDelete.value = false
  await runBulk(action)
}
// "Delete 4 blog posts?" in the Trashed view the same dialog guards the permanent delete.
const deleteQuestion = computed(
  () => `${trashedView.value ? 'Delete permanently' : 'Delete'} ${selected.value.length} ${(selected.value.length === 1 ? type.value?.name : type.value?.plural)?.toLowerCase()}?`,
)

const deleteDescription = computed(() => deleteNote({ softDeletable: !!type.value?.softDeletable }, trashedView.value))

// ---- cells
// How the list is sorted by a column, in the words aria-sort takes; sortIcon is the arrow that goes with it.
const sortOf = (key: string | null) => (key && sort.value === key ? 'ascending' : key && sort.value === `-${key}` ? 'descending' : 'none')
const sortIcon = (key: string | null) => ({ ascending: 'i-lucide-arrow-up', descending: 'i-lucide-arrow-down', none: 'i-lucide-arrow-up-down' })[sortOf(key)]

// The text of a link cell: the target's title, "(untitled)" for a target without one, nothing when there is no link.
const linkTitle = (v: unknown) => (v as LinkValue | null)?.title || ((v as LinkValue | null) ? '(untitled)' : '')
// Slot names for UTable: `<column id>-header` / `-cell`. Field columns are prefixed so a field called "status" can't clash.
const colId = (c: { kind: string; key: string }) => (c.kind === 'field' ? `f_${c.key}` : c.key)
const headerSlot = (c: { kind: string; key: string }) => `${colId(c)}-header`
const cellSlot = (c: { kind: string; key: string }) => `${colId(c)}-cell`
// The title column is the first one and keeps its bare key; its cell is a link to the item.
const titleSlot = computed(() => `${columns.value[0]?.key}-cell`)
const fieldColumns = computed(() => columns.value.filter((c) => c.kind === 'field'))
const tableColumns = computed<TableColumn<AdminItem>[]>(() => [
  { id: 'select', header: '' },
  ...columns.value.map((c) => ({ id: colId(c), header: c.label })),
])
</script>

<template>
  <div class="space-y-4">
    <div class="flex flex-wrap items-center gap-3">
      <h1 class="text-xl font-semibold mr-auto">{{ typeName }}</h1>
      <UInput v-model="search" icon="i-lucide-search" placeholder="Search…" data-test="search" />
      <USelect
        v-if="type?.publishable || type?.softDeletable"
        v-model="status"
        :items="statusDef?.options ?? []"
        class="w-36"
        data-test="status-filter"
      />
      <template v-for="d in fieldDefs" :key="d.key">
        <LinkFilter v-if="d.kind === 'link' && d.field" :field="d.field" :model-value="filters[d.key] ?? ''" @update:model-value="setFilter(d.key, $event)" />
        <USelect
          v-else
          :model-value="filters[d.key] || ANY"
          :items="[{ label: `${d.label}: any`, value: ANY }, ...d.options]"
          class="w-40"
          :data-test="`filter-${d.key}`"
          @update:model-value="setFilter(d.key, String($event))"
        />
      </template>
      <UButton icon="i-lucide-plus" label="New" :to="`/types/${apiId}/new`" data-test="new" />
    </div>

    <div v-if="selected.length" class="flex items-center gap-2" data-test="bulk-bar">
      <span class="text-sm text-muted">{{ selected.length }} selected:</span>
      <template v-if="trashedView">
        <UButton label="Restore" color="neutral" variant="outline" :disabled="busy" data-test="bulk-restore" @click="runBulk('restore')" />
        <UButton label="Delete permanently" color="error" variant="outline" :disabled="busy" data-test="bulk-delete-permanently" @click="confirmingDelete = true" />
      </template>
      <template v-else>
        <UButton v-if="type?.publishable" label="Publish" :disabled="busy" data-test="bulk-publish" @click="runBulk('publish')" />
        <UButton label="Delete" color="error" variant="outline" :disabled="busy" data-test="bulk-delete" @click="confirmingDelete = true" />
      </template>
    </div>

    <UTable :data="items" :columns="tableColumns" :loading="loading" @select="(_e: Event, row: { original: AdminItem }) => open(row.original.id)">
      <template #select-header>
        <UCheckbox :model-value="allSelected" aria-label="Select all" data-test="select-all" @update:model-value="toggleAll" />
      </template>
      <template #select-cell="{ row }">
        <div @click.stop>
          <UCheckbox :model-value="isSelected(row.original.id)" aria-label="Select row" data-test="select-row" @update:model-value="toggle(row.original.id, $event)" />
        </div>
      </template>

      <template v-for="c in columns" :key="c.key" #[headerSlot(c)]>
        <button v-if="c.sortKey" type="button" class="flex items-center gap-1 font-semibold" :data-test="`sort-${c.key}`" :aria-sort="sortOf(c.sortKey)" @click="sort = nextSort(sort, c.sortKey!)">
          {{ c.label }} <UIcon :name="sortIcon(c.sortKey)" class="size-4" />
        </button>
        <span v-else>{{ c.label }}</span>
      </template>

      <template #[titleSlot]="{ row }">
        <RouterLink :to="`/types/${apiId}/items/${row.original.id}`" class="font-medium hover:underline" @click.stop>
          {{ row.original.title || '(untitled)' }}
        </RouterLink>
      </template>

      <template v-for="c in fieldColumns" :key="c.key" #[cellSlot(c)]="{ row }">
        <template v-for="f in [type?.fields.find((x) => x.key === c.key)]" :key="c.key">
          <template v-if="f?.type === 'media'">
            <img v-if="(row.original.data[c.key] as AdminMediaView | null)" :src="adminMediaSrc((row.original.data[c.key] as AdminMediaView).url)" :alt="(row.original.data[c.key] as AdminMediaView).altText ?? ''" class="h-8 w-8 rounded object-cover" />
          </template>
          <template v-else-if="f?.type === 'mediaList' || f?.type === 'repeater'">{{ ((row.original.data[c.key] as unknown[] | null) ?? []).length || '' }}</template>
          <template v-else-if="f?.type === 'link'">{{ linkTitle(row.original.data[c.key]) }}</template>
          <template v-else-if="f?.type === 'links'">{{ ((row.original.data[c.key] as LinkValue[] | null) ?? []).map(linkTitle).join(', ') }}</template>
          <template v-else-if="f?.type === 'tags'">{{ ((row.original.data[c.key] as string[] | null) ?? []).join(', ') }}</template>
          <template v-else-if="f?.type === 'boolean'">{{ row.original.data[c.key] == null ? '' : row.original.data[c.key] ? 'Yes' : 'No' }}</template>
          <template v-else-if="f?.type === 'select'">{{ (f.options?.labels as Record<string, string> | undefined)?.[String(row.original.data[c.key])] ?? row.original.data[c.key] ?? '' }}</template>
          <template v-else-if="f?.type === 'richText'">—</template>
          <template v-else>{{ row.original.data[c.key] ?? '' }}</template>
        </template>
      </template>

      <template #status-cell="{ row }">
        <div class="flex items-center gap-2">
          <UBadge v-if="row.original.trashed" label="Trashed" color="error" variant="subtle" />
          <UBadge v-else-if="statusBadge(row.original)" :label="statusBadge(row.original)!.label" :color="statusBadge(row.original)!.color" variant="subtle" />
          <UBadge v-if="row.original.hasPendingRevision" label="changes pending" color="warning" variant="subtle" />
        </div>
      </template>
      <template #updatedAt-cell="{ row }">{{ relativeTime(row.original.updatedAt) }}</template>
      <template #empty>{{ loading ? 'Loading…' : 'Nothing found' }}</template>
    </UTable>

    <div v-if="total > PAGE_SIZE" class="flex justify-center">
      <UPagination v-model:page="page" :items-per-page="PAGE_SIZE" :total="total" />
    </div>

    <UModal v-model:open="confirmingDelete" :title="deleteQuestion" :description="deleteDescription">
      <template #footer>
        <UButton label="Cancel" color="neutral" variant="outline" @click="confirmingDelete = false" />
        <UButton label="Delete" color="error" data-test="confirm" @click="confirmedDelete(trashedView ? 'deletePermanently' : 'delete')" />
      </template>
    </UModal>
  </div>
</template>
