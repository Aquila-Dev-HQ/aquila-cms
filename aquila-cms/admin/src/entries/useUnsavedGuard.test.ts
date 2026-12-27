import { afterEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, h, ref } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { RouterView, createMemoryHistory, createRouter } from 'vue-router'
import { useUnsavedGuard } from './useUnsavedGuard'

const dirty = ref(true)
const Editor = defineComponent({
  setup() {
    useUnsavedGuard(dirty)
    return () => h('div')
  },
})

async function setup() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/entries/:id', component: Editor },
      { path: '/media', component: { render: () => null } },
    ],
  })
  await router.push('/entries/1')
  const w = mount({ render: () => h(RouterView) }, { global: { plugins: [router] } })
  await router.isReady()
  return { router, w }
}

afterEach(() => vi.restoreAllMocks())

describe('useUnsavedGuard', () => {
  it('asksBeforeLeavingWhenDirty', async () => {
    dirty.value = true
    const { router, w } = await setup()
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
    await router.push('/media')
    expect(confirm).toHaveBeenCalledWith('Leave without saving?')
    expect(router.currentRoute.value.path).toBe('/entries/1')
    confirm.mockReturnValue(true)
    await router.push('/media')
    expect(router.currentRoute.value.path).toBe('/media')
    w.unmount()
  })

  it('asksBeforeSwitchingToAnotherEntryWhenDirty', async () => {
    dirty.value = true
    const { router, w } = await setup()
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false)
    await router.push('/entries/2')
    expect(confirm).toHaveBeenCalledWith('Leave without saving?')
    expect(router.currentRoute.value.path).toBe('/entries/1')
    confirm.mockReturnValue(true)
    await router.push('/entries/2')
    expect(router.currentRoute.value.path).toBe('/entries/2')
    w.unmount()
  })

  it('does not ask when clean', async () => {
    dirty.value = false
    const { router, w } = await setup()
    const confirm = vi.spyOn(window, 'confirm')
    await router.push('/media')
    expect(confirm).not.toHaveBeenCalled()
    expect(router.currentRoute.value.path).toBe('/media')
    w.unmount()
  })

  it('beforeUnloadOnlyWhenDirty', async () => {
    const { w } = await setup()
    dirty.value = true
    const e1 = new Event('beforeunload', { cancelable: true })
    window.dispatchEvent(e1)
    expect(e1.defaultPrevented).toBe(true)
    dirty.value = false
    const e2 = new Event('beforeunload', { cancelable: true })
    window.dispatchEvent(e2)
    expect(e2.defaultPrevented).toBe(false)
    w.unmount()
    await flushPromises()
  })
})
