import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { effectScope, nextTick, ref } from 'vue'
import { configureCms, useEntries, useEntry } from '../src/index'

interface Call {
  url: string
  signal: AbortSignal | undefined
  resolve(body: unknown): void
  reject(status: number): void
}

function deferredFetch(ignoreAbort = false) {
  const calls: Call[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn((url: string, init?: RequestInit) =>
      new Promise<Response>((res, rej) => {
        const signal = init?.signal ?? undefined
        if (!ignoreAbort) signal?.addEventListener('abort', () => rej(new DOMException('aborted', 'AbortError')))
        calls.push({
          url,
          signal,
          resolve: (body) =>
            res(new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })),
          reject: (status) =>
            res(new Response(JSON.stringify({ detail: 'nope' }), { status, headers: { 'Content-Type': 'application/json' } })),
        })
      }),
    ),
  )
  return calls
}

const flushPromises = () => new Promise((r) => setTimeout(r))
const entry = (slug: string) => ({ id: 1, slug, publishedAt: '', updatedAt: '', data: {} })
const list = (...slugs: string[]) => ({ items: slugs.map(entry), total: slugs.length })

let calls: Call[]
let scope: ReturnType<typeof effectScope>
const inScope = <R>(fn: () => R): R => scope.run(fn) as R

beforeEach(() => {
  configureCms({ baseUrl: '/cms/api' })
  calls = deferredFetch()
  scope = effectScope()
})
afterEach(() => {
  scope.stop()
  vi.unstubAllGlobals()
})

describe('useEntries', () => {
  it('fetchesImmediately', async () => {
    const r = inScope(() => useEntries('blog-post', { limit: 10 }))
    expect(calls.map((c) => c.url)).toEqual(['/cms/api/content/blog-post?limit=10'])
    expect(r.loading.value).toBe(true)
    calls[0].resolve(list('a', 'b'))
    await flushPromises()
    expect(r.data.value?.map((e) => e.slug)).toEqual(['a', 'b'])
    expect(r.total.value).toBe(2)
    expect(r.loading.value).toBe(false)
    expect(r.error.value).toBeNull()
  })

  it('refetchesWhenRefChanges', async () => {
    const page = ref(1)
    inScope(() => useEntries('blog-post', () => ({ limit: 10, offset: (page.value - 1) * 10 })))
    page.value = 2
    await nextTick()
    expect(calls).toHaveLength(2)
    expect(calls[1].url).toContain('offset=10')
  })

  it('noRefetchForEqualObject', async () => {
    const tick = ref(0)
    inScope(() => useEntries('blog-post', () => (tick.value >= 0 ? { limit: 10 } : undefined)))
    tick.value++
    await nextTick()
    expect(calls).toHaveLength(1)
  })

  it('keepsDataWhileLoading', async () => {
    const page = ref(1)
    const r = inScope(() => useEntries('blog-post', () => ({ offset: page.value })))
    calls[0].resolve(list('one'))
    await flushPromises()
    page.value = 2
    await nextTick()
    expect(r.loading.value).toBe(true)
    expect(r.data.value?.map((e) => e.slug)).toEqual(['one'])
  })

  it('latestRequestWins', async () => {
    // Calls ignore the abort signal, so the stale response really arrives and the guard must drop it.
    calls = deferredFetch(true)
    const page = ref(1)
    const r = inScope(() => useEntries('blog-post', () => ({ offset: page.value })))
    page.value = 2
    await nextTick()
    expect(calls).toHaveLength(2)
    expect(calls[0].signal?.aborted).toBe(true)
    calls[1].resolve(list('second'))
    await flushPromises()
    calls[0].resolve(list('first'))
    await flushPromises()
    expect(r.data.value?.map((e) => e.slug)).toEqual(['second'])
    expect(r.loading.value).toBe(false)
  })

  it('errorClearsData', async () => {
    const page = ref(1)
    const r = inScope(() => useEntries('blog-post', () => ({ offset: page.value })))
    calls[0].resolve(list('a'))
    await flushPromises()
    page.value = 2
    await nextTick()
    calls[1].reject(404)
    await flushPromises()
    expect(r.data.value).toBeNull()
    expect(r.total.value).toBeNull()
    expect(r.error.value?.status).toBe(404)
    expect(r.loading.value).toBe(false)
  })

  it('refreshRefetches', async () => {
    const r = inScope(() => useEntries('blog-post'))
    calls[0].resolve(list('a'))
    await flushPromises()
    const done = r.refresh()
    expect(calls).toHaveLength(2)
    expect(calls[1].url).toBe(calls[0].url)
    calls[1].resolve(list('b'))
    await done
    expect(r.data.value?.map((e) => e.slug)).toEqual(['b'])
  })

  it('usesConfiguredBase', () => {
    configureCms({ baseUrl: '/x' })
    inScope(() => useEntries('blog-post'))
    expect(calls[0].url).toBe('/x/content/blog-post')
  })
})

describe('useEntry', () => {
  it('useEntryNotFound', async () => {
    const r = inScope(() => useEntry('blog-post', 'missing'))
    calls[0].reject(404)
    await flushPromises()
    expect(r.data.value).toBeNull()
    expect(r.error.value?.status).toBe(404)
  })

  it('useEntrySlugChangeToMissing', async () => {
    const slug = ref('a')
    const r = inScope(() => useEntry('blog-post', slug))
    calls[0].resolve(entry('a'))
    await flushPromises()
    expect(r.data.value?.slug).toBe('a')
    slug.value = 'b'
    await nextTick()
    calls[1].reject(404)
    await flushPromises()
    expect(r.data.value).toBeNull()
    expect(r.error.value?.status).toBe(404)
  })

  it('blankSlugMakesNoRequest', async () => {
    const slug = ref<string | null | undefined>(undefined)
    const r = inScope(() => useEntry('blog-post', slug))
    for (const blank of [undefined, null, '']) {
      slug.value = blank
      await nextTick()
      expect(calls).toHaveLength(0)
      expect(r.data.value).toBeNull()
      expect(r.loading.value).toBe(false)
      expect(r.error.value).toBeNull()
    }
    slug.value = 'a'
    await nextTick()
    expect(calls).toHaveLength(1)
    expect(calls[0].url).toBe('/cms/api/content/blog-post/a')
  })

  it('blankSlugAfterPostClearsIt', async () => {
    const slug = ref<string | null>('a')
    const r = inScope(() => useEntry('blog-post', slug))
    calls[0].resolve(entry('a'))
    await flushPromises()
    slug.value = null
    await nextTick()
    expect(r.data.value).toBeNull()
  })

  it('abortsOnDispose', async () => {
    const spy = vi.fn()
    process.on('unhandledRejection', spy)
    try {
      const r = inScope(() => useEntry('blog-post', 'a'))
      scope.stop()
      expect(calls[0].signal?.aborted).toBe(true)
      calls[0].resolve(entry('a'))
      await flushPromises()
      expect(r.data.value).toBeNull()
      expect(spy).not.toHaveBeenCalled()
    } finally {
      process.off('unhandledRejection', spy)
    }
  })

  it('lateSuccessAfterDisposeWritesNothing', async () => {
    calls = deferredFetch(true)
    const r = inScope(() => useEntry('blog-post', 'a'))
    scope.stop()
    calls[0].resolve(entry('a'))
    await flushPromises()
    expect(r.data.value).toBeNull()
    expect(r.error.value).toBeNull()
  })
})
