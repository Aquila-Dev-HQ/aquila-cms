import { onBeforeUnmount, ref } from 'vue'
import { linkOptions } from '../api/endpoints'
import type { FieldView, LinkValue } from '../api/types'

/** The shape USelectMenu works with: a label to show and the item id as the value. */
export interface LinkItem {
  label: string
  value: number
}

/** A blank title still has to be pickable. */
export const linkLabel = (title: string | null | undefined) => title || '(untitled)'
/** A stored link as an item of the menu. */
export const toItem = (v: LinkValue): LinkItem => ({ label: linkLabel(v.title), value: v.id })
// The picker only knows the id and label; the slug is filled in by the server on the next load.
export const toLinkValue = (i: LinkItem): LinkValue => ({ id: i.value, title: i.label === '(untitled)' ? null : i.label, slug: null })

/** How long typing has to pause before a search is sent, in milliseconds. */
export const DEBOUNCE_MS = 300

/**
 * Server-side search for the link pickers: the options are the editable items of the field's target type, fetched
 * 300 ms after typing stops (the list page's search uses the same delay). So a typed word is one request, not one
 * per letter; only the latest answer is kept.
 */
export function useLinkSearch(field: () => FieldView) {
  const items = ref<LinkItem[]>([])
  const loading = ref(false)
  let timer: ReturnType<typeof setTimeout> | undefined
  let latest = 0

  async function load(q: string) {
    const mine = ++latest
    loading.value = true
    try {
      const found = await linkOptions(String(field().options?.target), q)
      if (mine === latest) items.value = found.map((o) => ({ label: linkLabel(o.title), value: o.id }))
    } catch {
      // A failed search leaves the previous options in place; the user can type again.
    } finally {
      if (mine === latest) loading.value = false
    }
  }

  // Called on every change of the menu's search text; starts the wait again.
  function search(q: string) {
    clearTimeout(timer)
    timer = setTimeout(() => load(q), DEBOUNCE_MS)
  }

  // Opening the menu shows the first options without waiting for a keystroke.
  function opened(open: boolean) {
    if (open && items.value.length === 0) load('')
  }

  onBeforeUnmount(() => clearTimeout(timer))
  return { items, loading, search, opened }
}
