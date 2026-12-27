import { afterEach, describe, expect, it } from 'vitest'
import { defineComponent, h, nextTick, reactive } from 'vue'
import UApp from '@nuxt/ui/components/App.vue'
import { flushPromises, mount, type DOMWrapper, type VueWrapper } from '@vue/test-utils'
import ui from '@nuxt/ui/vue-plugin'
import type { FieldView, RecordValue, RecordView } from '../api/types'
// First on purpose: a screen may load this file before the registry, which imports it back.
import RepeaterField from './RepeaterField.vue'
import EntryForm from './EntryForm.vue'
import { registerField } from './registry'

const f = (key: string, label: string, type = 'text', options: FieldView['options'] = null) =>
  ({ key, label, help: null, type, required: false, listed: false, searchable: false, filterable: false, options }) as FieldView

const records: Record<string, RecordView> = {
  link: { name: 'link', label: 'Author link', fields: [f('label', 'Label'), f('url', 'URL')] },
  notice: { name: 'notice', label: 'Notice', fields: [f('heading', 'Heading'), f('links', 'Links', 'repeater', { records: ['link'], mixed: false })] },
}
const plain = f('links', 'Links', 'repeater', { records: ['link'], mixed: false })
const mixed = f('sections', 'Sections', 'repeater', { records: ['notice', 'link'], mixed: true })

const link = (id: string, label = id, url = ''): RecordValue => ({ _type: 'link', _id: id, label, url })
const notice = (id: string, heading: string, links: RecordValue[] = []): RecordValue => ({ _type: 'notice', _id: id, heading, links })

let mounted: VueWrapper | undefined
afterEach(() => mounted?.unmount())

/** Mounts the editor in a parent that feeds each emitted list back, as the edit page does. */
async function edit(field: FieldView, modelValue: unknown, errors?: Record<string, string>) {
  const state = reactive({ modelValue, errors }) as { modelValue: RecordValue[]; errors?: Record<string, string> }
  const w = mount(
    {
      render: () =>
        h(UApp, () =>
          h(RepeaterField, {
            field, records, form: {}, modelValue: state.modelValue, errors: state.errors,
            'onUpdate:modelValue': (v: RecordValue[]) => (state.modelValue = v),
          }),
        ),
    },
    { attachTo: document.body, global: { plugins: [ui] } },
  )
  mounted = w
  await flushPromises()
  const cards = () => w.findAll('[data-test="record-card"]')
  return { w, state, cards, ids: () => state.modelValue.map((r) => r._id) }
}

const heading = (card: DOMWrapper<Element>) => card.find('[data-test="heading"]').text()
const isOpen = (card: DOMWrapper<Element>) => card.find('[data-test="toggle"]').attributes('aria-expanded') === 'true'
const input = (card: DOMWrapper<Element>, label: string) => {
  const found = card.findAll('label').find((l) => l.text() === label)
  return card.find<HTMLInputElement>(`[id="${found!.attributes('for')}"]`)
}

describe('cards', () => {
  it('shows a card per record with its label, summary and fields', async () => {
    const { cards } = await edit(plain, [link('a', 'Website', 'https://example.org'), link('b', 'Mastodon'), link('c', '')])
    expect(cards().map(heading)).toEqual(['Author link · "Website"', 'Author link · "Mastodon"', 'Author link'])
    expect(cards().map((c) => c.attributes('aria-label'))).toEqual(cards().map(heading))
    expect(input(cards()[0], 'URL').element.value).toBe('https://example.org')
  })

  it('copes with a value that is null', async () => {
    const { cards, w } = await edit(plain, null)
    expect(cards()).toHaveLength(0)
    expect(w.find('[data-test="add"]').exists()).toBe(true)
  })

  it('emits the list with the edited record, and the heading follows', async () => {
    const { cards, state } = await edit(plain, [link('a', 'One'), link('b', 'Two')])
    await input(cards()[1], 'Label').setValue('Changed')
    expect(state.modelValue).toEqual([link('a', 'One'), link('b', 'Changed')])
    expect(heading(cards()[1])).toBe('Author link · "Changed"')
  })

  it('opens the cards of a list of three, and collapses those of a longer one', async () => {
    const three = await edit(plain, ['a', 'b', 'c'].map((id) => link(id)))
    expect(three.cards().map(isOpen)).toEqual([true, true, true])
    three.w.unmount()
    const { cards } = await edit(plain, ['a', 'b', 'c', 'd'].map((id) => link(id)))
    expect(cards().map(isOpen)).toEqual([false, false, false, false])
    expect(cards()[0].find('input').exists()).toBe(false)
    await cards()[0].find('[data-test="toggle"]').trigger('click')
    expect(isOpen(cards()[0])).toBe(true)
    expect(input(cards()[0], 'Label').isVisible()).toBe(true)
    await cards()[0].find('[data-test="toggle"]').trigger('click')
    expect(input(cards()[0], 'Label').isVisible()).toBe(false)
  })
})

describe('a form that cannot be clicked', () => {
  it('starts with every card open, also in long and nested lists', async () => {
    const four = ['w', 'x', 'y', 'z'].map((id) => link(id))
    mounted = mount(
      {
        render: () =>
          h(UApp, () =>
            h(EntryForm, {
              fields: [mixed], sections: [{ label: null, keys: ['sections'] }], records, expandAll: true,
              modelValue: { sections: ['a', 'b', 'c', 'd'].map((id) => notice(id, id, id === 'd' ? four : [])) },
            }),
          ),
      },
      { attachTo: document.body, global: { plugins: [ui] } },
    )
    await flushPromises()
    const cards = mounted.findAll('[data-test="record-card"]')
    expect(cards).toHaveLength(8)
    expect(cards.every(isOpen)).toBe(true)
  })
})

describe('add', () => {
  it('appends an open record in a plain list, and leaves the others as they are', async () => {
    const { w, cards, state } = await edit(plain, ['a', 'b', 'c'].map((id) => link(id)))
    await w.find('[data-test="add"]').trigger('click')
    expect(state.modelValue).toHaveLength(4)
    expect(state.modelValue[3]).toEqual({ _type: 'link', _id: expect.stringMatching(/^[a-z0-9]{12}$/), label: '', url: '' })
    expect(cards().map(isOpen)).toEqual([true, true, true, true])
  })

  it('opens the new record of a collapsed list', async () => {
    const { w, cards } = await edit(plain, ['a', 'b', 'c', 'd'].map((id) => link(id)))
    await w.find('[data-test="add"]').trigger('click')
    expect(cards().map(isOpen)).toEqual([false, false, false, false, true])
  })

  it('offers the record labels in a mixed list', async () => {
    const { w, state, cards } = await edit(mixed, [])
    await w.find('[data-test="add"]').trigger('click')
    await flushPromises()
    const choices = () => [...document.querySelectorAll<HTMLElement>('[role="menuitem"]')]
    expect(choices().map((c) => c.textContent!.trim())).toEqual(['Notice', 'Author link'])
    expect(state.modelValue).toEqual([])
    choices()[1].click()
    await flushPromises()
    expect(state.modelValue.map((r) => r._type)).toEqual(['link'])
    expect(cards().map(heading)).toEqual(['Author link'])
  })
})

describe('remove and move', () => {
  it('removes the record', async () => {
    const { cards, ids } = await edit(plain, [link('a'), link('b'), link('c')])
    await cards()[1].find('[aria-label="Remove"]').trigger('click')
    expect(ids()).toEqual(['a', 'c'])
    expect(cards().map(heading)).toEqual(['Author link · "a"', 'Author link · "c"'])
  })

  it('keeps the focus in the list after a removal', async () => {
    const { w, cards } = await edit(plain, [link('a'), link('b')])
    await cards()[1].find('[aria-label="Remove"]').trigger('click')
    await nextTick()
    expect(cards()[0].element.contains(document.activeElement)).toBe(true)
    await cards()[0].find('[aria-label="Remove"]').trigger('click')
    await nextTick()
    expect(document.activeElement).toBe(w.find('[data-test="add"]').element)
  })

  it('moves a record down and up', async () => {
    const { cards, ids } = await edit(plain, [link('a'), link('b'), link('c')])
    await cards()[0].find('[aria-label="Move down"]').trigger('click')
    expect(ids()).toEqual(['b', 'a', 'c'])
    expect(cards().map(heading)).toEqual(['Author link · "b"', 'Author link · "a"', 'Author link · "c"'])
    await cards()[2].find('[aria-label="Move up"]').trigger('click')
    expect(ids()).toEqual(['b', 'c', 'a'])
  })

  it('has nowhere to move the first record up or the last one down', async () => {
    const { cards } = await edit(plain, [link('a'), link('b')])
    const disabled = (i: number, label: string) => cards()[i].find(`[aria-label="${label}"]`).attributes('disabled') !== undefined
    expect([disabled(0, 'Move up'), disabled(0, 'Move down')]).toEqual([true, false])
    expect([disabled(1, 'Move up'), disabled(1, 'Move down')]).toEqual([false, true])
  })

  it('keeps the focus on the moved record, on the other button once it is at the end', async () => {
    const { cards } = await edit(plain, [link('a'), link('b'), link('c')])
    const press = async (i: number, label: string) => {
      const button = cards()[i].find<HTMLElement>(`[aria-label="${label}"]`)
      button.element.focus()
      await button.trigger('click')
      await nextTick()
    }
    await press(0, 'Move down')
    expect(document.activeElement).toBe(cards()[1].find('[aria-label="Move down"]').element)
    await press(1, 'Move down')
    expect(document.activeElement).toBe(cards()[2].find('[aria-label="Move up"]').element)
  })

  it('drops a card dragged by its handle where it is let go', async () => {
    const { cards, ids } = await edit(plain, [link('a'), link('b'), link('c')])
    await cards()[0].find('[data-test="drag-handle"]').trigger('dragstart')
    await cards()[2].trigger('dragover')
    await cards()[2].trigger('drop')
    expect(ids()).toEqual(['b', 'c', 'a'])
  })

  it('ignores a drop that is not one of its cards, and a drag that was given up', async () => {
    const { cards, ids } = await edit(plain, [link('a'), link('b')])
    const text = new Event('drop', { bubbles: true, cancelable: true })
    input(cards()[1], 'Label').element.dispatchEvent(text)
    expect(text.defaultPrevented).toBe(false) // text dropped in an input stays the browser's business
    await cards()[0].find('[data-test="drag-handle"]').trigger('dragstart')
    await cards()[0].find('[data-test="drag-handle"]').trigger('dragend')
    await cards()[1].trigger('drop')
    expect(ids()).toEqual(['a', 'b'])
  })
})

describe('errors', () => {
  const four = () => ['a', 'b', 'c', 'd'].map((id) => notice(id, id.toUpperCase()))
  const errorMark = (card: DOMWrapper<Element>) => card.find('[data-test="toggle"]').text().includes('Has errors')

  it('shows an inner error beside its field and opens the collapsed card', async () => {
    const { cards, state } = await edit(mixed, four())
    expect(cards().map(isOpen)).toEqual([false, false, false, false])
    state.errors = { '[0].heading': 'must not be blank' }
    await flushPromises()
    expect(cards().map(isOpen)).toEqual([true, false, false, false])
    expect(cards().map(errorMark)).toEqual([true, false, false, false])
    const message = cards()[0].findAll('*').find((e) => e.element.children.length === 0 && e.text() === 'must not be blank')!
    expect(message.isVisible()).toBe(true)
    // The message sits in the form field of the heading.
    expect(message.element.parentElement!.contains(input(cards()[0], 'Heading').element)).toBe(true)
  })

  it('opens the way down to an error in a nested list', async () => {
    const nested = ['w', 'x', 'y', 'z'].map((id) => link(id))
    const { w, cards, state } = await edit(mixed, [...four(), notice('e', 'E', nested)])
    state.errors = { '[4].links[2].label': 'too long' }
    await flushPromises()
    const inner = cards()[4].findAll('[data-test="record-card"]')
    expect(isOpen(cards()[4])).toBe(true)
    expect(inner.map(isOpen)).toEqual([false, false, true, false])
    expect(inner[2].text()).toContain('too long')
    expect(w.text().split('too long')).toHaveLength(2)
  })

  it('keeps an error with its record when the list is reordered or shortened', async () => {
    const { cards, state } = await edit(plain, [link('a'), link('b'), link('c')])
    state.errors = { '[1].label': 'must not be blank' }
    await flushPromises()
    await cards()[1].find('[aria-label="Move down"]').trigger('click')
    expect(cards().map((c) => c.text().includes('must not be blank'))).toEqual([false, false, true])
    await cards()[0].find('[aria-label="Remove"]').trigger('click')
    expect(cards().map((c) => c.text().includes('must not be blank'))).toEqual([false, true])
  })

  it('keeps a nested error with its record when both lists are reordered', async () => {
    const { cards, state } = await edit(mixed, [notice('a', 'A', [link('x'), link('y')]), notice('b', 'B')])
    state.errors = { '[0].links[0].label': 'too long' }
    await flushPromises()
    await cards()[0].findAll('[data-test="record-card"]')[0].find('[aria-label="Move down"]').trigger('click')
    await cards()[0].find('[aria-label="Move down"]').trigger('click')
    const inner = cards().map((c) => [heading(c), c.text().includes('too long')])
    expect(inner).toEqual([
      ['Notice · "B"', false],
      ['Notice · "A"', true],
      ['Author link · "y"', false],
      ['Author link · "x"', true],
    ])
  })

  it('shows an error about the record itself, or about something it does not draw, in the card', async () => {
    const { cards } = await edit(plain, [link('a'), link('b')], { '[0]': 'has the same _id as another record of this item', '[1]._id': 'must be text' })
    expect(cards()[0].text()).toContain('has the same _id as another record of this item')
    expect(cards()[1].text()).toContain('_id: must be text')
  })

  it('shows an error it has no card for under the list', async () => {
    const { w } = await edit(plain, [link('a')], { '[5].label': 'lost' })
    expect(w.text()).toContain('[5].label: lost')
  })
})

describe('nested lists', () => {
  it('draws a repeater inside a card and emits the whole outer list', async () => {
    const { cards, state } = await edit(mixed, [notice('a', 'Hello', [link('x', 'Inner')])])
    const inner = cards()[0].find('[data-test="record-card"] [data-test="record-card"]')
    expect(heading(inner)).toBe('Author link · "Inner"')
    await input(inner, 'Label').setValue('New')
    expect(state.modelValue).toEqual([notice('a', 'Hello', [link('x', 'New')])])
  })

  it('gives an editor inside a record the values of the whole item', async () => {
    const seen: unknown[] = []
    const probe = defineComponent({
      props: ['field', 'modelValue', 'error', 'errors', 'records', 'form'],
      setup: (p) => () => (seen.push(p.form), h('i')),
    })
    registerField('testWholeForm', { component: probe, empty: () => null })
    const withProbe = { probe: { name: 'probe', label: 'Probe', fields: [f('x', 'X', 'testWholeForm')] } }
    const list = f('list', 'List', 'repeater', { records: ['probe'], mixed: false })
    mounted = mount(
      {
        render: () =>
          h(UApp, () =>
            h(EntryForm, {
              fields: [list], sections: [{ label: null, keys: ['list'] }], records: withProbe,
              modelValue: { list: [{ _type: 'probe', _id: 'a', x: null }], layout: 'wide' },
            }),
          ),
      },
      { attachTo: document.body, global: { plugins: [ui] } },
    )
    await flushPromises()
    expect(seen.at(-1)).toMatchObject({ layout: 'wide' })
  })

  it('does not mix up the drags of the two lists', async () => {
    const { cards, state } = await edit(mixed, [notice('a', 'A', [link('x'), link('y')]), notice('b', 'B')])
    const [a, x, y, b] = cards()
    await x.find('[data-test="drag-handle"]').trigger('dragstart')
    await y.trigger('drop')
    expect(state.modelValue).toEqual([notice('a', 'A', [link('y'), link('x')]), notice('b', 'B')])
    await b.find('[data-test="drag-handle"]').trigger('dragstart')
    await a.find('[data-test="record-card"]').trigger('drop')
    expect(state.modelValue.map((r) => r._id)).toEqual(['b', 'a'])
  })
})

describe('records that could not be read', () => {
  const gone = { _type: 'quote', _id: 'g', _unknown: true as const, text: 'Old words' }
  const unreadable = { _type: 'link', _id: 'u', _unknown: true as const, _reason: "tone: 'LOUD' is not one of CALM", label: 'x' }

  it('says why, and offers only to remove them', async () => {
    const { cards, state } = await edit(plain, [gone, unreadable, link('a')])
    expect(cards()[0].text()).toBe('Unknown type quote')
    expect(cards()[1].text()).toContain("Can't be read: tone: 'LOUD' is not one of CALM")
    for (const card of cards().slice(0, 2)) {
      expect(card.findAll('input')).toHaveLength(0)
      expect(card.findAll('button').map((b) => b.attributes('aria-label'))).toEqual(['Remove'])
      expect(card.find('[draggable="true"]').exists()).toBe(false)
    }
    await cards()[0].find('[aria-label="Remove"]').trigger('click')
    expect(state.modelValue).toEqual([unreadable, link('a')])
  })

  it('keeps them unchanged when others are edited and moved', async () => {
    const withoutId = { _type: 'quote', _unknown: true as const, text: 'No id' }
    const { cards, state } = await edit(plain, [gone, withoutId, link('a')])
    await input(cards()[2], 'Label').setValue('b')
    await cards()[2].find('[aria-label="Move up"]').trigger('click')
    expect(state.modelValue).toEqual([gone, { ...link('a'), label: 'b' }, withoutId])
  })

  it('shows an error about one of them', async () => {
    const { cards } = await edit(plain, [gone], { '[0]': "unknown record type 'quote'" })
    expect(cards()[0].text()).toContain("unknown record type 'quote'")
  })
})
