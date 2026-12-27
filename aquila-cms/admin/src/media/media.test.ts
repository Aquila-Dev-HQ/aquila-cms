import { beforeEach, describe, expect, it, vi } from 'vitest'
import { h } from 'vue'
import UApp from '@nuxt/ui/components/App.vue'
import { flushPromises, mount } from '@vue/test-utils'
import ui from '@nuxt/ui/vue-plugin'
import { createMemoryHistory, createRouter } from 'vue-router'
import { ApiError } from '../api/client'
import type { AdminMediaView } from '../api/types'
import * as endpoints from '../api/endpoints'
import MediaDetail from './MediaDetail.vue'
import MediaUpload from './MediaUpload.vue'
import { pickerState, settlePick, useMediaPicker } from './useMediaPicker'

vi.mock('../api/endpoints')

const media = (id: number): AdminMediaView => ({
  id, url: `/m/${id}.png`, altText: null, width: 1, height: 1, mimeType: 'image/png', filename: `f${id}.png`, sizeBytes: 10,
})
const plugins = () => [ui, createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: { render: () => null } }] })]

// UTooltip needs the TooltipProvider that UApp supplies in the real app.
const mountDetail = () => mount({ render: () => h(UApp, () => h(MediaDetail, { media: media(1) })) }, { global: { plugins: plugins() } })

beforeEach(() => vi.resetAllMocks())

it('deleteDisabledWhileUsed', async () => {
  vi.mocked(endpoints.mediaUsage).mockResolvedValue([{ typeApiId: 'post', itemId: 3, title: 'Hello', via: 'field' }])
  const w = mountDetail()
  await flushPromises()
  expect(w.find('[data-test="delete"]').attributes('disabled')).toBeDefined()
  expect(w.text()).toContain('Hello')
})

it('usageLinksToTheItemWhenTheTypeIsManaged', async () => {
  vi.mocked(endpoints.mediaUsage).mockResolvedValue([{ typeApiId: 'test-post', itemId: 5, title: 'Hello', via: 'field' }])
  const w = mountDetail()
  await flushPromises()
  expect(w.find('a[href="/types/test-post/items/5"]').text()).toBe('Hello')
})

it('usageIsPlainTextWhenTheTypeIsNotManaged', async () => {
  vi.mocked(endpoints.mediaUsage).mockResolvedValue([{ typeApiId: null, itemId: 5, title: 'Legacy', via: 'rich text' }])
  const w = mountDetail()
  await flushPromises()
  expect(w.find('li a').exists()).toBe(false)
  expect(w.find('li').text()).toBe('Legacy (rich text)')
})

it('delete is enabled when unused', async () => {
  vi.mocked(endpoints.mediaUsage).mockResolvedValue([])
  const w = mountDetail()
  await flushPromises()
  expect(w.find('[data-test="delete"]').attributes('disabled')).toBeUndefined()
})

it('deleteAsksForConfirmation', async () => {
  vi.mocked(endpoints.mediaUsage).mockResolvedValue([])
  vi.mocked(endpoints.deleteMedia).mockResolvedValue(undefined)
  const w = mountDetail()
  await flushPromises()
  await w.find('[data-test="delete"]').trigger('click')
  await flushPromises()
  expect(endpoints.deleteMedia).not.toHaveBeenCalled()
  const confirm = document.body.querySelector('[data-test="confirm-delete"]') as HTMLElement
  expect(confirm).not.toBeNull()
  confirm.click()
  await flushPromises()
  expect(endpoints.deleteMedia).toHaveBeenCalledWith(1)
})

it('showsMediaFromOwnOriginOnly', async () => {
  vi.mocked(endpoints.mediaUsage).mockResolvedValue([])
  const w = mount({ render: () => h(UApp, () => h(MediaDetail, { media: { ...media(1), url: 'https://cdn.example/cms/media/1/f.png' } })) }, { global: { plugins: plugins() } })
  await flushPromises()
  expect(w.find('img').attributes('src')).toBe('/cms/media/1/f.png')
})

it('uploadShowsPerFileError', async () => {
  vi.mocked(endpoints.uploadMedia).mockImplementation(async (file: File) => {
    if (file.name === 'big.png') throw new ApiError(413, 'Payload Too Large')
    return media(1)
  })
  const w = mount(MediaUpload, { global: { plugins: plugins() } })
  w.findComponent({ name: 'FileUpload' }).vm.$emit('update:modelValue', [new File(['a'], 'ok.png'), new File(['b'], 'big.png')])
  await flushPromises()
  const rows = w.findAll('[data-test="upload-row"]')
  expect(rows).toHaveLength(2)
  expect(rows[0]!.text()).toContain('Uploaded')
  expect(rows[1]!.text()).toContain('File is too large')
  expect(w.emitted('uploaded')).toHaveLength(1)
})

describe('useMediaPicker', () => {
  it('resolves with the selection, or null on cancel', async () => {
    const { pick } = useMediaPicker()
    const p = pick({ multiple: true })
    expect(pickerState.open).toBe(true)
    settlePick([media(2)])
    expect(await p).toEqual([media(2)])
    const q = pick({ multiple: false })
    settlePick(null)
    expect(await q).toBeNull()
    expect(pickerState.open).toBe(false)
  })
})
