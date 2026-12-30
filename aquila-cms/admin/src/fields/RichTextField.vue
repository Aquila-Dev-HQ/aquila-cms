<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { Editor } from '@tiptap/core'
import { isAllowedHref } from '../editor/allowlist'
import { cmsExtensions, starterKit } from '../editor/extensions'
import { adminMediaSrc } from '../media/mediaPath'
import { useMediaPicker } from '../media/useMediaPicker'
import type { FieldEditorProps } from './registry'

// richText: HTML limited to what the server's RichTextSanitizer keeps (see src/editor/allowlist.ts).
const props = defineProps<FieldEditorProps>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()
const { pick } = useMediaPicker()

// The toolbar: groups of buttons, in order. An entry with a `slot` is drawn by this component, in the template of
// that name below.
const items = [
  [
    { kind: 'mark', mark: 'bold', icon: 'i-lucide-bold', tooltip: { text: 'Bold' } },
    { kind: 'mark', mark: 'italic', icon: 'i-lucide-italic', tooltip: { text: 'Italic' } },
    { kind: 'mark', mark: 'underline', icon: 'i-lucide-underline', tooltip: { text: 'Underline' } },
    { kind: 'mark', mark: 'strike', icon: 'i-lucide-strikethrough', tooltip: { text: 'Strikethrough' } },
    { kind: 'mark', mark: 'code', icon: 'i-lucide-code', tooltip: { text: 'Inline code' } },
  ],
  [
    { kind: 'paragraph', icon: 'i-lucide-pilcrow', tooltip: { text: 'Paragraph' } },
    { kind: 'heading', level: 2, icon: 'i-lucide-heading-2', tooltip: { text: 'Heading 2' } },
    { kind: 'heading', level: 3, icon: 'i-lucide-heading-3', tooltip: { text: 'Heading 3' } },
    { kind: 'heading', level: 4, icon: 'i-lucide-heading-4', tooltip: { text: 'Heading 4' } },
  ],
  [
    { kind: 'bulletList', icon: 'i-lucide-list', tooltip: { text: 'Bullet list' } },
    { kind: 'orderedList', icon: 'i-lucide-list-ordered', tooltip: { text: 'Numbered list' } },
  ],
  [
    { kind: 'blockquote', icon: 'i-lucide-text-quote', tooltip: { text: 'Quote' } },
    { kind: 'codeBlock', icon: 'i-lucide-square-code', tooltip: { text: 'Code block' } },
    { kind: 'horizontalRule', icon: 'i-lucide-separator-horizontal', tooltip: { text: 'Horizontal rule' } },
  ],
  [
    { slot: 'link' },
    { slot: 'image' },
  ],
  [
    { kind: 'undo', icon: 'i-lucide-undo', tooltip: { text: 'Undo' } },
    { kind: 'redo', icon: 'i-lucide-redo', tooltip: { text: 'Redo' } },
  ],
]

// Opens the shared media picker and inserts the chosen item (a toolbar handler cannot await the picker).
async function insertImage(editor: Editor) {
  const picked = await pick({ multiple: false })
  const media = picked?.[0]
  if (!media) return
  editor.chain().focus().insertCmsImage({ mediaId: media.id, src: adminMediaSrc(media.url), alt: media.altText ?? '' }).run()
}

// The link popover: whether it is open, the address being typed, and the message when the address is refused.
const linkOpen = ref(false)
const linkHref = ref('')
const linkError = ref('')
const LINK_HINT = 'Only http, https, mailto or /site-paths'

// The popover opens: start from the address of the link the cursor is in, if it is in one.
function openLink(editor: Editor) {
  linkHref.value = editor.getAttributes('link').href ?? ''
  linkError.value = ''
}

// Puts the link on the selection, or changes the whole link the cursor is in. An empty address removes the link.
function applyLink(editor: Editor) {
  const href = linkHref.value.trim()
  if (!href) return removeLink(editor)
  if (!isAllowedHref(href)) {
    linkError.value = LINK_HINT
    return
  }
  editor.chain().focus().extendMarkRange('link').setLink({ href }).run()
  linkOpen.value = false
}

function removeLink(editor: Editor) {
  editor.chain().focus().extendMarkRange('link').unsetLink().run()
  linkOpen.value = false
}

// The value as the editor takes it: anything that is not a string counts as empty.
const content = computed(() => (typeof props.modelValue === 'string' ? props.modelValue : ''))

// When modelValue changes from outside (the page refilled the form after a save), UEditor calls setContent, which
// makes Tiptap emit an update with its own re-serialised HTML. That is not a user edit, so it must not reach the
// form (it would mark a just-saved entry as having unsaved changes). This watcher is created before UEditor's own,
// so it runs first in the same flush and the flag is cleared after that flush ('post').
let settingFromModel = false
watch(content, () => (settingFromModel = true))
watch(content, () => (settingFromModel = false), { flush: 'post' })
function onEditorUpdate(value: unknown) {
  if (settingFromModel) return
  emit('update:modelValue', String(value ?? ''))
}
</script>

<template>
  <div class="rounded-md border border-default" :class="{ 'border-error': error }">
    <UEditor
      v-slot="{ editor }"
      :model-value="content"
      content-type="html"
      :starter-kit="starterKit"
      :extensions="cmsExtensions"
      :image="false"
      :mention="false"
      :ui="{ base: 'prose prose-sm dark:prose-invert max-w-none min-h-40 p-3 outline-none' }"
      @update:model-value="onEditorUpdate"
    >
      <UEditorToolbar :editor="editor" :items="items" class="border-b border-default p-1 overflow-x-auto">
        <template #image>
          <UButton
            icon="i-lucide-image"
            label="Insert image"
            color="neutral"
            variant="ghost"
            size="sm"
            data-test="insert-image"
            @click="insertImage(editor)"
          />
        </template>
        <template #link>
          <UPopover v-model:open="linkOpen" @update:open="(o: boolean) => o && openLink(editor)">
            <UButton
              icon="i-lucide-link"
              color="neutral"
              variant="ghost"
              size="sm"
              aria-label="Link"
              data-test="link"
              :active="editor.isActive('link')"
              active-color="primary"
              active-variant="soft"
            />
            <template #content>
              <form class="flex flex-col gap-2 p-3 w-72" @submit.prevent="applyLink(editor)">
                <UInput v-model="linkHref" placeholder="https://… or /about" data-test="link-href" autofocus />
                <p v-if="linkError" class="text-sm text-error" data-test="link-error">{{ linkError }}</p>
                <div class="flex gap-2 justify-end">
                  <UButton v-if="editor.isActive('link')" color="neutral" variant="ghost" label="Remove" @click="removeLink(editor)" />
                  <UButton type="submit" label="Apply" data-test="link-apply" />
                </div>
              </form>
            </template>
          </UPopover>
        </template>
      </UEditorToolbar>
    </UEditor>
  </div>
</template>
