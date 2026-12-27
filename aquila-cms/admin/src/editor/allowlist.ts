/**
 * What the server keeps when it saves rich text. Copied from RichTextSanitizer in the CMS's Java code
 * (aquila-cms/src/main/java/dev/aquilacms/cms/service/RichTextSanitizer.java): its SAFELIST tags and
 * attributes, and its isAllowedHref. The editor must never produce anything outside this list, or
 * the server would silently strip it on save. drift.test.ts fails if the tag lists diverge.
 */
export const ALLOWED: Record<string, string[]> = {
  p: [],
  h2: [],
  h3: [],
  h4: [],
  strong: [],
  em: [],
  u: [],
  s: [],
  a: ['href'],
  ul: [],
  ol: [],
  li: [],
  blockquote: [],
  code: [],
  pre: [],
  br: [],
  hr: [],
  // The server rebuilds src from data-cms-media, so the editor may send any src.
  img: ['data-cms-media', 'alt', 'src'],
}

/** Same rule as RichTextSanitizer.isAllowedHref: http, https, mailto, or a root path that is not protocol-relative. */
export function isAllowedHref(href: string): boolean {
  // Browsers drop control characters in URLs and read "\" as "/", so judge the normalised form.
  // eslint-disable-next-line no-control-regex
  const h = href.replace(/[\u0000-\u001f\u007f]/g, '').trim().replace(/\\/g, '/')
  if (h.startsWith('/')) return !h.startsWith('//')
  const lower = h.toLowerCase()
  return lower.startsWith('http://') || lower.startsWith('https://') || lower.startsWith('mailto:')
}
