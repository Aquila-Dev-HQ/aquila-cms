import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CmsError, configureCms, createCmsClient, getEntry, getType, listEntries } from '../src/index'

function json(body: unknown, status = 200, contentType = 'application/json', statusText = ''): Response {
  return new Response(typeof body === 'string' ? body : JSON.stringify(body), {
    status,
    statusText,
    headers: { 'Content-Type': contentType },
  })
}

function stubFetch(impl: (url: string, init?: RequestInit) => Promise<Response>) {
  const fn = vi.fn(impl)
  vi.stubGlobal('fetch', fn)
  return fn
}

afterEach(() => vi.unstubAllGlobals())

beforeEach(() => {
  configureCms({ baseUrl: '/cms/api' })
})

describe('fetch functions', () => {
  it('listEntriesBuildsDefaultUrl', async () => {
    const body = { items: [], total: 0 }
    const fetchMock = stubFetch(async () => json(body))
    await expect(listEntries('blog-post')).resolves.toEqual(body)
    expect(fetchMock.mock.calls[0][0]).toBe('/cms/api/content/blog-post')
  })

  it('listEntriesSendsQuery', async () => {
    const fetchMock = stubFetch(async () => json({ items: [], total: 0 }))
    await listEntries('blog-post', {
      limit: 10,
      offset: 20,
      sort: '-publishedAt',
      filters: { category: 'news', featured: true, skip: undefined },
    })
    expect(fetchMock.mock.calls[0][0]).toBe(
      '/cms/api/content/blog-post?limit=10&offset=20&sort=-publishedAt&category=news&featured=true',
    )
  })

  it('getEntryEncodesPath', async () => {
    const fetchMock = stubFetch(async () => json({ id: 1 }))
    await getEntry('blog post', 'a b?c#d/é')
    expect(fetchMock.mock.calls[0][0]).toBe('/cms/api/content/blog%20post/a%20b%3Fc%23d%2F%C3%A9')
  })

  it('getTypeUrl', async () => {
    const fetchMock = stubFetch(async () => json({ apiId: 'blog-post' }))
    await getType('blog-post')
    expect(fetchMock.mock.calls[0][0]).toBe('/cms/api/types/blog-post')
  })

  it('configureCmsChangesBase', async () => {
    const fetchMock = stubFetch(async () => json({}))
    configureCms({ baseUrl: 'https://x.test/cms/api/' })
    await getType('t')
    expect(fetchMock.mock.calls[0][0]).toBe('https://x.test/cms/api/types/t')
  })

  it('createCmsClientIsIndependent', async () => {
    const fetchMock = stubFetch(async () => json({}))
    await createCmsClient({ baseUrl: '/other' }).getType('t')
    await getType('t')
    expect(fetchMock.mock.calls[0][0]).toBe('/other/types/t')
    expect(fetchMock.mock.calls[1][0]).toBe('/cms/api/types/t')
  })

  it('sendsAcceptJsonAndSignal', async () => {
    const fetchMock = stubFetch(async () => json({}))
    const controller = new AbortController()
    await getType('t', { signal: controller.signal })
    const init = fetchMock.mock.calls[0][1]!
    expect(new Headers(init.headers).get('Accept')).toBe('application/json')
    expect(init.signal).toBe(controller.signal)
  })
})

describe('errors', () => {
  it('nonJsonSuccessBodyBecomesCmsError', async () => {
    stubFetch(async () => json('<html>not json</html>', 200, 'text/html'))
    const err = await listEntries('t').catch((e) => e)
    expect(err).toBeInstanceOf(CmsError)
    expect(err.status).toBe(200)
    expect(err.detail).toBe('Response was not JSON')
  })

  it('problemDetailBecomesCmsError', async () => {
    stubFetch(async () =>
      json(
        { status: 400, detail: 'Invalid query', errors: { sort: "cannot sort by 'x'" } },
        400,
        'application/problem+json',
      ),
    )
    const err = await listEntries('t').catch((e) => e)
    expect(err).toBeInstanceOf(CmsError)
    expect(err.name).toBe('CmsError')
    expect(err.status).toBe(400)
    expect(err.detail).toBe('Invalid query')
    expect(err.message).toBe('Invalid query')
    expect(err.errors.sort).toBe("cannot sort by 'x'")
  })

  it('notFoundBecomesCmsError', async () => {
    stubFetch(async () =>
      json({ status: 404, detail: 'No such entry' }, 404, 'application/problem+json'),
    )
    const err = await getEntry('t', 'x').catch((e) => e)
    expect(err).toBeInstanceOf(CmsError)
    expect(err.status).toBe(404)
    expect(err.errors).toBeUndefined()
  })

  it('nonJsonErrorUsesStatusText', async () => {
    stubFetch(async () => json('<html>Bad gateway</html>', 502, 'text/html', 'Bad Gateway'))
    const err = await getType('t').catch((e) => e)
    expect(err).toBeInstanceOf(CmsError)
    expect(err.status).toBe(502)
    expect(err.detail).toBe('Bad Gateway')
  })

  it('nonJsonErrorWithoutStatusTextFallsBack', async () => {
    stubFetch(async () => json('oops', 502, 'text/html'))
    const err = await getType('t').catch((e) => e)
    expect(err.detail).toBe('Request failed with status 502')
  })

  it('networkFailureIsStatusZero', async () => {
    stubFetch(async () => {
      throw new TypeError('Failed to fetch')
    })
    const err = await getType('t').catch((e) => e)
    expect(err).toBeInstanceOf(CmsError)
    expect(err.status).toBe(0)
    expect(err.detail).toBe('Failed to fetch')
  })

  it('abortIsRethrown', async () => {
    const abort = new DOMException('aborted', 'AbortError')
    stubFetch(async () => {
      throw abort
    })
    const err = await getType('t').catch((e) => e)
    expect(err).toBe(abort)
    expect(err).not.toBeInstanceOf(CmsError)
  })
})
