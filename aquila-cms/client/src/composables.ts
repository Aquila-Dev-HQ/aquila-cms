import {
  computed,
  getCurrentScope,
  onScopeDispose,
  ref,
  shallowRef,
  toValue,
  watch,
  type MaybeRefOrGetter,
  type Ref,
} from 'vue'
import { defaultClient } from './client.js'
import { CmsError } from './errors.js'
import { stableKey } from './stableKey.js'
import type { EntryData, EntryList, EntryQuery, PublicEntry } from './types.js'

// Whether the error is the one fetch rejects with when its request was aborted.
function isAbort(e: unknown): boolean {
  return e instanceof Error && e.name === 'AbortError'
}

/**
 * The shared fetch-state machine. `key` is the request's identity (null = make no request);
 * a request runs whenever the key string changes. Starting a request aborts the previous one,
 * and only the latest request may write state.
 */
function useLatest<R>(key: () => string | null, run: (signal: AbortSignal) => Promise<R>) {
  const result = shallowRef<R | null>(null)
  const loading = ref(false)
  const error = shallowRef<CmsError | null>(null)
  let controller: AbortController | null = null

  async function fetchNow(): Promise<void> {
    controller?.abort()
    if (key() === null) {
      controller = null
      result.value = null
      error.value = null
      loading.value = false
      return
    }
    const mine = new AbortController()
    controller = mine
    loading.value = true
    try {
      const r = await run(mine.signal)
      if (controller !== mine) return
      result.value = r
      error.value = null
    } catch (e) {
      if (controller !== mine || isAbort(e)) return
      result.value = null
      error.value = e instanceof CmsError ? e : new CmsError(0, e instanceof Error && e.message ? e.message : 'Request failed')
    }
    loading.value = false
  }

  const keyString = computed(key)
  watch(keyString, () => void fetchNow(), { immediate: true })
  if (getCurrentScope()) {
    onScopeDispose(() => {
      controller?.abort()
      // No request is current any more, so a late result cannot write state.
      controller = null
    })
  }

  return { result, loading, error, refresh: fetchNow }
}

/**
 * A reactive list of a type's published entries, from the default client. Fetches at once, and again whenever `apiId`
 * or `query` changes in value (a new object with the same content does not count). `data` and `total` are null until
 * the first answer and after a failed request, which sets `error`; `refresh` asks again with the same arguments.
 */
export function useEntries<T = EntryData>(
  apiId: MaybeRefOrGetter<string>,
  query?: MaybeRefOrGetter<EntryQuery | undefined>,
): {
  data: Ref<PublicEntry<T>[] | null>
  total: Ref<number | null>
  loading: Ref<boolean>
  error: Ref<CmsError | null>
  refresh(): Promise<void>
} {
  const { result, loading, error, refresh } = useLatest<EntryList<T>>(
    () => stableKey([toValue(apiId), toValue(query)]),
    (signal) => defaultClient().listEntries<T>(toValue(apiId), toValue(query), { signal }),
  )
  return {
    data: computed(() => result.value?.items ?? null),
    total: computed(() => result.value?.total ?? null),
    loading,
    error,
    refresh,
  }
}

/**
 * A reactive single entry, from the default client. Fetches at once, and again whenever `apiId` or `slug` changes.
 * While `slug` is empty (a route parameter that is not there yet, say) no request is made and `data` is null. A
 * failed request, a 404 included, sets `error` and leaves `data` null.
 */
export function useEntry<T = EntryData>(
  apiId: MaybeRefOrGetter<string>,
  slug: MaybeRefOrGetter<string | null | undefined>,
): {
  data: Ref<PublicEntry<T> | null>
  loading: Ref<boolean>
  error: Ref<CmsError | null>
  refresh(): Promise<void>
} {
  const { result, loading, error, refresh } = useLatest<PublicEntry<T>>(
    () => (toValue(slug) ? stableKey([toValue(apiId), toValue(slug)]) : null),
    (signal) => defaultClient().getEntry<T>(toValue(apiId), toValue(slug) as string, { signal }),
  )
  return { data: result, loading, error, refresh }
}
