<script setup lang="ts">
import { ref } from 'vue'
import LoginForm from './LoginForm.vue'

// Opens over the current page when a request gets a 401, so nothing on the page is lost.
// open() resolves after a successful login and rejects if the user closes the dialog.
const isOpen = ref(false)
let pending: { promise: Promise<void>; resolve: () => void; reject: (e: Error) => void } | null = null

function open(): Promise<void> {
  // Several requests can fail with 401 at once: they all wait on the same dialog.
  if (pending) return pending.promise
  let resolve!: () => void
  let reject!: (e: Error) => void
  const promise = new Promise<void>((res, rej) => {
    resolve = res
    reject = rej
  })
  pending = { promise, resolve, reject }
  isOpen.value = true
  return promise
}

// Closes the dialog and answers everyone waiting on open(): resolved after a login, rejected when it was given up.
function settle(ok: boolean) {
  const p = pending
  pending = null
  isOpen.value = false
  if (p) ok ? p.resolve() : p.reject(new Error('Login cancelled'))
}

// The dialog closing by itself (Escape, its X, a click outside) counts as giving up.
function onOpenChange(value: boolean) {
  if (!value) settle(false)
}

defineExpose({ open })
</script>

<template>
  <!--
    v-if, not only :open: the dialog is put into the page at the moment it opens, so it lands at the end of <body>,
    after any menu, popover or picker that is open. The UI library reads that order. A dialog that was in the page
    since the app started came before them: an open menu then saw the focus leave for the login dialog and took it
    back, this dialog took it back again, and the tab froze; and the media picker was drawn over it.
  -->
  <UModal
    v-if="isOpen"
    :open="isOpen"
    title="Session expired"
    description="Log in again to continue. Your changes are kept."
    @update:open="onOpenChange"
  >
    <template #body>
      <LoginForm @success="settle(true)" />
    </template>
  </UModal>
</template>
