import { describe, expect, it } from 'vitest'
import type { FieldType, FieldView } from '../api/types'
import { fieldEditor } from './registry'

const registeredHere: FieldType[] = ['text', 'longText', 'number', 'boolean', 'date', 'dateTime', 'select', 'tags', 'media', 'mediaList', 'richText', 'link', 'links', 'repeater']

const field = (type: FieldType) => ({ key: 'x', type }) as FieldView
const toRequest = (type: FieldType, value: unknown) => fieldEditor(type).toRequest!(value, field(type), {})

describe('registryCoversEveryFieldType', () => {
  it.each(registeredHere)('has an editor for %s', (type) => {
    const def = fieldEditor(type)
    expect(def.component).toBeTruthy()
    expect(typeof def.empty).toBe('function')
  })

  it('mediaToRequestSendsIds', () => {
    expect(toRequest('media', { id: 5 })).toBe(5)
    expect(toRequest('media', null)).toBeNull()
    expect(toRequest('mediaList', [{ id: 5 }, { id: 7 }])).toEqual([5, 7])
  })

  it('linkToRequestSendsIds', () => {
    expect(fieldEditor('link').empty(field('link'))).toBeNull()
    expect(toRequest('link', { id: 5, title: 'A', slug: null })).toBe(5)
    expect(toRequest('link', null)).toBeNull()
    expect(fieldEditor('links').empty(field('links'))).toEqual([])
    expect(toRequest('links', [{ id: 5 }, { id: 7 }])).toEqual([5, 7])
  })

  it('rejects an unknown type', () => {
    expect(() => fieldEditor('nope')).toThrow(/nope/)
  })
})
