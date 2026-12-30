// What modules add to this app: screens, and editors for single fields. A module ships a separately built script (and
// stylesheet) in its jar; main.ts loads them before the router is installed, and each script registers what it brings on
// window.AquilaAdmin. ../plugin-api.d.ts describes that object for the modules.
import * as Vue from 'vue'
import type { App } from 'vue'
import type { Router } from 'vue-router'
// The components a bundle may use, each imported by path so the whole library is not pulled into the build.
import UAlert from '@nuxt/ui/components/Alert.vue'
import UBadge from '@nuxt/ui/components/Badge.vue'
import UButton from '@nuxt/ui/components/Button.vue'
import UCard from '@nuxt/ui/components/Card.vue'
import UDropdownMenu from '@nuxt/ui/components/DropdownMenu.vue'
import UFormField from '@nuxt/ui/components/FormField.vue'
import UIcon from '@nuxt/ui/components/Icon.vue'
import UInput from '@nuxt/ui/components/Input.vue'
import UModal from '@nuxt/ui/components/Modal.vue'
import USelect from '@nuxt/ui/components/Select.vue'
import UTable from '@nuxt/ui/components/Table.vue'
import type { AdminScreen } from '../plugin-api'
import { api } from './api/client'
import EntryForm from './fields/EntryForm.vue'
import { emptyRecord, newRecordId, recordSummary, recordToRequest } from './fields/records'
import { registerFieldEditor } from './fields/registry'
import RepeaterField from './fields/RepeaterField.vue'

export type { AdminScreen }

const offered = { UAlert, UBadge, UButton, UCard, UDropdownMenu, UFormField, UIcon, UInput, UModal, USelect, UTable }

/** The registered screens, in the order they arrived; the sidebar lists them. */
export const screens: AdminScreen[] = Vue.reactive<AdminScreen[]>([])

/** Whether some route already answers this path. As the router does, ignores case; ':id' matches any one segment. */
function isTaken(router: Router, path: string): boolean {
  const segments = (p: string) => p.toLowerCase().split('/').filter(Boolean)
  const wanted = segments(path)
  return router.getRoutes().some((route) => {
    const taken = segments(route.path)
    return taken.length === wanted.length && taken.every((s, i) => s.startsWith(':') || s === wanted[i])
  })
}

/**
 * Makes the offered components known to the app by name and puts the interface for the modules' bundles on
 * window.AquilaAdmin. Called once, before the bundles are loaded.
 */
export function installPluginInterface(app: App, router: Router): void {
  // A bundle's compiled template looks components up by name at runtime. The admin's own screens don't need this: the
  // Nuxt UI Vite plugin adds an import to each file for the components it uses, but it never sees a bundle's files.
  for (const [name, component] of Object.entries(offered)) {
    app.component(name, component as Vue.Component)
  }
  window.AquilaAdmin = {
    version: 2,
    vue: Vue,
    api,
    registerScreen(screen) {
      if (screen.path.startsWith('/') || isTaken(router, screen.path)) {
        console.error(
          `The admin screen "${screen.label}" was not added: its path "${screen.path}" is taken or starts with a slash`,
        )
        return
      }
      // The route first: if the router rejects the path it throws here, and no sidebar item is left behind.
      router.addRoute('admin', { path: screen.path, component: screen.component })
      // markRaw: Vue would otherwise make the component object itself reactive, which costs time and it warns about.
      screens.push({ ...screen, component: Vue.markRaw(screen.component) })
    },
    registerFieldEditor,
    components: { EntryForm, RepeaterField },
    records: { emptyRecord, recordToRequest, recordSummary, newRecordId },
  }
}

/** Adds the element to the page and waits until the browser has fetched it (and, for a script, run it). */
function loadElement(el: HTMLLinkElement | HTMLScriptElement): Promise<void> {
  return new Promise((resolve, reject) => {
    el.onload = () => resolve()
    el.onerror = () => reject()
    document.head.appendChild(el)
  })
}

/**
 * Loads each stylesheet and script in turn. One that fails is logged and skipped. A script that throws while running
 * still counts as loaded; the browser logs that error itself.
 */
export async function loadPlugins(urls: string[]): Promise<void> {
  for (const url of urls) {
    let el: HTMLLinkElement | HTMLScriptElement
    if (url.endsWith('.css')) {
      el = Object.assign(document.createElement('link'), { rel: 'stylesheet', href: url })
    } else {
      el = Object.assign(document.createElement('script'), { src: url })
    }
    try {
      await loadElement(el)
    } catch {
      console.error(`Could not load the admin plugin file ${url}`)
    }
  }
}
