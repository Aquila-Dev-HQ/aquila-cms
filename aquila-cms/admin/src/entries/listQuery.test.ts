import { describe, expect, it } from 'vitest'
import type { AdminItem, FieldView, TypeView } from '../api/types'
import { bulkSummary, deleteNote, filterDefs, listColumns, nextSort, statusBadge, toParams } from './listQuery'

const field = (over: Partial<FieldView>): FieldView => ({
  key: 'x', label: 'X', help: null, type: 'text', required: false, listed: false, searchable: false, filterable: false, options: null, ...over,
})

const post = {
  apiId: 'test-post', name: 'Test post', plural: 'Test posts', publishable: true, softDeletable: true, titleFieldKey: 'title',
  fields: [
    field({ key: 'title', label: 'Title', listed: true }),
    field({ key: 'summary', label: 'Summary', type: 'longText' }),
    field({ key: 'author', label: 'Author', type: 'link', listed: true, filterable: true, options: { target: 'author' } }),
    field({ key: 'category', label: 'Category', type: 'select', listed: true, filterable: true, options: { values: ['NEWS', 'DEV'], labels: { NEWS: 'News' } } }),
    field({ key: 'featured', label: 'Featured', type: 'boolean', filterable: true }),
    field({ key: 'cover', label: 'Cover', type: 'media', listed: true }),
    field({ key: 'tags', label: 'Tags', type: 'tags', listed: true }),
    field({ key: 'body', label: 'Body', type: 'richText', listed: true }),
    field({ key: 'related', label: 'Related', type: 'links', listed: true }),
    field({ key: 'views', label: 'Views', type: 'number', listed: true }),
  ],
} as unknown as TypeView
const author = { ...post, publishable: false, softDeletable: false } as TypeView

describe('listColumns', () => {
  it('putsTitleFirstThenListedFieldsThenStatusAndUpdated', () => {
    const cols = listColumns(post)
    expect(cols.map((c) => c.key)).toEqual(['title', 'author', 'category', 'cover', 'tags', 'body', 'related', 'views', 'status', 'updatedAt'])
    expect(cols.map((c) => c.kind)).toEqual(['title', ...Array(7).fill('field'), 'status', 'updated'])
  })

  it('marksUnsortableColumns', () => {
    const sort = Object.fromEntries(listColumns(post).map((c) => [c.key, c.sortKey]))
    expect(sort).toMatchObject({
      title: 'title', author: 'author', category: 'category', views: 'views', updatedAt: 'updatedAt',
      cover: null, tags: null, body: null, related: null, status: null,
    })
  })

  it('cannotSortByARepeater', () => {
    const links = field({ key: 'links', type: 'repeater', listed: true })
    expect(listColumns({ ...post, fields: [links] } as TypeView).find((c) => c.key === 'links')!.sortKey).toBeNull()
  })

  it('omitsStatusForTypesThatCannotBePublished', () => {
    expect(listColumns(author).map((c) => c.key)).not.toContain('status')
  })
})

describe('filterDefs', () => {
  it('startsWithStatusAndAddsFilterableFields', () => {
    const defs = filterDefs(post)
    expect(defs.map((d) => [d.key, d.kind])).toEqual([['status', 'select'], ['author', 'link'], ['category', 'select'], ['featured', 'boolean']])
    expect(defs[0].options.map((o) => o.value)).toEqual(['ANY', 'DRAFT', 'PUBLISHED', 'TRASHED'])
    expect(defs[2].options).toEqual([{ label: 'News', value: 'NEWS' }, { label: 'DEV', value: 'DEV' }])
  })

  it('offersTrashedOnlyForSoftDeletableTypes', () => {
    const values = filterDefs({ ...post, softDeletable: false } as TypeView)[0].options.map((o) => o.value)
    expect(values).toEqual(['ANY', 'DRAFT', 'PUBLISHED'])
  })

  it('offersDraftAndPublishedOnlyForPublishableTypes', () => {
    const values = filterDefs({ ...post, publishable: false } as TypeView)[0].options.map((o) => o.value)
    expect(values).toEqual(['ANY', 'TRASHED'])
  })
})

describe('deleteNote', () => {
  it('saysCannotBeUndoneOnlyForPermanentDeletes', () => {
    expect(deleteNote({ softDeletable: true }, false)).toBe('They can be restored from the trash.')
    expect(deleteNote({ softDeletable: true }, true)).toBe('This cannot be undone.')
    expect(deleteNote({ softDeletable: false }, false)).toBe('This cannot be undone.')
  })
})

describe('toParams', () => {
  it('dropsEmptyValuesAndComputesOffset', () => {
    expect(toParams({ q: '  ', status: 'ANY', filters: { category: '', author: '4' }, sort: null, page: 1 })).toEqual({
      filters: { author: '4' }, offset: 0, limit: 25,
    })
    expect(toParams({ q: ' hi ', status: 'TRASHED', filters: {}, sort: '-title', page: 3 })).toEqual({
      q: 'hi', status: 'TRASHED', sort: '-title', offset: 50, limit: 25,
    })
  })
})

describe('nextSort', () => {
  it('cyclesAscendingDescendingNone', () => {
    expect(nextSort(null, 'title')).toBe('title')
    expect(nextSort('title', 'title')).toBe('-title')
    expect(nextSort('-title', 'title')).toBeNull()
    expect(nextSort('-slug', 'title')).toBe('title')
  })
})

describe('bulkSummary', () => {
  const labels = { name: 'Test post', plural: 'Test posts' }
  it('listsFailuresWithTitleOrId', () => {
    const result = { succeeded: [1, 2, 3], failed: [{ id: 9, title: 'Plan 4 notes', error: 'Title: required' }, { id: 12, title: null, error: 'Not found' }] }
    expect(bulkSummary('publish', result, { ...labels, softDeletable: false })).toBe(
      '3 published, 2 failed: Plan 4 notes: Title: required; #12: Not found',
    )
  })
  it('endsAfterTheCountWithoutFailures', () => {
    expect(bulkSummary('publish', { succeeded: [1, 2], failed: [] }, { ...labels, softDeletable: false })).toBe('2 published')
  })
  it('usesTheVerbForTheActionAndType', () => {
    const ok = { succeeded: [1], failed: [] }
    expect(bulkSummary('delete', ok, { ...labels, softDeletable: true })).toBe('1 moved to trash')
    expect(bulkSummary('delete', ok, { ...labels, softDeletable: false })).toBe('1 deleted')
    expect(bulkSummary('restore', ok, { ...labels, softDeletable: true })).toBe('1 restored')
    expect(bulkSummary('deletePermanently', ok, { ...labels, softDeletable: true })).toBe('1 deleted permanently')
  })
})

describe('statusBadge', () => {
  const item = (publication: AdminItem['publication']) => ({ publication }) as AdminItem
  it('showsNothingWithoutAPublication', () => {
    expect(statusBadge(item(null))).toBeNull()
  })
  it('derivesLabelAndColourFromTheStatus', () => {
    expect(statusBadge(item({ slug: 's', status: 'PUBLISHED', publishedAt: null }))).toEqual({ label: 'Published', color: 'success' })
    expect(statusBadge(item({ slug: 's', status: 'DRAFT', publishedAt: null }))).toEqual({ label: 'Draft', color: 'neutral' })
  })
})
