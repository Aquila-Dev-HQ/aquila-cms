import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { beforeAll, describe, expect, it } from 'vitest'
import { h, nextTick } from 'vue'
import UApp from '@nuxt/ui/components/App.vue'
import { flushPromises, mount } from '@vue/test-utils'
import ui from '@nuxt/ui/vue-plugin'
import { createMemoryHistory, createRouter } from 'vue-router'
import RichTextField from '../fields/RichTextField.vue'
import type { FieldView } from '../api/types'
import './jsdomLayout'
import { ALLOWED, isAllowedHref } from './allowlist'

import hostile from './fixtures/hostile.html?raw'
const field = { key: 'body', type: 'richText' } as unknown as FieldView

async function mountField(modelValue: string) {
  const w = mount(
    { render: () => h(UApp, () => h(RichTextField, { field, modelValue, records: {}, form: {} })) },
    {
      attachTo: document.body,
      global: { plugins: [ui, createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: { render: () => null } }] })] },
    },
  )
  await flushPromises()
  await nextTick()
  const field_ = w.findComponent(RichTextField)
  const editor = (w.findComponent({ name: 'Editor' }).vm as unknown as { editor: any }).editor
  return { w, editor, field_ }
}

function parse(html: string): Document {
  return new DOMParser().parseFromString(html, 'text/html')
}

/** HTML after the content was loaded through the editor (what the form would save). */
async function loaded(): Promise<string> {
  const { editor } = await mountField(hostile)
  return editor.getHTML()
}

/** HTML after the same content was pasted into an empty editor. */
async function pasted(): Promise<string> {
  const { editor } = await mountField('')
  editor.commands.focus()
  // handlePaste goes through ProseMirror's clipboard parser, which uses the schema's parse rules.
  const event = new Event('paste', { bubbles: true, cancelable: true }) as ClipboardEvent
  Object.defineProperty(event, 'clipboardData', {
    value: { getData: (t: string) => (t === 'text/html' ? hostile : ''), types: ['text/html'], files: [] },
  })
  editor.view.dom.dispatchEvent(event)
  return editor.getHTML()
}

describe.each([
  ['loaded content', loaded],
  ['pasted content', pasted],
])('drift: %s', (_name, produce) => {
  let html: string
  let doc: Document
  beforeAll(async () => {
    html = await produce()
    doc = parse(html)
  })

  it('has real content to check', () => {
    expect(doc.body.textContent).toContain('Quoted')
  })

  it('onlyAllowedTagsAndAttributes', () => {
    for (const el of Array.from(doc.body.querySelectorAll('*'))) {
      const tag = el.tagName.toLowerCase()
      expect(Object.keys(ALLOWED), `tag <${tag}> in ${html}`).toContain(tag)
      for (const attr of Array.from(el.attributes)) {
        expect(ALLOWED[tag], `attribute ${attr.name} on <${tag}> in ${html}`).toContain(attr.name)
      }
    }
  })

  it('keepsWhatServerKeeps', () => {
    for (const sel of ['h2', 'h3', 'h4', 'blockquote', 'pre > code', 'hr', 'strong', 'em', 'u', 's', 'code', 'br', 'ul > li', 'ol > li',
      'a[href="/about"]', 'a[href^="https:"]', 'a[href^="mailto:"]', 'img[data-cms-media="5"][alt="A"]']) {
      expect(doc.querySelector(sel), `${sel} in ${html}`).not.toBeNull()
    }
  })

  it('dropsWhatServerDrops', () => {
    for (const sel of ['a[href^="javascript:"]', 'a[href^="ftp:"]', 'a[href^="//"]', 'img:not([data-cms-media])', 'h1', 'h5', 'table', 'script', 'span']) {
      expect(doc.querySelector(sel), `${sel} in ${html}`).toBeNull()
    }
    expect(doc.querySelector('ol[start], ol[type]'), `ol attributes in ${html}`).toBeNull()
    for (const img of Array.from(doc.querySelectorAll('img'))) {
      const src = img.getAttribute('src')
      expect(src === null || src.startsWith('/cms/media/'), `img src ${src}`).toBe(true)
    }
    expect(Array.from(doc.querySelectorAll('img')).map((i) => i.getAttribute('data-cms-media')).sort()).toEqual(['5', '6', '7'])
    // an absolute same-path src (public-base-url) is kept as the root-relative path; any other host's src is dropped
    expect(doc.querySelector('img[data-cms-media="7"]')?.getAttribute('src')).toBe('/cms/media/7/a.png')
    expect(doc.querySelector('img[data-cms-media="6"]')?.getAttribute('src')).toBeNull()
    expect(html).not.toContain('evil.example')
    expect(html).not.toContain('alert(1)</script')
  })
})

describe('allowlistMatchesSanitizer', () => {
  const java = readFileSync(resolve(__dirname, '../../../src/main/java/dev/aquilacms/cms/service/RichTextSanitizer.java'), 'utf8')

  it('lists the same tags as RichTextSanitizer.addTags', () => {
    const call = /addTags\(([^)]*)\)/.exec(java)
    expect(call, 'addTags(...) not found in RichTextSanitizer.java').not.toBeNull()
    const tags = [...call![1]!.matchAll(/"([a-z0-9]+)"/g)].map((m) => m[1]!)
    expect(tags.length).toBeGreaterThan(0)
    expect(new Set(tags)).toEqual(new Set(Object.keys(ALLOWED)))
  })

  it('lists the same attributes as RichTextSanitizer.addAttributes', () => {
    // Constants such as MEDIA_ATTR are resolved so addAttributes("img", MEDIA_ATTR, "alt") reads as real names.
    const constants = new Map([...java.matchAll(/String (\w+) = "([^"]+)"/g)].map((m) => [m[1]!, m[2]!]))
    const fromJava: Record<string, Set<string>> = {}
    for (const m of java.matchAll(/\.addAttributes\(\s*"([a-z0-9]+)"\s*,([^)]*)\)/g)) {
      const names = m[2]!.split(',').map((t) => t.trim()).filter(Boolean).map((t) => (t.startsWith('"') ? t.slice(1, -1) : constants.get(t)!))
      fromJava[m[1]!] = new Set(names)
    }
    expect(Object.keys(fromJava).length).toBeGreaterThan(0)
    // The editor may also send img src; the server rebuilds it.
    const fromTs = Object.fromEntries(
      Object.entries(ALLOWED).filter(([, a]) => a.length).map(([t, a]) => [t, new Set(a.filter((n) => !(t === 'img' && n === 'src')))]),
    )
    expect(fromTs).toEqual(fromJava)
  })
})

describe('isAllowedHref', () => {
  it.each(['http://a.b', 'https://a.b/x', 'mailto:a@b.c', '/about', '/'])('accepts %s', (u) => expect(isAllowedHref(u)).toBe(true))
  it.each(['javascript:alert(1)', 'ftp://x', '//evil.example', '/\\evil.example', 'about', '', 'jav\tascript:x'])('rejects %s', (u) => expect(isAllowedHref(u)).toBe(false))
})
