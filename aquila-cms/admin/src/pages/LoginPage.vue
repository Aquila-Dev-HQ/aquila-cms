<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import LoginForm from '../components/LoginForm.vue'
import { useSession } from '../stores/session'

// The login page. The router also sends everyone here when the CMS is switched off, and the page then says so.
const session = useSession()
const route = useRoute()
const router = useRouter()

// After a login: on to the page that was first asked for (the router put it in ?redirect), else to the home route.
function done() {
  const redirect = route.query.redirect
  // Only follow paths inside the app, never an absolute URL someone put in the link.
  router.push(typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : '/')
}
</script>

<template>
  <div class="min-h-screen flex items-center justify-center p-4">
    <UCard class="w-full max-w-sm">
      <template #header>
        <h1 class="text-lg font-semibold">{{ session.siteName || 'Aquila CMS' }}</h1>
      </template>
      <p v-if="session.disabled">The CMS is not enabled on this site.</p>
      <LoginForm v-else @success="done" />
    </UCard>
  </div>
</template>
