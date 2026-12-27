<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ApiError } from '../api/client'
import { useSession } from '../stores/session'

// The username/password form shared by the login page and the re-login modal.
const emit = defineEmits<{ success: [] }>()
const session = useSession()
const state = reactive({ username: '', password: '' })
const error = ref('')
const busy = ref(false)

async function onSubmit() {
  error.value = ''
  busy.value = true
  try {
    await session.login(state.username, state.password)
    state.password = ''
    emit('success')
  } catch (e) {
    error.value = e instanceof ApiError && e.status === 401 ? 'Invalid username or password' : (e as Error).message
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <UForm :state="state" class="space-y-4" @submit="onSubmit">
    <UAlert v-if="error" color="error" variant="subtle" :title="error" />
    <UFormField label="Username" name="username">
      <UInput v-model="state.username" autocomplete="username" autofocus class="w-full" />
    </UFormField>
    <UFormField label="Password" name="password">
      <UInput v-model="state.password" type="password" autocomplete="current-password" class="w-full" />
    </UFormField>
    <UButton type="submit" label="Log in" :loading="busy" block />
  </UForm>
</template>
