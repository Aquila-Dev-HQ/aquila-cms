import { Node } from '@tiptap/core'
import { mediaPath } from '../media/mediaPath'

/** What `insertCmsImage` takes: the media item's id (written as data-cms-media), and the src and alt to show. */
export interface CmsImageAttrs {
  mediaId: number | string
  src: string
  alt?: string | null
}

// Tells TypeScript about the command this node adds, so that editor.chain().insertCmsImage(...) type-checks.
declare module '@tiptap/core' {
  interface Commands<ReturnType> {
    cmsImage: {
      insertCmsImage: (attrs: CmsImageAttrs) => ReturnType
    }
  }
}

/**
 * An image from the media library. The server keeps an <img> only if it carries data-cms-media with
 * an existing media id, so this node parses only `img[data-cms-media]`. Pasted or dropped images
 * without it match no parse rule and are dropped.
 */
export const CmsImage = Node.create({
  name: 'image',
  group: 'block',
  atom: true,
  draggable: true,

  addAttributes() {
    return {
      mediaId: {
        default: null,
        parseHTML: (el) => el.getAttribute('data-cms-media'),
        renderHTML: (attrs) => ({ 'data-cms-media': attrs.mediaId }),
      },
      // Only the library's own paths are kept (an absolute public-base-url form is cut back to its path), so pasted HTML can't make the editor load another host.
      src: {
        default: null,
        parseHTML: (el) => {
          return mediaPath(el.getAttribute('src'))
        },
      },
      alt: { default: null },
    }
  },

  parseHTML() {
    // Same id rule as the server (RichTextSanitizer.parseId): digits only, 1-18 of them, above zero.
    return [
      {
        tag: 'img[data-cms-media]',
        getAttrs: (el) => {
          const id = (el as HTMLElement).getAttribute('data-cms-media') ?? ''
          return /^[0-9]{1,18}$/.test(id) && Number(id) > 0 ? null : false
        },
      },
    ]
  },

  renderHTML({ HTMLAttributes }) {
    return ['img', HTMLAttributes]
  },

  addCommands() {
    return {
      insertCmsImage:
        ({ mediaId, src, alt }) =>
        ({ commands }) =>
          commands.insertContent({ type: this.name, attrs: { mediaId, src, alt: alt ?? '' } }),
    }
  },
})
