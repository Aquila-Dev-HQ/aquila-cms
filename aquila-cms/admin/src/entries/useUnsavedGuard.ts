import { onBeforeUnmount, onMounted, type Ref } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'

/**
 * Warns before the user loses unsaved edits: on in-app navigation (sidebar, back button) with a confirm
 * dialog, and on closing or reloading the tab with the browser's own prompt. Does nothing while `dirty` is false.
 * The first uses Vue Router's guards: functions it calls before a route changes, which stop it by returning false.
 */
export function useUnsavedGuard(dirty: Ref<boolean>): void {
  const ask = () => {
    if (dirty.value && !window.confirm('Leave without saving?')) return false
  }
  onBeforeRouteLeave(ask)
  // .../items/1 -> .../items/2 reuses this component, so "leave" never fires; "update" covers that case.
  onBeforeRouteUpdate(ask)

  const beforeUnload = (e: BeforeUnloadEvent) => {
    if (!dirty.value) return
    e.preventDefault()
    // Some browsers only show their prompt when returnValue is set.
    e.returnValue = ''
  }
  onMounted(() => window.addEventListener('beforeunload', beforeUnload))
  onBeforeUnmount(() => window.removeEventListener('beforeunload', beforeUnload))
}
