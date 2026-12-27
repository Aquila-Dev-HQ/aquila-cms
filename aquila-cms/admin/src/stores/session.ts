import { defineStore } from 'pinia'
import * as endpoints from '../api/endpoints'
import { ApiError } from '../api/client'

// A Pinia store is like a Vue-side singleton service: shared reactive state plus the actions that change it.
export const useSession = defineStore('session', {
  state: () => ({
    siteName: '',
    /** The modules' admin bundle files, from /config (see plugins.ts). */
    plugins: [] as string[],
    username: null as string | null,
    /** True when the server answered 404 for /config: the CMS is switched off on this site. */
    disabled: false,
    configLoaded: false,
    initialised: false,
  }),
  actions: {
    /** Fetches /config, which is public, unless it is here already. main.ts needs it before the router exists. */
    async loadConfig() {
      if (this.configLoaded) return
      try {
        const config = await endpoints.getConfig()
        this.siteName = config.siteName
        this.plugins = config.plugins
      } catch (e) {
        if (!(e instanceof ApiError && e.status === 404)) throw e
        this.disabled = true
      }
      this.configLoaded = true
    },
    /** Asks the server who we are. Called once, before the first navigation. */
    async init() {
      await this.loadConfig()
      if (this.disabled) {
        this.initialised = true
        return
      }
      try {
        this.username = (await endpoints.getMe()).username
      } catch (e) {
        if (!(e instanceof ApiError && e.status === 401)) throw e
        this.username = null
      }
      this.initialised = true
    },
    async login(username: string, password: string) {
      this.username = (await endpoints.login(username, password)).username
    },
    async logout() {
      // An expired session answers 401; we are logged out either way.
      try {
        await endpoints.logout()
      } finally {
        this.username = null
      }
    },
  },
})
