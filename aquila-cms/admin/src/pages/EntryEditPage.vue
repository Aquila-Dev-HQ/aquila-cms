<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '../api/client'
import { createItem, deleteItem, discardItem, getItem, getType, publishItem, restoreItem, unpublishItem, updateItem } from '../api/endpoints'
import type { AdminItem, TypeView } from '../api/types'
import { availableActions, entryActions } from '../entries/entryActions'
import { useUnsavedGuard } from '../entries/useUnsavedGuard'
import EntryForm from '../fields/EntryForm.vue'
import { formFromItem, itemRequest, splitErrors } from '../fields/form'

// The edit page of one item, and of a new one (the route then has no id): the form, and a side panel with the slug,
// the status and the buttons that publish, unpublish, discard, trash, restore and delete.
const route = useRoute()
const router = useRouter()
const toast = useToast()

const entry = ref<AdminItem | null>(null)
const type = ref<TypeView | null>(null)
const form = ref<Record<string, unknown>>({})
const slug = ref('')
const loadError = ref('')
const busy = ref(false)
// The messages of the last refused save: about a field, about something inside a field's value, and about no field.
const fieldErrors = ref<Record<string, string>>({})
const nestedErrors = ref<Record<string, Record<string, string>>>({})
const generalErrors = ref<string[]>([])

// What the form looked like when it was last loaded or saved; "dirty" means it differs from that.
const baseline = ref('')
const snapshot = () => JSON.stringify([form.value, slug.value])
const dirty = computed(() => type.value !== null && snapshot() !== baseline.value)
useUnsavedGuard(dirty)

const fields = computed(() => type.value?.fields ?? [])
// Which buttons exist for this type and item; `actions` says whether the shown ones are enabled.
const shown = computed(() => (type.value ? availableActions(type.value, entry.value) : []))
const has = (name: ReturnType<typeof availableActions>[number]) => shown.value.includes(name)
const actions = computed(() =>
  entryActions({
    exists: entry.value !== null,
    status: entry.value?.publication?.status ?? null,
    hasUnpublishedChanges: entry.value?.hasPendingRevision ?? false,
    dirty: dirty.value,
  }),
)
const trashed = computed(() => entry.value?.trashed ?? false)
// A new publishable item is a draft too, so it shows the status before its first save.
const statusLabel = computed(() => (type.value?.publishable && !entry.value ? 'Draft' : actions.value.statusLabel))
const formatDate = (iso: string) => new Date(iso).toLocaleString()

// Shows an item, or an empty form for null: fills the form and the slug, takes that as the saved state, and drops
// the messages of an earlier save.
function fill(e: AdminItem | null) {
  entry.value = e
  form.value = formFromItem(fields.value, e ?? undefined, type.value?.apiId)
  slug.value = e?.publication?.slug ?? ''
  baseline.value = snapshot()
  fieldErrors.value = {}
  nestedErrors.value = {}
  generalErrors.value = []
}

// Fetches the type and, on the route of an existing item, the item. Runs again when the route's type or id changes.
async function load() {
  loadError.value = ''
  try {
    const apiId = String(route.params.apiId)
    type.value = await getType(apiId)
    fill(route.params.id !== undefined ? await getItem(apiId, Number(route.params.id)) : null)
  } catch (e) {
    loadError.value = e instanceof ApiError ? e.detail : 'Could not load the entry'
  }
}
watch(() => [route.params.id, route.params.apiId], load, { immediate: true })

// Reports a failed action in a toast. The messages of a 400 are also put beside the fields they are about.
function failed(e: unknown, fallback: string) {
  if (e instanceof ApiError && e.status === 400) {
    const split = splitErrors(fields.value, e)
    fieldErrors.value = split.byField
    nestedErrors.value = split.nested
    generalErrors.value = split.general
    toast.add({ title: e.detail || 'Some fields need attention', color: 'error' })
  } else {
    toast.add({ title: e instanceof ApiError ? e.detail : fallback, color: 'error' })
  }
}

// Runs one action with the busy flag; the form is never touched when it fails.
async function run(fn: () => Promise<void>, errorText: string) {
  busy.value = true
  try {
    await fn()
  } catch (e) {
    failed(e, errorText)
  } finally {
    busy.value = false
  }
}

// Save: updates the item in place, or creates it and goes on to its own edit page.
const saveDraft = () =>
  run(async () => {
    const body = itemRequest(fields.value, form.value, slug.value, type.value!.records, type.value!.apiId)
    if (entry.value) {
      fill(await updateItem(type.value!.apiId, entry.value.id, body))
      toast.add({ title: type.value!.publishable ? 'Draft saved' : 'Saved', color: 'success' })
    } else {
      const created = await createItem(type.value!.apiId, body)
      // Mark the form clean first, so leaving the "new" page for the saved entry isn't treated as losing edits.
      baseline.value = snapshot()
      toast.add({ title: type.value!.publishable ? 'Draft saved' : 'Saved', color: 'success' })
      await router.replace(`/types/${type.value!.apiId}/items/${created.id}`)
    }
  }, 'Could not save')

const publish = () =>
  run(async () => {
    fill(await publishItem(type.value!.apiId, entry.value!.id))
    toast.add({ title: 'Published', color: 'success' })
  }, 'Could not publish')

const unpublish = () =>
  run(async () => {
    fill(await unpublishItem(type.value!.apiId, entry.value!.id))
    toast.add({ title: 'Unpublished', color: 'success' })
  }, 'Could not unpublish')

const restore = () =>
  run(async () => {
    fill(await restoreItem(type.value!.apiId, entry.value!.id))
    toast.add({ title: 'Restored', color: 'success' })
  }, 'Could not restore')

// The actions that ask first. `confirming` names the one whose dialog is open; null closes the dialog.
type Confirm = 'discard' | 'trash' | 'delete' | 'deletePermanently'
const confirming = ref<Confirm | null>(null)
const confirmOpen = computed({ get: () => confirming.value !== null, set: (v) => { if (!v) confirming.value = null } })
const dialogs: Record<Confirm, { title: string; description: string; button: string }> = {
  discard: { title: 'Discard unpublished changes?', description: 'The draft is dropped and the live version is loaded again.', button: 'Discard' },
  trash: { title: 'Move this entry to the trash?', description: 'It is hidden from the public site and can be restored from the trash.', button: 'Move to trash' },
  delete: { title: 'Delete this entry?', description: 'The entry is removed for good.', button: 'Delete' },
  deletePermanently: { title: 'Delete this entry permanently?', description: 'The entry is removed for good.', button: 'Delete permanently' },
}

// The dialog's confirm button: closes it and runs the action it asked about.
async function confirmed() {
  const what = confirming.value
  confirming.value = null
  if (what === 'discard') {
    await run(async () => {
      fill(await discardItem(type.value!.apiId, entry.value!.id))
      toast.add({ title: 'Changes discarded', color: 'success' })
    }, 'Could not discard the changes')
  } else if (what) {
    // Without `permanent` the server moves a soft-deletable item to the trash (and deletes a plain one for good);
    // permanent is only accepted for an item that is already in the trash.
    await run(async () => {
      await deleteItem(type.value!.apiId, entry.value!.id, what === 'deletePermanently')
      baseline.value = snapshot()
      toast.add({ title: what === 'trash' ? 'Moved to the trash' : 'Entry deleted', color: 'success' })
      await router.replace(`/types/${type.value!.apiId}`)
    }, what === 'trash' ? 'Could not move the entry to the trash' : 'Could not delete the entry')
  }
}
</script>

<template>
  <UAlert v-if="loadError" color="error" variant="subtle" :title="loadError" data-test="load-error" />
  <div v-else-if="type" class="max-w-5xl space-y-4">
    <div class="flex flex-wrap items-center gap-3">
      <h1 class="text-xl font-semibold mr-auto">{{ entry?.title || (entry ? '(untitled)' : `New ${type.name}`) }}</h1>
      <UBadge v-if="trashed" label="In the trash" color="warning" variant="subtle" data-test="trashed-label" />
      <UBadge v-else-if="type.publishable" :label="statusLabel" color="neutral" variant="subtle" data-test="status-label" />
    </div>

    <UAlert v-if="generalErrors.length" color="error" variant="subtle" title="Could not save" data-test="general-errors">
      <template #description>
        <ul class="list-disc pl-4">
          <li v-for="m in generalErrors" :key="m">{{ m }}</li>
        </ul>
      </template>
    </UAlert>

    <div class="grid gap-6 md:grid-cols-[minmax(0,1fr)_16rem]">
      <div class="space-y-4">
        <!-- inert while a request is in flight (so nothing typed meanwhile is overwritten by the server's answer) and while trashed.
             In the trash the cards of a list can't be opened by hand, so they all start open. -->
        <EntryForm
          :inert="busy || trashed"
          v-model="form"
          :type-api-id="type.apiId"
          :expand-all="trashed"
          :fields="fields"
          :sections="type.sections"
          :records="type.records"
          :errors="fieldErrors"
          :nested="nestedErrors"
        />
        <UButton v-if="has('save')" label="Save" :loading="busy" :disabled="busy" data-test="save-draft" @click="saveDraft" />
      </div>

      <aside class="space-y-4" data-test="side-panel">
        <UFormField v-if="type.publishable" label="Slug" name="slug" :error="fieldErrors.slug">
          <UInput v-model="slug" :disabled="busy || trashed" class="w-full" data-test="slug" />
        </UFormField>

        <UAlert
          v-if="entry?.hasPendingRevision && !trashed"
          color="warning"
          variant="subtle"
          title="Changes pending"
          description="This item has edits that are not published yet."
          data-test="pending-banner"
        />

        <div class="flex flex-col items-start gap-2">
          <UTooltip v-if="has('publish')" :text="actions.publish.hint" :disabled="!actions.publish.hint">
            <span>
              <UButton label="Publish" color="success" :disabled="busy || !actions.publish.enabled" data-test="publish" @click="publish" />
            </span>
          </UTooltip>
          <UTooltip v-if="has('unpublish')" :text="actions.unpublish.hint" :disabled="!actions.unpublish.hint">
            <span>
              <UButton label="Unpublish" color="neutral" variant="outline" :disabled="busy || !actions.unpublish.enabled" data-test="unpublish" @click="unpublish" />
            </span>
          </UTooltip>
          <UButton v-if="has('discard')" label="Discard changes" color="neutral" variant="outline" :disabled="busy" data-test="discard" @click="confirming = 'discard'" />
          <UButton v-if="has('restore')" label="Restore" :disabled="busy" data-test="restore" @click="restore" />
          <UButton v-if="has('trash')" label="Move to trash" color="error" variant="outline" :disabled="busy" data-test="trash" @click="confirming = 'trash'" />
          <UButton v-if="has('delete')" label="Delete" color="error" variant="outline" :disabled="busy" data-test="delete" @click="confirming = 'delete'" />
          <UButton v-if="has('deletePermanently')" label="Delete permanently" color="error" variant="outline" :disabled="busy" data-test="delete-permanently" @click="confirming = 'deletePermanently'" />
        </div>

        <dl v-if="entry" class="text-sm text-muted space-y-1" data-test="dates">
          <div v-if="entry.publication?.publishedAt"><dt class="inline">Published: </dt><dd class="inline">{{ formatDate(entry.publication.publishedAt) }}</dd></div>
          <div><dt class="inline">Created: </dt><dd class="inline">{{ formatDate(entry.createdAt) }}</dd></div>
          <div><dt class="inline">Updated: </dt><dd class="inline">{{ formatDate(entry.updatedAt) }}</dd></div>
        </dl>
      </aside>
    </div>

    <UModal v-model:open="confirmOpen" :title="confirming ? dialogs[confirming].title : ''" :description="confirming ? dialogs[confirming].description : ''">
      <template #footer>
        <UButton label="Cancel" color="neutral" variant="outline" @click="confirming = null" />
        <UButton :label="confirming ? dialogs[confirming].button : ''" color="error" data-test="confirm" @click="confirmed" />
      </template>
    </UModal>
  </div>
</template>
