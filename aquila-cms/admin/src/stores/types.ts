import { defineStore } from 'pinia'
import * as endpoints from '../api/endpoints'
import type { TypeView } from '../api/types'

// Like the old contentTypes store, but the types now come from the site's entities and are read-only.
export const useTypes = defineStore('types', {
  state: () => ({ items: [] as TypeView[] }),
  getters: {
    // The sidebar order: by plural name, case-insensitive.
    sorted: (state) => [...state.items].sort((a, b) => a.plural.localeCompare(b.plural, undefined, { sensitivity: 'base' })),
  },
  actions: {
    /** Fetches every content type from the server, replacing the ones held here. */
    async load() {
      this.items = await endpoints.listTypes()
    },
    /** The loaded type with this apiId; undefined when there is none, or while the types have not arrived. */
    byApiId(apiId: string): TypeView | undefined {
      return this.items.find((t) => t.apiId === apiId)
    },
  },
})
