import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import ui from '@nuxt/ui/vue-plugin'
import { createMemoryHistory, createRouter } from 'vue-router'
import { ApiError } from '../api/client'
import type { AdminItem, FieldView } from '../api/types'
import { formFromItem, itemRequest, splitErrors } from './form'
import { registerField } from './registry'
import { CalendarDate, Time } from '@internationalized/date'
import DateTimeField from './DateTimeField.vue'
import SelectField from './SelectField.vue'
import { fromLocalParts, toLocalParts } from './dateTime'

function field(key: string, type: FieldView['type'], options: FieldView['options'] = null): FieldView {
  return { key, label: key, help: null, type, required: false, listed: false, searchable: false, filterable: false, options }
}

const fields = [field('title', 'text'), field('tags', 'tags')]

function item(data: Record<string, unknown>): AdminItem {
  return {
    id: 1, typeApiId: 'post', title: 'Hi', data, publication: { slug: 'hi', status: 'DRAFT', publishedAt: null },
    hasPendingRevision: false, trashed: false, createdAt: '', updatedAt: '',
  }
}

it('formFromItemFillsEmpties', () => {
  expect(formFromItem(fields, item({ title: 'Hi' }))).toEqual({ title: 'Hi', tags: [] })
})

it('formFromItemWithoutItemIsAllEmpty', () => {
  expect(formFromItem([...fields, field('on', 'boolean'), field('n', 'number')])).toEqual({ title: '', tags: [], on: false, n: null })
})

describe('itemRequest', () => {
  it('itemRequestSendsNullForEmpty', () => {
    const req = itemRequest(fields, { title: 'Hi', tags: [] }, 'hi', {})
    expect(req.data.tags).toBeNull()
    expect(req.data.title).toBe('Hi')
    expect(req.slug).toBe('hi')
  })

  it('keeps false and 0 as real values', () => {
    const req = itemRequest([field('on', 'boolean'), field('n', 'number')], { on: false, n: 0 }, '', {})
    expect(req.data).toEqual({ on: false, n: 0 })
    expect(req.slug).toBeNull()
  })

  it('applies toRequest when an editor has one', () => {
    registerField('testMedia', { component: {}, empty: () => null, toRequest: (v) => (v as { id: number } | null)?.id ?? null })
    const req = itemRequest([field('cover', 'testMedia' as never)], { cover: { id: 7 } }, 'x', {})
    expect(req.data.cover).toBe(7)
  })

  it('hands toRequest the field, the record classes and the place', () => {
    const records = { link: { name: 'link', label: 'Link', fields: [] } }
    const toRequest = vi.fn(() => 'sent')
    registerField('testArguments', { component: {}, empty: () => null, toRequest })
    const f = field('x', 'testArguments' as never)
    expect(itemRequest([f], { x: 1 }, '', records, 'post').data).toEqual({ x: 'sent' })
    expect(toRequest).toHaveBeenCalledWith(1, f, records, { typeApiId: 'post', path: 'x' })
  })

  it('sends a repeater as records with ids, and null when it is empty', () => {
    const records = { link: { name: 'link', label: 'Link', fields: [field('icon', 'media')] } }
    const links = field('links', 'repeater', { records: ['link'], mixed: false })
    const form = { links: [{ _type: 'link', _id: 'a', icon: { id: 7, url: '/x' } }] }
    expect(itemRequest([links], form, '', records).data).toEqual({ links: [{ _type: 'link', _id: 'a', icon: 7 }] })
    expect(itemRequest([links], { links: [] }, '', records).data).toEqual({ links: null })
  })
})

it('splitErrorsRoutesKnownKeys', () => {
  const err = new ApiError(400, 'Invalid', { title: 'required', bogus: 'unknown field', slug: 'already in use' })
  const { byField, general } = splitErrors(fields, err)
  expect(byField).toEqual({ title: 'required', slug: 'already in use' })
  expect(general).toHaveLength(1)
  expect(general[0]).toContain('unknown field')
})

it('splitErrors keeps errors below a field with that field', () => {
  const err = new ApiError(400, 'Invalid', {
    sections: 'is too long', 'sections[1].heading': 'required', 'sections[0].links[2].label': 'too long', 'sectionsX[0].a': 'no such field',
  })
  const { byField, nested, general } = splitErrors([...fields, field('sections', 'repeater')], err)
  expect(byField).toEqual({ sections: 'is too long' })
  expect(nested).toEqual({ sections: { '[1].heading': 'required', '[0].links[2].label': 'too long' } })
  expect(general).toEqual(['sectionsX[0].a: no such field'])
})

it('SelectField shows a value\'s label, or the value when it has none', () => {
  const w = mount(SelectField, {
    props: { field: field('size', 'select', { values: ['s', 'm'], labels: { s: 'Small' } }), modelValue: null, records: {}, form: {} },
    global: { plugins: [ui] },
  })
  const items = w.findComponent({ name: 'Select' }).props('items') as { label: string; value: string }[]
  expect(items).toEqual([{ label: 'Small', value: 's' }, { label: 'm', value: 'm' }])
})

const OFFSET = /Z$|[+-]\d\d:\d\d$/

function mountDateTime(modelValue: string) {
  const router = createRouter({ history: createMemoryHistory(), routes: [] })
  return mount(DateTimeField, {
    props: { field: field('when', 'dateTime'), modelValue, records: {}, form: {} },
    global: { plugins: [ui, router] },
  })
}

it('DateTimeField shows a stored value as date and time segments', () => {
  expect(mountDateTime('2026-12-15T09:30:00Z').findAll('[role="spinbutton"]').length).toBeGreaterThan(0)
})

it('dateTimeSentWithOffset', async () => {
  const w = mountDateTime('')
  w.findComponent({ name: 'InputDate' }).vm.$emit('update:modelValue', new CalendarDate(2026, 12, 15))
  const first = (w.emitted('update:modelValue') as string[][])[0]![0]!
  await w.setProps({ modelValue: first }) // the parent v-model feeds the value back
  w.findComponent({ name: 'InputTime' }).vm.$emit('update:modelValue', new Time(9, 30))
  const emitted = w.emitted('update:modelValue') as string[][]
  const last = emitted[emitted.length - 1]![0]!
  expect(last).toMatch(OFFSET)
  expect(toLocalParts(last)).toMatchObject({ hour: 9, minute: 30 })
})

it('keeps a time typed before the date', async () => {
  const w = mountDateTime('')
  w.findComponent({ name: 'InputTime' }).vm.$emit('update:modelValue', new Time(9, 30))
  w.findComponent({ name: 'InputDate' }).vm.$emit('update:modelValue', new CalendarDate(2026, 12, 15))
  const emitted = w.emitted('update:modelValue') as string[][]
  const last = emitted[emitted.length - 1]![0]!
  expect(toLocalParts(last)).toEqual({ year: 2026, month: 12, day: 15, hour: 9, minute: 30 })
})

it('fromLocalParts and toLocalParts round-trip', () => {
  const iso = fromLocalParts(2026, 12, 15, 9, 30)
  expect(iso).toMatch(OFFSET)
  expect(toLocalParts(iso)).toEqual({ year: 2026, month: 12, day: 15, hour: 9, minute: 30 })
  expect(toLocalParts('garbage')).toBeNull()
})
