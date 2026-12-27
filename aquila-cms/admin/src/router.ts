import { defineComponent, h } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from './layouts/AdminLayout.vue'
import EntryEditPage from './pages/EntryEditPage.vue'
import EntryListPage from './pages/EntryListPage.vue'
import MediaPage from './pages/MediaPage.vue'
import LoginPage from './pages/LoginPage.vue'
import { useTypes } from './stores/types'
import { useSession } from './stores/session'

// The home route needs a component but never shows it: its beforeEnter always sends the user on to another page.
const Placeholder = defineComponent({ render: () => h('div') })

// The history base matches the Vite base: the CMS serves this app under /cms/admin/.
export const router = createRouter({
  history: createWebHistory('/cms/admin/'),
  routes: [
    { path: '/login', component: LoginPage },
    {
      path: '/',
      // Named so that a module's screens can be added under this layout (see plugins.ts).
      name: 'admin',
      component: AdminLayout,
      children: [
        {
          path: '',
          // vue-router warns when a named route has an unnamed child on an empty path.
          name: 'admin-home',
          component: Placeholder,
          // Land on the first type in sidebar order, or on the media library when the site has no types.
          beforeEnter: async () => {
            const types = useTypes()
            await types.load()
            const first = types.sorted[0]
            return first ? `/types/${first.apiId}` : '/media'
          },
        },
        { path: 'types/:apiId', component: EntryListPage },
        { path: 'types/:apiId/new', component: EntryEditPage },
        { path: 'types/:apiId/items/:id', component: EntryEditPage },
        { path: 'media', component: MediaPage },
      ],
    },
  ],
})

// A navigation guard: Vue Router runs it before every navigation. Returning true lets the navigation go on, and
// returning a path sends the user there instead.
router.beforeEach(async (to) => {
  const session = useSession()
  if (!session.initialised) await session.init()
  // CMS disabled: the login page is the one that explains it.
  if (session.disabled) return to.path === '/login' ? true : { path: '/login' }
  if (to.path === '/login') return session.username ? '/' : true
  if (!session.username) return { path: '/login', query: { redirect: to.fullPath } }
  return true
})
