import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ui from '@nuxt/ui/vue-plugin'
import App from './App.vue'
import { disableIconifyApi } from './icons'
import { installPluginInterface, loadPlugins } from './plugins'
import { router } from './router'
import { useSession } from './stores/session'
import './assets/main.css'

// The admin app's entry point: creates the app, opens the interface for the modules' bundles, loads them, and only
// then installs the router and mounts.
disableIconifyApi()
const app = createApp(App).use(createPinia()).use(ui)
installPluginInterface(app, router)

// The modules' bundles are loaded BEFORE the router is installed: installing it starts the first navigation, which
// must already know their routes, or a deep link to a module's screen would match nothing.
const session = useSession()
session
  .loadConfig()
  .then(() => loadPlugins(session.plugins))
  // Without the config there are no bundles; the app still starts, and the router asks for it again.
  .catch((e) => console.error(e))
  .finally(() => app.use(router).mount('#app'))
