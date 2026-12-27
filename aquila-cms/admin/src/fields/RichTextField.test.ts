import { expect, it } from 'vitest'
import { h, nextTick, ref } from 'vue'
import UApp from '@nuxt/ui/components/App.vue'
import { flushPromises, mount } from '@vue/test-utils'
import ui from '@nuxt/ui/vue-plugin'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { FieldView } from '../api/types'
import '../editor/jsdomLayout'
import RichTextField from './RichTextField.vue'
import { pickerState, settlePick } from '../media/useMediaPicker'

const field = { key: 'body', type: 'richText' } as unknown as FieldView

it('insertImageUsesPickerAndAltText', async () => {
  const w = mount({ render: () => h(UApp, () => h(RichTextField, { field, modelValue: '<p>Hi</p>', records: {}, form: {} })) }, {
    attachTo: document.body,
    global: { plugins: [ui, createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: { render: () => null } }] })] },
  })
  await flushPromises()
  await nextTick()
  await w.find('[data-test="insert-image"]').trigger('click')
  expect(pickerState.open).toBe(true)
  expect(pickerState.multiple).toBe(false)
  settlePick([{ id: 7, url: '/cms/media/7/a.png', altText: 'Alt text', width: 1, height: 1, mimeType: 'image/png', filename: 'a.png', sizeBytes: 1 }])
  await flushPromises()
  const emitted = w.findComponent(RichTextField).emitted('update:modelValue')!
  expect(emitted.at(-1)![0]).toContain('<img data-cms-media="7" src="/cms/media/7/a.png" alt="Alt text">')
  w.unmount()
})

it('doesNotEmitWhenContentIsSetFromModelValue', async () => {
  const value = ref('<p>Hi</p>')
  const w = mount({ render: () => h(UApp, () => h(RichTextField, { field, modelValue: value.value, records: {}, form: {} })) }, {
    attachTo: document.body,
    global: { plugins: [ui, createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: { render: () => null } }] })] },
  })
  await flushPromises()
  // Tiptap re-serialises <b> as <strong>, so the editor's HTML differs from this string and it calls setContent.
  value.value = '<p>a <b>bold</b> word</p>'
  await flushPromises()
  await nextTick()
  expect(w.findComponent(RichTextField).emitted('update:modelValue')).toBeUndefined()
  w.unmount()
})
