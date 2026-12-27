import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { ApiError, api, setUnauthorizedHandler } from './client'

const fetchMock = vi.fn()

function json(status: number, body?: unknown): Response {
  if (status === 204) return new Response(null, { status })
  return new Response(JSON.stringify(body ?? {}), { status, headers: { 'Content-Type': 'application/json' } })
}

beforeEach(() => {
  fetchMock.mockReset()
  vi.stubGlobal('fetch', fetchMock)
  document.cookie = 'CMS-XSRF-TOKEN=abc'
  setUnauthorizedHandler(async () => {})
})

afterEach(() => {
  vi.unstubAllGlobals()
})

function headersOf(call: number): Headers {
  return new Headers((fetchMock.mock.calls[call]![1] as RequestInit).headers)
}

it('sendsCsrfHeaderOnPost', async () => {
  fetchMock.mockImplementation(async () => json(200, {}))
  await api('POST', '/entries/1/publish')
  await api('GET', '/entries/1')
  expect(headersOf(0).get('X-CMS-XSRF-TOKEN')).toBe('abc')
  expect(headersOf(1).get('X-CMS-XSRF-TOKEN')).toBeNull()
  expect(fetchMock.mock.calls[0]![0]).toBe('/cms/api/admin/entries/1/publish')
  expect((fetchMock.mock.calls[0]![1] as RequestInit).credentials).toBe('same-origin')
})

it('throwsApiErrorWithFieldErrors', async () => {
  fetchMock.mockResolvedValue(json(400, { detail: 'Validation failed', errors: { title: 'required' } }))
  const err = (await api('POST', '/types/post/entries', { data: {} }).catch((e) => e)) as ApiError
  expect(err).toBeInstanceOf(ApiError)
  expect(err.status).toBe(400)
  expect(err.detail).toBe('Validation failed')
  expect(err.errors.title).toBe('required')
})

it('retriesAfterReLogin', async () => {
  const handler = vi.fn(async () => {})
  setUnauthorizedHandler(handler)
  fetchMock.mockResolvedValueOnce(json(401, { detail: 'Unauthorized' })).mockResolvedValueOnce(json(200, { id: 7 }))
  const body = { slug: 'a', data: { title: 'A long entry' } }
  const result = await api('PUT', '/entries/7', body)
  expect(result).toEqual({ id: 7 })
  expect(handler).toHaveBeenCalledTimes(1)
  expect(fetchMock).toHaveBeenCalledTimes(2)
  const sent = fetchMock.mock.calls.map((c) => (c[1] as RequestInit).body)
  expect(sent[0]).toBe(JSON.stringify(body))
  expect(sent[1]).toBe(sent[0])
})

it('failsWhenReLoginCancelled', async () => {
  setUnauthorizedHandler(async () => {
    throw new Error('cancelled')
  })
  fetchMock.mockResolvedValue(json(401, { detail: 'Unauthorized' }))
  const err = (await api('PUT', '/entries/7', { slug: 'a' }).catch((e) => e)) as ApiError
  expect(err).toBeInstanceOf(ApiError)
  expect(err.status).toBe(401)
  expect(fetchMock).toHaveBeenCalledTimes(1)
})

it('refreshesCsrfOn403Once', async () => {
  fetchMock
    .mockResolvedValueOnce(json(403, { detail: 'Access denied' }))
    .mockResolvedValueOnce(json(200, { siteName: 'x' }))
    .mockResolvedValueOnce(json(200, { ok: true }))
  expect(await api('POST', '/entries/1/publish')).toEqual({ ok: true })
  expect(fetchMock.mock.calls[1]![0]).toBe('/cms/api/admin/config')

  fetchMock.mockReset()
  fetchMock
    .mockResolvedValueOnce(json(403, { detail: 'Access denied' }))
    .mockResolvedValueOnce(json(200, {}))
    .mockResolvedValueOnce(json(403, { detail: 'Access denied' }))
  const err = (await api('POST', '/entries/1/publish').catch((e) => e)) as ApiError
  expect(err.status).toBe(403)
  expect(fetchMock).toHaveBeenCalledTimes(3)
})

it('returnsUndefinedOn204 and sends FormData untouched', async () => {
  fetchMock.mockImplementation(async () => json(204))
  const form = new FormData()
  form.append('file', new Blob(['x']), 'a.txt')
  expect(await api('POST', '/media', form)).toBeUndefined()
  const init = fetchMock.mock.calls[0]![1] as RequestInit
  expect(init.body).toBe(form)
  expect(new Headers(init.headers).get('Content-Type')).toBeNull()
})
