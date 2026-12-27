import { describe, expect, it } from 'vitest'
import type { CmsLink, CmsRecord, PublicField, PublicType } from '../src/index'

// The assignments are what matters: if a member is removed from the types, `tsc --noEmit` (run by npm test) fails.
describe('link types', () => {
  it('accepts link and links fields and a CmsLink value', () => {
    const single: PublicField = {
      key: 'author', label: 'Author', type: 'link', required: false, options: { target: 'author' },
    }
    const many: PublicField = { key: 'related', label: 'Related', type: 'links', required: false, options: {} }
    const link: CmsLink = { id: 3, title: 'Ada', slug: null }
    expect([single.type, many.type]).toEqual(['link', 'links'])
    expect(link.id).toBe(3)
  })
})

describe('repeater types', () => {
  it('describes a repeater field, its record classes and its records', () => {
    const type: PublicType = {
      apiId: 'author', name: 'Author', description: null, titleFieldKey: 'name',
      fields: [{ key: 'links', label: 'Links', type: 'repeater', required: false, options: { records: ['author-link'], mixed: false } }],
      records: {
        'author-link': { name: 'author-link', label: 'Author link', fields: [{ key: 'url', label: 'Url', type: 'text', required: true, options: {} }] },
      },
    }
    // Typed by the site with its own fields, without an index signature.
    interface Link { url: string | null }
    const link: CmsRecord<Link> = { _type: 'author-link', _id: 'k3', url: 'https://example.org' }
    const untyped: CmsRecord = { _type: 'author-link', _id: 'k4', url: 'x' }

    // A mixed list is told apart by _type.
    type Section = CmsRecord<{ _type: 'text'; heading: string | null }> | CmsRecord<{ _type: 'quote'; quote: string | null }>
    const words = (s: Section) => (s._type === 'text' ? s.heading : s.quote)

    expect(type.records['author-link'].fields[0].key).toBe('url')
    expect([link.url, untyped._id]).toEqual(['https://example.org', 'k4'])
    expect(words({ _type: 'quote', _id: 'q', quote: 'Q' })).toBe('Q')
  })
})
