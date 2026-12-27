import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ui from '@nuxt/ui/vue-plugin'
import { createMemoryHistory, createRouter } from 'vue-router'
import { ApiError } from '../api/client'
import { useSession } from './session'
import LoginPage from '../pages/LoginPage.vue'

const fetchMock = vi.fn()

function json(status: number, body?: unknown): Response {
  return new Response(JSON.stringify(body ?? {}), { status, headers: { 'Content-Type': 'application/json' } })
}

beforeEach(() => {
  fetchMock.mockReset()
  vi.stubGlobal('fetch', fetchMock)
  setActivePinia(createPinia())
})

afterEach(() => {
  vi.unstubAllGlobals()
})

it('disabledWhenConfigIs404', async () => {
  fetchMock.mockResolvedValue(json(404, { detail: 'Not Found' }))
  const pinia = createPinia()
  setActivePinia(pinia)
  const session = useSession()
  await session.init()
  expect(session.disabled).toBe(true)

  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/login', component: LoginPage }] })
  const page = mount(LoginPage, { global: { plugins: [pinia, router, ui] } })
  expect(page.text()).toContain('The CMS is not enabled on this site.')
  expect(page.find('form').exists()).toBe(false)
})

it('loggedOutWhenMeIs401', async () => {
  fetchMock
    .mockResolvedValueOnce(json(200, { siteName: 'My site' }))
    .mockResolvedValueOnce(json(401, { detail: 'Unauthorized' }))
  const session = useSession()
  await session.init()
  expect(session.username).toBeNull()
  expect(session.siteName).toBe('My site')
  expect(session.disabled).toBe(false)
  // /me must not open the re-login modal: only one attempt each
  expect(fetchMock).toHaveBeenCalledTimes(2)
})

it('logoutClearsUsernameEvenWhenSessionExpired', async () => {
  fetchMock.mockResolvedValue(json(401, { detail: 'Unauthorized' }))
  const session = useSession()
  session.username = 'admin'
  await expect(session.logout()).rejects.toBeInstanceOf(ApiError)
  expect(session.username).toBeNull()
})

it('fetchesConfigOnceWhenItWasLoadedBeforeInit', async () => {
  fetchMock
    .mockResolvedValueOnce(json(200, { siteName: 'My site', plugins: ['/cms/admin/plugins/demo/plugin.js'] }))
    .mockResolvedValueOnce(json(200, { username: 'admin' }))
  const session = useSession()
  // main.ts loads the config first (it needs the bundle list); the router's guard calls init() afterwards.
  await session.loadConfig()
  expect(session.plugins).toEqual(['/cms/admin/plugins/demo/plugin.js'])
  await session.init()
  expect(session.username).toBe('admin')
  expect(fetchMock.mock.calls.map((c) => c[0])).toEqual(['/cms/api/admin/config', '/cms/api/admin/me'])
})
