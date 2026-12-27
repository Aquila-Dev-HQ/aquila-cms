import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { h, type Component } from 'vue'
import UApp from '@nuxt/ui/components/App.vue'
import { flushPromises, mount } from '@vue/test-utils'
import ui from '@nuxt/ui/vue-plugin'
import type { FieldView, LinkValue } from '../api/types'

vi.mock('../api/endpoints', () => ({ linkOptions: vi.fn() }))
import { linkOptions } from '../api/endpoints'
import LinkField from './LinkField.vue'
import LinksField from './LinksField.vue'

const field = (over: Partial<FieldView> = {}) => ({ key: 'author', type: 'link', required: false, options: { target: 'authors' }, ...over }) as FieldView
const ada: LinkValue = { id: 1, title: 'Ada', slug: null }

function mountField(component: Component, props: Record<string, unknown>) {
  const w = mount({ render: () => h(UApp, () => h(component, { records: {}, form: {}, ...props })) }, { attachTo: document.body, global: { plugins: [ui] } })
  return { w, inner: () => w.findComponent(component) }
}

beforeEach(() => {
  vi.useFakeTimers()
  vi.mocked(linkOptions).mockResolvedValue([{ id: 1, title: 'Ada' }, { id: 2, title: '' }])
})
afterEach(() => {
  vi.useRealTimers()
  vi.clearAllMocks()
})

it('searchCallsLinkOptionsWithTargetAfterDebounce', async () => {
  const { w, inner } = mountField(LinkField, { field: field(), modelValue: null })
  const menu = inner().findComponent({ name: 'SelectMenu' })
  menu.vm.$emit('update:searchTerm', 'a')
  menu.vm.$emit('update:searchTerm', 'ad')
  vi.advanceTimersByTime(299)
  expect(linkOptions).not.toHaveBeenCalled()
  vi.advanceTimersByTime(1)
  await flushPromises()
  expect(linkOptions).toHaveBeenCalledTimes(1)
  expect(linkOptions).toHaveBeenCalledWith('authors', 'ad')
  w.unmount()
})

it('choosingAnOptionEmitsALinkValue', async () => {
  const { w, inner } = mountField(LinkField, { field: field(), modelValue: null })
  inner().findComponent({ name: 'SelectMenu' }).vm.$emit('update:modelValue', { label: 'Ada', value: 1 })
  expect(inner().emitted('update:modelValue')![0]).toEqual([{ id: 1, title: 'Ada', slug: null }])
  w.unmount()
})

it('blankTitlesShowAsUntitled', async () => {
  const { w, inner } = mountField(LinkField, { field: field(), modelValue: null })
  inner().findComponent({ name: 'SelectMenu' }).vm.$emit('update:open', true)
  await flushPromises()
  expect((inner().vm as unknown as { items: { label: string }[] }).items.map((i) => i.label)).toEqual(['Ada', '(untitled)'])
  w.unmount()
})

it('clearButtonEmitsNullUnlessRequired', async () => {
  const { w, inner } = mountField(LinkField, { field: field(), modelValue: ada })
  await inner().find('[aria-label="Clear selection"]').trigger('click')
  expect(inner().emitted('update:modelValue')![0]).toEqual([null])
  w.unmount()
  const req = mountField(LinkField, { field: field({ required: true }), modelValue: ada })
  expect(req.inner().find('[aria-label="Clear selection"]').exists()).toBe(false)
  req.w.unmount()
})

it('linksEmitsTheChosenList', async () => {
  const { w, inner } = mountField(LinksField, { field: field({ type: 'links' }), modelValue: [ada] })
  inner().findComponent({ name: 'SelectMenu' }).vm.$emit('update:modelValue', [{ label: 'Ada', value: 1 }, { label: 'Bo', value: 2 }])
  expect(inner().emitted('update:modelValue')![0]).toEqual([[ada, { id: 2, title: 'Bo', slug: null }]])
  w.unmount()
})
