<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import type { NavigationMenuItem } from '@nuxt/ui'
import MediaPicker from '../media/MediaPicker.vue'
import { screens } from '../plugins'
import { useTypes } from '../stores/types'
import { useSession } from '../stores/session'

// The frame around every page behind the login: the sidebar (the content types, Media, and the modules' screens), the
// top bar with the user menu, and the current page in the body.
const session = useSession()
const types = useTypes()
const router = useRouter()

onMounted(() => types.load())

const navItems = computed<NavigationMenuItem[]>(() => [
  { label: 'Content', type: 'label' },
  ...types.sorted.map((t) => ({ label: t.plural, icon: 'i-lucide-file-text', to: `/types/${t.apiId}` })),
  { label: 'Media', icon: 'i-lucide-image', to: '/media' },
  // Screens from modules' bundles.
  ...screens.map((s) => ({ label: s.label, icon: s.icon, to: '/' + s.path })),
])

const userMenu = computed(() => [
  [{ label: session.username ?? '', type: 'label' as const }],
  [{ label: 'Log out', icon: 'i-lucide-log-out', onSelect: logOut }],
])

// The user menu's "Log out".
async function logOut() {
  try {
    await session.logout()
  } catch {
    // the session had already expired; the login page is the right place either way
  }
  await router.push('/login')
}
</script>

<template>
  <!-- UDashboardSidebar is collapsible on wide screens and turns into a slide-in menu on small ones. -->
  <UDashboardGroup>
    <UDashboardSidebar collapsible resizable>
      <template #header="{ collapsed }">
        <span v-if="!collapsed" class="font-semibold truncate">{{ session.siteName || 'Aquila CMS' }}</span>
      </template>
      <template #default="{ collapsed }">
        <UNavigationMenu :items="navItems" :collapsed="collapsed" orientation="vertical" />
      </template>
    </UDashboardSidebar>

    <UDashboardPanel>
      <template #header>
        <UDashboardNavbar :title="session.siteName || 'Aquila CMS'">
          <template #leading>
            <UDashboardSidebarCollapse class="hidden lg:flex" />
            <UDashboardSidebarToggle class="lg:hidden" />
          </template>
          <template #right>
            <UDropdownMenu :items="userMenu">
              <UButton color="neutral" variant="ghost" icon="i-lucide-user" :label="session.username ?? ''" />
            </UDropdownMenu>
          </template>
        </UDashboardNavbar>
      </template>
      <template #body>
        <RouterView />
      </template>
    </UDashboardPanel>
    <!-- The one shared media picker; fields open it through useMediaPicker(). -->
    <MediaPicker />
  </UDashboardGroup>
</template>
