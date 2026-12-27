import { afterEach, expect, it, vi } from 'vitest'
import { h } from 'vue'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import UApp from '@nuxt/ui/components/App.vue'
import ui from '@nuxt/ui/vue-plugin'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import type { AdminItem, FieldView, TypeView } from '../api/types'
import { fieldOverrides, registerFieldEditor } from '../fields/registry'
import TextField from '../fields/TextField.vue'
import EntryEditPage from './EntryEditPage.vue'

const f = (key: string, type = 'text', options: FieldView['options'] = null) =>
  ({ key, label: key, help: null, type, required: false, listed: false, searchable: false, filterable: false, options }) as FieldView

const type: TypeView = {
  apiId: 'post', name: 'Post', plural: 'Posts', description: null, titleFieldKey: 'title',
  publishable: false, softDeletable: true, publicApi: false, defaultSort: null,
  fields: [f('title'), f('links', 'repeater', { records: ['link'], mixed: false })],
  sections: [{ label: null, keys: ['title', 'links'] }],
  records: { link: { name: 'link', label: 'Link', fields: [f('label')] } },
}
const item = (trashed: boolean): AdminItem => ({
  id: 1, typeApiId: 'post', title: 'Hello', publication: null, hasPendingRevision: false, trashed,
  data: { title: 'Hello', links: ['a', 'b', 'c', 'd'].map((id) => ({ _type: 'link', _id: id, label: `Label ${id}` })) },
  createdAt: '2026-01-01T00:00:00Z', updatedAt: '2026-01-01T00:00:00Z',
})

let mounted: VueWrapper | undefined
afterEach(() => {
  mounted?.unmount()
  fieldOverrides.clear()
  vi.unstubAllGlobals()
})

/** Opens the page of an item, with the server answering; returns the bodies of what the page saves. */
async function open(shown: AdminItem) {
  const saved: unknown[] = []
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    if (init?.method === 'PUT') saved.push(JSON.parse(String(init.body)))
    const answer = String(url).includes('/items/') ? shown : type
    return new Response(JSON.stringify(answer), { headers: { 'Content-Type': 'application/json' } })
  }))
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/types/:apiId/items/:id', component: EntryEditPage }] })
  await router.push('/types/post/items/1')
  const w = mount({ render: () => h(UApp, () => h(RouterView)) }, { attachTo: document.body, global: { plugins: [router, ui] } })
  mounted = w
  await flushPromises()
  return { w, saved, open: () => w.findAll('[data-test="toggle"]').map((t) => t.attributes('aria-expanded')) }
}

it('shows all records of an item in the trash, where no card can be opened by hand', async () => {
  const { w, open: cards } = await open(item(true))
  expect(w.find('[inert]').exists()).toBe(true)
  expect(cards()).toEqual(['true', 'true', 'true', 'true'])
  expect(w.findAll('input').map((i) => i.element.value)).toContain('Label d')
})

it('starts with a long list collapsed for an item that can be edited', async () => {
  expect((await open(item(false))).open()).toEqual(['false', 'false', 'false', 'false'])
})

it('loads, draws and saves a field through the editor registered for it', async () => {
  registerFieldEditor('post', 'title', { component: TextField, empty: () => '', toRequest: (v) => `${v}!` })
  const { w, saved } = await open(item(false))
  await w.find('[data-test="save-draft"]').trigger('click')
  await flushPromises()
  expect(saved).toEqual([{ slug: null, data: { ...item(false).data, title: 'Hello!' } }])
})
