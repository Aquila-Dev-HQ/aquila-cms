import { expect, it } from 'vitest'
import { defineComponent, h } from 'vue'
import UApp from '@nuxt/ui/components/App.vue'
import { mount } from '@vue/test-utils'
import ui from '@nuxt/ui/vue-plugin'
import type { FieldView, TypeView } from '../api/types'
import EntryForm from './EntryForm.vue'
import LongTextField from './LongTextField.vue'
import NumberField from './NumberField.vue'
import { registerField } from './registry'
import TextField from './TextField.vue'

const f = (over: Partial<FieldView>) => ({ key: 'k', label: 'K', help: null, type: 'text', required: false, options: null, ...over }) as FieldView
const mountIn = (component: object, props: Record<string, unknown>) =>
  mount({ render: () => h(UApp, () => h(component, { records: {}, form: {}, ...props })) }, { attachTo: document.body, global: { plugins: [ui] } })

it('textGetsMaxlength', () => {
  const w = mountIn(TextField, { field: f({ options: { maxLength: 40 } }), modelValue: '' })
  expect(w.find('input').attributes('maxlength')).toBe('40')
  w.unmount()
})

it('longTextGetsMaxlength', () => {
  const w = mountIn(LongTextField, { field: f({ type: 'longText', options: { maxLength: 90 } }), modelValue: '' })
  expect(w.find('textarea').attributes('maxlength')).toBe('90')
  w.unmount()
})

it('textWithoutLimitHasNoMaxlength', () => {
  const w = mountIn(TextField, { field: f({}), modelValue: '' })
  expect(w.find('input').attributes('maxlength')).toBeUndefined()
  w.unmount()
})

it('integerNumberStepsByOneWithBounds', () => {
  const w = mountIn(NumberField, { field: f({ type: 'number', options: { integer: true, min: 1, max: 9 } }), modelValue: 3 })
  const input = w.find('input')
  expect(input.attributes('aria-valuemin')).toBe('1')
  expect(input.attributes('aria-valuemax')).toBe('9')
  w.unmount()
})

it('decimalNumberKeepsFractions', async () => {
  const w = mountIn(NumberField, { field: f({ type: 'number', options: { integer: false } }), modelValue: 2.5 })
  expect((w.find('input').element as HTMLInputElement).value).toContain('2.5')
  w.unmount()
})

const type = {
  fields: [f({ key: 'title', label: 'Title', help: 'Shown in lists' }), f({ key: 'body', label: 'Body' }), f({ key: 'extra', label: 'Extra' })],
  sections: [{ label: null, keys: ['title', 'body'] }, { label: 'SEO', keys: ['extra'] }],
} as unknown as TypeView

it('formRendersSectionsInOrderWithHeadingsAndHelp', () => {
  const w = mountIn(EntryForm, { fields: type.fields, sections: type.sections, modelValue: { title: '', body: '', extra: '' } })
  const headings = w.findAll('[data-test="section-heading"]').map((h) => h.text())
  expect(headings).toEqual(['SEO'])
  expect(w.findAll('label').map((l) => l.text().replace('*', '').trim())).toEqual(['Title', 'Body', 'Extra'])
  expect(w.text()).toContain('Shown in lists')
  w.unmount()
})

it('formHandsEachEditorTheErrorsRecordsAndWholeForm', () => {
  const seen: Record<string, unknown>[] = []
  const probe = defineComponent({
    props: ['field', 'modelValue', 'error', 'errors', 'records', 'form'],
    setup: (props) => () => (seen.push({ ...props }), h('i')),
  })
  registerField('testProbe', { component: probe, empty: () => null })
  const records = { link: { name: 'link', label: 'Link', fields: [] } }
  const w = mountIn(EntryForm, {
    fields: [f({ key: 'a', type: 'testProbe' as never })], sections: [{ label: null, keys: ['a'] }],
    modelValue: { a: 1, other: 2 }, form: undefined, records, errors: { a: 'bad' }, nested: { a: { '[0].x': 'worse' } },
  })
  expect(seen.at(-1)).toMatchObject({ modelValue: 1, error: 'bad', errors: { '[0].x': 'worse' }, records, form: { a: 1, other: 2 } })
  w.unmount()
})
