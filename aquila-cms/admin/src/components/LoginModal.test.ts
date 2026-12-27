import { afterEach, expect, it, vi } from 'vitest'
import { h } from 'vue'
import UApp from '@nuxt/ui/components/App.vue'
import { flushPromises, mount } from '@vue/test-utils'
import ui from '@nuxt/ui/vue-plugin'
import { createPinia } from 'pinia'

vi.mock('../api/endpoints', () => ({ login: vi.fn() }))
import LoginModal from './LoginModal.vue'

// Menus, popovers and dialogs are drawn at the end of <body>, in the order they were opened, and the UI library reads
// that order: something later in the page counts as "inside" what was opened before it, and is painted over it.
// The login dialog opens over whatever is on the page when the session expires, so it has to be the last of them.
// When it was not, an open USelectMenu saw the focus go "outside" into the login dialog and took it back, the dialog
// took it back again, and the tab froze; and the media picker covered the login dialog.
function mountModal() {
  const w = mount({ render: () => h(UApp, () => h(LoginModal, { ref: 'modal' })) }, { attachTo: document.body, global: { plugins: [ui, createPinia()] } })
  return { w, modal: () => w.vm.$refs.modal as InstanceType<typeof LoginModal> }
}

/** Stands for a menu or picker opened after the app started: the library appends such a thing to <body>. */
function openSomethingElse(): HTMLElement {
  const layer = document.createElement('div')
  layer.id = 'opened-later'
  document.body.appendChild(layer)
  return layer
}

const comesAfter = (later: Element, earlier: Element) => !!(earlier.compareDocumentPosition(later) & Node.DOCUMENT_POSITION_FOLLOWING)

afterEach(() => {
  document.body.innerHTML = ''
})

it('opensAfterWhateverElseIsOpen', async () => {
  const { w, modal } = mountModal()
  await flushPromises()
  const menu = openSomethingElse()

  modal().open().catch(() => {})
  await flushPromises()

  const dialog = document.querySelector('[role="dialog"]')
  expect(dialog).not.toBeNull()
  expect(comesAfter(dialog!, menu)).toBe(true)
  w.unmount()
})

it('opensAfterWhatWasOpenedSinceTheLastLogin', async () => {
  const { w, modal } = mountModal()
  await flushPromises()
  const first = modal().open()
  await flushPromises()
  w.findComponent({ name: 'LoginForm' }).vm.$emit('success')
  await first
  await flushPromises()
  const menu = openSomethingElse()

  modal().open().catch(() => {})
  await flushPromises()

  expect(comesAfter(document.querySelector('[role="dialog"]')!, menu)).toBe(true)
  w.unmount()
})

it('severalRequestsWaitOnOneDialogAndCancelRejectsThem', async () => {
  const { w, modal } = mountModal()
  const a = modal().open()
  const b = modal().open()
  await flushPromises()
  expect(document.querySelectorAll('[role="dialog"]')).toHaveLength(1)

  w.findComponent({ name: 'Modal' }).vm.$emit('update:open', false)

  await expect(a).rejects.toThrow('Login cancelled')
  await expect(b).rejects.toThrow('Login cancelled')
  w.unmount()
})
