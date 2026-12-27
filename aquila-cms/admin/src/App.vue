<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { setUnauthorizedHandler } from './api/client'
import LoginModal from './components/LoginModal.vue'

// Any API call that gets a 401 opens the login modal over the current page, then retries itself.
const loginModal = ref<InstanceType<typeof LoginModal> | null>(null)
onMounted(() => setUnauthorizedHandler(() => loginModal.value!.open()))
</script>

<template>
  <UApp>
    <RouterView />
    <LoginModal ref="loginModal" />
  </UApp>
</template>
