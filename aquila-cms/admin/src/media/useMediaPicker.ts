import { reactive } from 'vue'
import type { AdminMediaView } from '../api/types'

// Shared state for the one MediaPicker modal mounted in AdminLayout. Any component calls
// pick() and awaits the answer: a promise that resolves when the user has chosen or cancelled.
export const pickerState = reactive({
  open: false,
  /** Whether the pick now open may answer more than one item. */
  multiple: false,
  /** Answers the pick() that is waiting; null when none is. */
  resolve: null as ((value: AdminMediaView[] | null) => void) | null,
})

/** Closes the picker and answers the pending pick() (null on cancel). */
export function settlePick(value: AdminMediaView[] | null): void {
  const resolve = pickerState.resolve
  pickerState.resolve = null
  pickerState.open = false
  resolve?.(value)
}

/** Gives a component `pick`, which opens the shared picker and resolves with the chosen media, or null on cancel. */
export function useMediaPicker() {
  function pick(opts: { multiple: boolean }): Promise<AdminMediaView[] | null> {
    settlePick(null) // a second pick cancels one still open
    return new Promise((resolve) => {
      pickerState.multiple = opts.multiple
      pickerState.resolve = resolve
      pickerState.open = true
    })
  }
  return { pick }
}
