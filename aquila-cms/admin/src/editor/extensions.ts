import type { StarterKitOptions } from '@tiptap/starter-kit'
import CodeBlock from '@tiptap/extension-code-block'
import OrderedList from '@tiptap/extension-ordered-list'
import HorizontalRule from '@tiptap/extension-horizontal-rule'
import Link from '@tiptap/extension-link'
import { isAllowedHref } from './allowlist'
import { CmsImage } from './CmsImage'

/**
 * StarterKit options for UEditor. Everything whose HTML is not in ALLOWED is switched off or
 * replaced below; the drift test checks the real output.
 */
export const starterKit: Partial<StarterKitOptions> = {
  heading: { levels: [2, 3, 4] },
  // Link, code block and ordered list are replaced by CmsLink, CmsCodeBlock and CmsOrderedList below, because their stock
  // versions also keep target/rel/class, language class, start/type (read from pasted HTML) and the sanitiser strips those.
  link: false,
  codeBlock: false,
  orderedList: false,
}

/** The stock link, but with href as its only attribute, which is all the sanitiser keeps on <a>. */
const CmsLink = Link.extend({
  addAttributes() {
    return { href: { default: null } }
  },
}).configure({
  openOnClick: false,
  autolink: true,
  isAllowedUri: (url) => isAllowedHref(url),
  HTMLAttributes: { target: null, rel: null },
})

/** A code block without the language class: the sanitiser has no class attribute. */
const CmsCodeBlock = CodeBlock.extend({
  addAttributes() {
    return {}
  },
})

// UEditor wraps horizontal rules in <div data-type="horizontalRule">, and the sanitiser has no div.
// An extension with the same name later in the list replaces it with a bare <hr>.
const PlainHorizontalRule = HorizontalRule.extend({
  renderHTML() {
    return ['hr']
  },
})

// The stock ordered list keeps start and type (also from style="list-style-type"), and the sanitiser has
// no ol attributes, so numbering would silently change on save.
const CmsOrderedList = OrderedList.extend({
  addAttributes() {
    return {}
  },
})

// Checked against the other StarterKit nodes and marks: only heading (level, rendered as the tag), link
// and code block carried attributes that reach the HTML, and those are handled above.
/** What RichTextField adds to the StarterKit: the library image, and the replacements for what is switched off. */
export const cmsExtensions = [CmsImage, CmsLink, CmsCodeBlock, CmsOrderedList, PlainHorizontalRule]
