import { expect, it, vi } from 'vitest'

// Iconify grabs the global fetch when it is first imported, so the spy must exist before that import.
const fetchMock = vi.hoisted(() => {
  const spy = vi.fn(async () => new Response('{}'))
  vi.stubGlobal('fetch', spy)
  return spy
})

import { loadIcon } from '@iconify/vue'
import { disableIconifyApi } from './icons'

it('never fetches an icon that is not bundled', async () => {
  disableIconifyApi()
  void loadIcon('lucide:definitely-not-bundled-icon').catch(() => null)
  await new Promise((r) => setTimeout(r, 200))
  expect(fetchMock).not.toHaveBeenCalled()
})
