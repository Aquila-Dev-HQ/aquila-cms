import { describe, expect, it } from 'vitest'
import type { AdminItem, TypeView } from '../api/types'
import { availableActions, entryActions, type EntryState } from './entryActions'

const base: EntryState = { exists: true, status: 'DRAFT', hasUnpublishedChanges: false, dirty: false }

describe('entryActions', () => {
  it('newEntry', () => {
    const a = entryActions({ ...base, exists: false, dirty: true })
    expect(a.saveDraft).toBe(true)
    expect(a.publish).toEqual({ enabled: false, hint: 'Save your changes first' })
    expect([a.discard, a.unpublish.enabled]).toEqual([false, false])
    expect(a.statusLabel).toBe('Draft')
  })

  it('savedDraft', () => {
    expect(entryActions(base).publish.enabled).toBe(true)
  })

  it('publishedNoChanges', () => {
    const a = entryActions({ ...base, status: 'PUBLISHED' })
    expect(a.publish.enabled).toBe(false)
    expect(a.discard).toBe(false)
    expect(a.unpublish.enabled).toBe(true)
    expect(a.statusLabel).toBe('Published')
  })

  it('publishedWithChanges', () => {
    const a = entryActions({ ...base, status: 'PUBLISHED', hasUnpublishedChanges: true })
    expect(a.publish.enabled).toBe(true)
    expect(a.discard).toBe(true)
    expect(a.statusLabel).toBe('Published, with unpublished changes')
  })

  it('dirtyBlocksPublish', () => {
    for (const status of ['DRAFT', 'PUBLISHED'] as const) {
      for (const hasUnpublishedChanges of [false, true]) {
        for (const exists of [false, true]) {
          const a = entryActions({ exists, status, hasUnpublishedChanges, dirty: true })
          expect(a.publish.enabled).toBe(false)
          expect(a.publish.hint).toBe('Save your changes first')
        }
      }
    }
  })

  it('dirtyBlocksUnpublish', () => {
    const published = { ...base, status: 'PUBLISHED' as const }
    expect(entryActions(published).unpublish).toEqual({ enabled: true })
    expect(entryActions({ ...published, dirty: true }).unpublish).toEqual({ enabled: false, hint: 'Save your changes first' })
    expect(entryActions(base).unpublish.enabled).toBe(false)
  })
})

const type = (over: Partial<TypeView>) => ({ publishable: false, softDeletable: false, ...over }) as TypeView
const item = (over: Partial<AdminItem>) =>
  ({ publication: null, hasPendingRevision: false, trashed: false, ...over }) as AdminItem
const post = type({ publishable: true, softDeletable: true })
const publication = (status: 'DRAFT' | 'PUBLISHED') => ({ slug: 's', status, publishedAt: null })

describe('availableActions', () => {
  it('draftPost', () => {
    expect(availableActions(post, item({ publication: publication('DRAFT') }))).toEqual(['save', 'publish', 'trash'])
  })

  it('publishedPostWithPendingChanges', () => {
    const i = item({ publication: publication('PUBLISHED'), hasPendingRevision: true })
    expect(availableActions(post, i)).toEqual(['save', 'publish', 'unpublish', 'discard', 'trash'])
  })

  it('publishedPostWithoutPendingChanges', () => {
    expect(availableActions(post, item({ publication: publication('PUBLISHED') }))).toEqual(['save', 'unpublish', 'trash'])
  })

  it('trashedPost', () => {
    expect(availableActions(post, item({ publication: publication('DRAFT'), trashed: true }))).toEqual(['restore', 'deletePermanently'])
  })

  it('authorIsSoftDeletableButNotPublishable', () => {
    expect(availableActions(type({ softDeletable: true }), item({}))).toEqual(['save', 'trash'])
  })

  it('plainType', () => {
    expect(availableActions(type({}), item({}))).toEqual(['save', 'delete'])
  })

  it('newItemCanOnlySaveOrPublishAfterwards', () => {
    expect(availableActions(post, null)).toEqual(['save', 'publish'])
    expect(availableActions(type({}), null)).toEqual(['save'])
  })
})

describe('entryActions without a publication', () => {
  it('hasNoStatusLabelWhenNotPublishable', () => {
    expect(entryActions({ ...base, status: null }).statusLabel).toBe('')
  })
})
