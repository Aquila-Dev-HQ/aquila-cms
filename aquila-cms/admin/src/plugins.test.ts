import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import * as Vue from 'vue'
import { createApp, defineComponent, h, reactive, resolveComponent } from 'vue'
import { createPinia } from 'pinia'
import UApp from '@nuxt/ui/components/App.vue'
import ui from '@nuxt/ui/vue-plugin'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import type * as Plugin from '../plugin-api'
import { api } from './api/client'
import type * as Api from './api/types'
import EntryForm from './fields/EntryForm.vue'
import { formFromItem, itemRequest } from './fields/form'
import { emptyRecord, newRecordId, recordSummary, recordToRequest } from './fields/records'
import { fieldEditor, fieldEditorFor, fieldOverrides, type FieldEditorProps } from './fields/registry'
import RepeaterField from './fields/RepeaterField.vue'
import AdminLayout from './layouts/AdminLayout.vue'
import { installPluginInterface, loadPlugins, screens } from './plugins'
import { router as adminRouter } from './router'

const Screen = defineComponent({ render: () => h('p', 'A screen from a bundle') })

// A fresh router per test over the admin's real route table, so the paths already taken are the real ones.
let router: Router

beforeEach(() => {
  screens.length = 0
  fieldOverrides.clear()
  router = createRouter({ history: createMemoryHistory(), routes: adminRouter.options.routes })
  installPluginInterface(createApp({}), router)
})

afterEach(() => {
  document.head.innerHTML = ''
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

/** jsdom fetches nothing, so the test plays the browser: it fires load or error on the element added last. */
async function fire(type: 'load' | 'error') {
  ;[...document.head.querySelectorAll('link, script')].at(-1)!.dispatchEvent(new Event(type))
  await flushPromises()
}

/** The URLs of the stylesheets and scripts added so far, in DOM order. */
const requested = () =>
  [...document.head.querySelectorAll('link, script')].map((el) => el.getAttribute('href') ?? el.getAttribute('src'))

describe('registerScreen', () => {
  it('registers a screen as a route under the layout and as a sidebar entry', async () => {
    window.AquilaAdmin.registerScreen({ path: 'demo/things', label: 'Things', component: Screen })

    const match = router.resolve('/demo/things')
    expect(match.matched.map((r) => r.name)).toEqual(['admin', undefined])
    expect(match.matched[1].components?.default).toBe(Screen)

    // The real layout, with the server answering an empty type list.
    vi.stubGlobal('fetch', vi.fn(async () => new Response('[]')))
    const wrapper = mount(AdminLayout, { global: { plugins: [createPinia(), router, ui] } })
    await flushPromises()
    const links = wrapper.findAll('a').map((a) => [a.text(), a.attributes('href')])
    expect(links.slice(-2)).toEqual([
      ['Media', '/media'],
      ['Things', '/demo/things'],
    ])
    wrapper.unmount()
  })

  it('refuses a second screen on a taken path and logs it', () => {
    const error = vi.spyOn(console, 'error').mockImplementation(() => {})
    window.AquilaAdmin.registerScreen({ path: 'demo/things', label: 'Things', component: Screen })
    window.AquilaAdmin.registerScreen({ path: 'demo/things', label: 'Impostor', component: Screen })

    expect(error).toHaveBeenCalledTimes(1)
    expect(error.mock.calls[0][0]).toContain('demo/things')
    expect(screens.length).toBe(1)
    expect(screens[0].label).toBe('Things')
  })

  // The router ignores case and a trailing slash, and ':apiId' matches any one segment.
  it.each(['media', 'Media/', 'login', '', 'types/post', '/demo/things'])(
    "refuses a screen on one of the admin's own paths, or a path with a leading slash: '%s'",
    (path) => {
      const error = vi.spyOn(console, 'error').mockImplementation(() => {})
      const before = router.getRoutes().length
      window.AquilaAdmin.registerScreen({ path, label: 'Mine', component: Screen })

      expect(error).toHaveBeenCalledTimes(1)
      expect(screens.length).toBe(0)
      expect(router.getRoutes().length).toBe(before)
    },
  )
})

describe('loadPlugins', () => {
  it('loads stylesheets and scripts in the order given', async () => {
    const done = loadPlugins(['/a/plugin.css', '/a/plugin.js', '/b/plugin.js'])
    // One at a time: the next one is only asked for once the one before has arrived.
    expect(requested()).toEqual(['/a/plugin.css'])
    expect(document.head.querySelector('link')!.getAttribute('rel')).toBe('stylesheet')
    await fire('load')
    expect(requested()).toEqual(['/a/plugin.css', '/a/plugin.js'])
    await fire('load')
    expect(requested()).toEqual(['/a/plugin.css', '/a/plugin.js', '/b/plugin.js'])
    await fire('load')
    await done
  })

  it('carries on when one script fails to load', async () => {
    const error = vi.spyOn(console, 'error').mockImplementation(() => {})
    const done = loadPlugins(['/a/plugin.js', '/b/plugin.js'])
    await fire('error')
    expect(requested()).toEqual(['/a/plugin.js', '/b/plugin.js'])
    expect(error).toHaveBeenCalledTimes(1)
    expect(String(error.mock.calls[0][0])).toContain('/a/plugin.js')
    await fire('load')
    await done
  })

  it('carries on when a bundle throws while registering', async () => {
    const done = loadPlugins(['/a/plugin.js', '/b/plugin.js'])
    // What /a's script does. The browser logs an uncaught error itself and still fires load; what matters is that
    // nothing is left half-registered.
    expect(() =>
      window.AquilaAdmin.registerScreen({ path: 'a/:broken(', label: 'Broken', component: Screen }),
    ).toThrow()
    await fire('load')
    expect(requested()).toEqual(['/a/plugin.js', '/b/plugin.js'])
    window.AquilaAdmin.registerScreen({ path: 'b/things', label: 'B', component: Screen })
    await fire('load')
    await done

    expect(screens.map((s) => s.label)).toEqual(['B'])
    expect(router.resolve('/b/things').matched.length).toBe(2)
  })
})

const f = (key: string, type: string, options: Api.FieldView['options'] = null) =>
  ({ key, label: key, help: null, type, required: false, listed: false, searchable: false, filterable: false, options }) as Api.FieldView

// A post holds sections, and a section holds links.
const postFields = [f('title', 'text'), f('sections', 'repeater', { records: ['section'], mixed: false })]
const records: Record<string, Api.RecordView> = {
  section: { name: 'section', label: 'Section', fields: [f('heading', 'text'), f('links', 'repeater', { records: ['link'], mixed: false })] },
  link: { name: 'link', label: 'Link', fields: [f('label', 'text'), f('icon', 'media')] },
}
const link = (id: string, icon: unknown = null) => ({ _type: 'link', _id: id, label: id, icon })
const post = () => ({ title: 'Hello', sections: [{ _type: 'section', _id: 's1', heading: 'One', links: [link('l1')] }] })

describe('registerFieldEditor', () => {
  let mounted: VueWrapper | undefined
  afterEach(() => mounted?.unmount())

  /** An editor as a bundle writes one. It declares all the props, and notes what it was given each time it is drawn. */
  function probe() {
    const seen: Plugin.FieldEditorProps[] = []
    const component = defineComponent({
      props: ['field', 'modelValue', 'error', 'errors', 'records', 'form', 'record'],
      emits: ['update:modelValue'],
      setup: (props, { emit }) => () => (
        seen.push({ ...props } as unknown as Plugin.FieldEditorProps),
        h('button', { 'data-test': 'probe', onClick: () => emit('update:modelValue', 'from the probe') })
      ),
    })
    return { seen, component, def: { component, empty: () => [] } }
  }

  /** Draws the form of an item in a parent that feeds each change back, as the edit page does. */
  function draw(typeApiId: string, modelValue: Record<string, unknown> = post()) {
    const state = reactive({ modelValue })
    mounted = mount(
      {
        render: () =>
          h(UApp, () =>
            h(EntryForm, {
              typeApiId, fields: postFields, sections: [{ label: null, keys: ['title', 'sections'] }], records,
              modelValue: state.modelValue, 'onUpdate:modelValue': (v: Record<string, unknown>) => (state.modelValue = v),
            }),
          ),
      },
      { attachTo: document.body, global: { plugins: [ui] } },
    )
    return { w: mounted, state }
  }

  it('replaces the editor of a field for that content type only', async () => {
    const { def, seen } = probe()
    window.AquilaAdmin.registerFieldEditor('post', 'sections', def)

    const { w, state } = draw('post')
    expect(w.findAll('[data-test="probe"]')).toHaveLength(1)
    expect(w.find('[data-test="record-card"]').exists()).toBe(false)
    expect(seen.at(-1)).toMatchObject({ field: postFields[1], modelValue: post().sections, records, form: post() })
    expect(seen.at(-1)!.record).toBeUndefined()
    // All its props are declared, so none ends up in the page as an attribute.
    expect(w.find('[data-test="probe"]').attributes()).toEqual({ 'data-test': 'probe' })
    await w.find('[data-test="probe"]').trigger('click')
    expect(state.modelValue).toEqual({ title: 'Hello', sections: 'from the probe' })
    w.unmount()

    const other = draw('event').w
    expect(other.find('[data-test="probe"]').exists()).toBe(false)
    expect(other.findAll('[data-test="record-card"]')).toHaveLength(2)
  })

  it('replaces the editor of a field inside records, and the list around it keeps the default one', async () => {
    const { def, seen } = probe()
    window.AquilaAdmin.registerFieldEditor('post', 'sections.links', def)

    const { w, state } = draw('post')
    expect(w.findAll('[data-test="record-card"]')).toHaveLength(1)
    expect(w.findAll('[data-test="record-card"] [data-test="probe"]')).toHaveLength(1)
    // It sees the record it is in beside the whole item.
    expect(seen.at(-1)).toMatchObject({ modelValue: [link('l1')], record: post().sections[0], form: post() })

    // Both stay current while the user types beside it, and neither can be changed through the prop.
    await w.findAll('input')[1].setValue('Changed')
    expect(seen.at(-1)!.record).toMatchObject({ _type: 'section', _id: 's1', heading: 'Changed' })
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    ;(seen.at(-1)!.record as Record<string, unknown>).heading = 'Sneaked in'
    expect(warn).toHaveBeenCalled()
    expect(state.modelValue).toMatchObject({ sections: [{ heading: 'Changed' }] })
  })

  it('finds the editor of a nested field, and passes changes on, when a bundle wraps the default list', async () => {
    const { def } = probe()
    const wrapper = defineComponent({
      props: ['field', 'modelValue', 'error', 'errors', 'records', 'form', 'record'],
      emits: ['update:modelValue'],
      setup: (props, { emit }) => () =>
        h('div', [
          h('p', 'Wrapped'),
          h(window.AquilaAdmin.components.RepeaterField, { ...props, 'onUpdate:modelValue': (v: unknown) => emit('update:modelValue', v) } as never),
        ]),
    })
    window.AquilaAdmin.registerFieldEditor('post', 'sections', { component: wrapper, empty: () => [] })
    window.AquilaAdmin.registerFieldEditor('post', 'sections.links', def)
    const { w, state } = draw('post')
    expect(w.text()).toContain('Wrapped')
    expect(w.findAll('[data-test="record-card"] [data-test="probe"]')).toHaveLength(1)

    await w.findAll('input')[1].setValue('Changed')
    expect(state.modelValue).toEqual({ title: 'Hello', sections: [{ ...post().sections[0], heading: 'Changed' }] })
  })

  it('refuses a second editor for the same field and logs it', () => {
    const error = vi.spyOn(console, 'error').mockImplementation(() => {})
    const first = probe().def
    window.AquilaAdmin.registerFieldEditor('post', 'sections', first)
    window.AquilaAdmin.registerFieldEditor('post', 'sections', probe().def)
    expect(error).toHaveBeenCalledTimes(1)
    expect(error.mock.calls[0][0]).toContain('"sections" of "post"')
    expect(fieldEditorFor('post', 'sections', 'repeater').component).toBe(first.component)

    // The same path in another type, or another path in this one, is a different field.
    window.AquilaAdmin.registerFieldEditor('event', 'sections', probe().def)
    window.AquilaAdmin.registerFieldEditor('post', 'sections.links', probe().def)
    expect(error).toHaveBeenCalledTimes(1)
  })

  it('uses the empty value and the conversion of the editor, at any depth', async () => {
    const { component } = probe()
    window.AquilaAdmin.registerFieldEditor('post', 'title', { component, empty: () => 'No title', toRequest: (v) => `sent ${v}` })
    window.AquilaAdmin.registerFieldEditor('post', 'sections.links', {
      component,
      empty: () => ['nothing yet'],
      toRequest: (v, field, _records, place) => [field.key, place, v],
    })

    expect(formFromItem(postFields, undefined, 'post')).toEqual({ title: 'No title', sections: [] })
    expect(formFromItem(postFields, undefined, 'event')).toEqual({ title: '', sections: [] })
    expect(itemRequest(postFields, post(), '', records, 'post').data).toEqual({
      title: 'sent Hello',
      sections: [{ _type: 'section', _id: 's1', heading: 'One', links: ['links', { typeApiId: 'post', path: 'sections.links' }, [link('l1')]] }],
    })
    expect(itemRequest(postFields, post(), '', records, 'event').data).toEqual(post())

    const { w, state } = draw('post', { title: '', sections: [] })
    await w.find('[data-test="add"]').trigger('click')
    expect(state.modelValue).toMatchObject({ sections: [{ _type: 'section', heading: '', links: ['nothing yet'] }] })
  })

  it("converts as the field's kind does when the editor brings no conversion", () => {
    window.AquilaAdmin.registerFieldEditor('post', 'sections', probe().def)
    const form = { title: 'x', sections: [{ _type: 'section', _id: 's1', heading: 'One', links: [link('l1', { id: 7 })] }] }
    expect(itemRequest(postFields, form, '', records, 'post').data).toEqual({
      title: 'x',
      sections: [{ _type: 'section', _id: 's1', heading: 'One', links: [link('l1', 7)] }],
    })
  })

  it('falls back to the editor of the kind', () => {
    expect(fieldEditorFor('post', 'title', 'text')).toBe(fieldEditor('text'))
  })
})

describe('installPluginInterface', () => {
  it('still offers all of version 1', () => {
    expect(window.AquilaAdmin.vue).toBe(Vue)
    expect(window.AquilaAdmin.api).toBe(api)
    window.AquilaAdmin.registerScreen({ path: 'demo/things', label: 'Things', icon: 'i-lucide-box', component: Screen })
    expect(screens.map((s) => s.label)).toEqual(['Things'])
    expect(router.resolve('/demo/things').matched[1].components?.default).toBe(Screen)
  })

  it('exposes version 2: the form, the list editor and the record helpers', () => {
    expect(window.AquilaAdmin.version).toBe(2)
    expect(window.AquilaAdmin.registerFieldEditor).toBeTypeOf('function')
    expect(window.AquilaAdmin.components).toEqual({ EntryForm, RepeaterField })
    expect(window.AquilaAdmin.records).toEqual({ emptyRecord, recordToRequest, recordSummary, newRecordId })
  })

  it('registers the offered components globally, so a bundle template can name them', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const names = ['UTable', 'UCard', 'UBadge', 'UButton', 'UAlert', 'UModal', 'UDropdownMenu', 'UFormField', 'UInput', 'USelect', 'UIcon']
    const host = document.createElement('div')
    const app = createApp({
      render: () => h(UApp, () => names.map((name) => h('div', { id: name }, [h(resolveComponent(name) as Vue.Component, { name: 'i-lucide-x' })]))),
    }).use(ui)
    installPluginInterface(app, router)
    app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: Screen }] })).mount(host)
    await flushPromises()
    for (const name of names) expect(app.component(name), name).toBeDefined()
    expect(host.querySelector('#UInput input')).not.toBeNull()
    expect(host.querySelector('#UIcon svg')).not.toBeNull()
    expect(warn).not.toHaveBeenCalled()
    app.unmount()
  })

  // plugin-api.d.ts repeats these types, because a module copies that one file. Checked by vue-tsc, not at runtime.
  it('describes the same shapes as the admin itself', () => {
    type Same<A, B> = [A] extends [B] ? ([B] extends [A] ? true : false) : false
    const same: [
      Same<Plugin.FieldView, Api.FieldView>,
      Same<Plugin.RecordView, Api.RecordView>,
      Same<Plugin.RecordValue, Api.RecordValue>,
      Same<Plugin.SectionView, Api.SectionView>,
      Same<Required<Plugin.FieldEditorProps>, Required<FieldEditorProps>>,
      Plugin.EntryFormProps extends InstanceType<typeof EntryForm>['$props'] ? true : false,
    ] = [true, true, true, true, true, true]
    expect(same).not.toContain(false)
  })
})
