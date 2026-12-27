import { describe, expect, it } from 'vitest'
import type { FieldView, RecordView } from '../api/types'
import { emptyRecord, newRecordId, recordSummary, recordToRequest } from './records'
import { registerField } from './registry'

const f = (key: string, type: string, options: FieldView['options'] = null) =>
  ({ key, label: key, help: null, type, required: false, listed: false, searchable: false, filterable: false, options }) as FieldView

const records: Record<string, RecordView> = {
  section: { name: 'section', label: 'Section', fields: [f('heading', 'text'), f('cover', 'media'), f('links', 'repeater', { records: ['link'], mixed: false })] },
  link: { name: 'link', label: 'Link', fields: [f('label', 'text'), f('icon', 'media'), f('gallery', 'mediaList'), f('target', 'link')] },
}

it('newRecordId is 12 lower-case letters and digits, like the ids the server makes', () => {
  expect(newRecordId()).toMatch(/^[a-z0-9]{12}$/)
  expect(newRecordId()).not.toBe(newRecordId())
})

describe('emptyRecord', () => {
  it('has its type, a fresh id and each editor\'s empty value', () => {
    const a = emptyRecord(records.section)
    expect(a).toEqual({ _type: 'section', _id: expect.stringMatching(/^[a-z0-9]{12}$/), heading: '', cover: null, links: [] })
    expect(emptyRecord(records.section)._id).not.toBe(a._id)
  })

  it('hands each editor its field', () => {
    registerField('testEmpty', { component: {}, empty: (field) => `empty ${field.key}` })
    expect(emptyRecord({ name: 'x', label: 'X', fields: [f('one', 'testEmpty')] }).one).toBe('empty one')
  })
})

describe('recordToRequest', () => {
  it('turns media and links into ids two levels deep and keeps _type and _id', () => {
    const value = {
      _type: 'section', _id: 'a', heading: 'Hi', cover: { id: 7, url: '/x' },
      links: [{ _type: 'link', _id: 'b', label: 'L', icon: { id: 8, url: '/y' }, gallery: [{ id: 9 }, { id: 10 }], target: { id: 11, title: 'T', slug: null } }],
    }
    expect(recordToRequest(value, records.section, records)).toEqual({
      _type: 'section', _id: 'a', heading: 'Hi', cover: 7,
      links: [{ _type: 'link', _id: 'b', label: 'L', icon: 8, gallery: [9, 10], target: 11 }],
    })
  })

  it('sends an empty value as null, as the item form does', () => {
    expect(recordToRequest(emptyRecord(records.link), records.link, records)).toMatchObject({ label: null, icon: null, gallery: null, target: null })
  })

  it('sends a record that could not be read back as it came, also a nested one', () => {
    const gone = { _type: 'gone', _id: 'g', _unknown: true as const, image: 3, deep: { a: [1] } }
    const unreadable = { _type: 'link', _id: 'u', _unknown: true as const, _reason: 'label: no', label: 5, icon: 8 }
    expect(recordToRequest(gone, undefined, records)).toEqual(gone)
    expect(recordToRequest(unreadable, records.link, records)).toEqual(unreadable)
    const section = { _type: 'section', _id: 'a', heading: 'Hi', cover: null, links: [gone, unreadable] }
    expect(recordToRequest(section, records.section, records).links).toEqual([gone, unreadable])
  })
})

describe('recordSummary', () => {
  const type = (...fields: FieldView[]): RecordView => ({ name: 'x', label: 'X', fields })

  it('is the first text-like field that has a value', () => {
    const t = type(f('n', 'number'), f('a', 'text'), f('b', 'longText'))
    expect(recordSummary({ n: 4, a: 'First', b: 'Second' }, t)).toBe('First')
    expect(recordSummary({ n: 4, a: ' ', b: 'Second\nline' }, t)).toBe('Second line')
    expect(recordSummary({ n: 4, a: null }, t)).toBe('')
  })

  it('strips the HTML of rich text, but not of plain text', () => {
    expect(recordSummary({ a: '<h2>Hi <strong>the</strong>re</h2><p>you &amp; me<br>too</p>' }, type(f('a', 'richText')))).toBe('Hi there you & me too')
    expect(recordSummary({ a: 'if a<b then' }, type(f('a', 'text')))).toBe('if a<b then')
  })

  it('is at most 60 characters', () => {
    expect(recordSummary({ a: 'x'.repeat(60) }, type(f('a', 'text')))).toBe('x'.repeat(60))
    expect(recordSummary({ a: 'x'.repeat(61) }, type(f('a', 'text')))).toBe('x'.repeat(59) + '…')
  })
})
