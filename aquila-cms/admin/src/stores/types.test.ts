import { beforeEach, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import * as endpoints from '../api/endpoints'
import type { TypeView } from '../api/types'
import { useTypes } from './types'

vi.mock('../api/endpoints')

const type = (apiId: string, plural: string): TypeView => ({
  apiId, name: apiId, plural, description: null, titleFieldKey: null, publishable: true, softDeletable: true,
  publicApi: true, defaultSort: null, fields: [], sections: [], records: {},
})

beforeEach(() => {
  vi.resetAllMocks()
  setActivePinia(createPinia())
})

it('byApiId finds a loaded type, and is undefined for an unknown one', async () => {
  vi.mocked(endpoints.listTypes).mockResolvedValue([type('post', 'Posts'), type('page', 'Pages')])
  const store = useTypes()
  await store.load()
  expect(store.byApiId('page')?.plural).toBe('Pages')
  expect(store.byApiId('nope')).toBeUndefined()
})

it('sorted orders the sidebar by plural, ignoring case', async () => {
  vi.mocked(endpoints.listTypes).mockResolvedValue([type('a', 'posts'), type('b', 'Authors'), type('c', 'Pages')])
  const store = useTypes()
  await store.load()
  expect(store.sorted.map((t) => t.plural)).toEqual(['Authors', 'Pages', 'posts'])
})
