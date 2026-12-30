import { defineStore } from 'pinia'
import * as endpoints from '../api/endpoints'
import { ApiError } from '../api/client'

// A Pinia store is like a Vue-side singleton service: shared reactive state plus the actions that change it.
export const useSession = defineStore('session', {
  state: () => ({
    /** The site's name from /config, for the headings. Empty until the config has arrived. */
    siteName: '',
    /** The modules' admin bundle files, from /config (see plugins.ts). */
    plugins: [] as string[],
    /** The logged-in user's name; null when nobody is logged in. */
    username: null as string | null,
    /** True when the server answered 404 for /config: the CMS is switched off on this site. */
    disabled: false,
    /** /config has been answered, also when the answer was "switched off". */
    configLoaded: false,
    /** init() has run, so `username` can be trusted. The router waits for this before its first navigation. */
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
    /** Logs in. A wrong username or password rejects with an ApiError of status 401 and changes nothing here. */
    async login(username: string, password: string) {
      this.username = (await endpoints.login(username, password)).username
    },
    /** Logs out on the server and forgets the user here, also when the request fails (the error is still thrown). */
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
