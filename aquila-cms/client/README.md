# @aquila/cms-client

Fetch functions and Vue 3 composables for the Aquila CMS public API.

## Install

```
npm install @aquila/cms-client
```

The package needs Vue 3.5 or newer, which your site provides. It is written in TypeScript and brings its own types.

## No setup needed

The client talks to `/cms/api` on the same origin. Nothing to configure when your site is served by the same Spring Boot app as the CMS.

For a CMS on another origin, call this once (for example in `main.ts`):

```ts
import { configureCms } from '@aquila/cms-client'

configureCms({ baseUrl: 'https://example.com/cms/api' })
```

and set `aquila.cms.cors.allowed-origins` on the server. A trailing slash on `baseUrl` is ignored. `createCmsClient({ baseUrl })` returns an independent `{ listEntries, getEntry, getType }` for a second backend (the composables always use the default).

Outside a browser, in Node or in a test, there is no origin to start from: call `configureCms` with a full address there too.

## useEntries and useEntry

```ts
const page = computed(() => Number(route.query.page ?? 1))
const { data: posts, total, loading, error, refresh } = useEntries<Post>('blog-post', () => ({
  limit: 10, offset: (page.value - 1) * 10, sort: '-publishedAt',
}))

const { data: post, loading, error } = useEntry<Post>('blog-post', () => route.params.slug as string)
```

Both accept a plain value, a ref or a getter. They fetch immediately, then whenever the arguments' values change (compared by content, so a getter returning a new but equal object does not refetch). A blank slug makes no request and leaves `data` null.

- While a request is in flight the previous `data` stays, so a paged list does not flash empty.
- On success `data` is set and `error` cleared. On error `error` is set and `data` and `total` become `null`, so a 404 on a new slug never shows the old post.
- A newer request aborts the older one, and only the latest request writes state. Requests in flight are aborted when the component unmounts.
- `refresh()` refetches with the current arguments and resolves when this request finishes or is superseded by a newer one.

## Typing `data`

```ts
interface Post {
  title: string | null
  body: string | null
  cover: CmsMedia | null
}
```

Every field of `data` may be `null` (the API returns `null` for a value that no longer fits the type's schema). Declare each field as `T | null` and handle it. A plain `interface` with no index signature works.

## Media and rich text

A media field holds a `CmsMedia` (`url`, `altText`, `width`, `height`, `mimeType`):

```vue
<img v-if="post.data.cover" :src="post.data.cover.url" :alt="post.data.cover.altText ?? ''"
     :width="post.data.cover.width ?? undefined" :height="post.data.cover.height ?? undefined" />
```

`url` starts at the root of the CMS, such as `/cms/media/1/cover.png`. When the CMS is on another origin, put that origin in front of it.

Rich text is HTML the server has already sanitised, so it can be rendered with `v-html`:

```vue
<div v-if="post.data.body" v-html="post.data.body" />
```

## Links to other items

A `link` field holds the item it points at as a `CmsLink` (`id`, `title`, `slug`), and a `links` field holds an array of them. `slug` is `null` when the target type is not publishable. A link to an item that is not published, or is in the trash, comes out as `null`, and a `links` array leaves such items out, so handle `null`:

```ts
import type { CmsLink } from '@aquila/cms-client'

interface Post {
  title: string | null
  author: CmsLink | null
  related: CmsLink[] | null
}
```

`FieldTypeName` (the `type` of a field in `getType`) includes `'link'`, `'links'` and `'repeater'`; a link's `options.target` is the target type's `apiId`.

## Repeater fields

A `repeater` field holds an array of records, in the order the editor put them. Each record has `_type` (the name of its class), `_id` (stays the same across saves, so it works as a `:key`) and its own fields, with media, links and rich text in the same shapes as above. `CmsRecord` adds the two underscore keys to your own field types:

```ts
import type { CmsMedia, CmsRecord } from '@aquila/cms-client'

type Text = CmsRecord<{ _type: 'text'; heading: string | null }>
type Gallery = CmsRecord<{ _type: 'gallery'; images: CmsMedia[] | null }>

interface Post {
  title: string | null
  sections: (Text | Gallery)[] | null
}
```

```vue
<template v-for="section in post.data.sections ?? []" :key="section._id">
  <h2 v-if="section._type === 'text'">{{ section.heading }}</h2>
  <template v-else>
    <img v-for="image in section.images ?? []" :key="image.id" :src="image.url" :alt="image.altText ?? ''" />
  </template>
</template>
```

A record can hold a repeater of its own. The public API leaves out a record whose class no longer exists or whose stored values no longer fit it, and, as for the item's own fields, a link field whose target type is not public.

`getType` describes the record classes in `records`, by name (`type.records['gallery'].fields`), and a repeater field's `options` are `{ records: string[], mixed: boolean }`: the names it may hold, and whether they can be of several classes.

## Not found and errors

Any non-2xx response throws a `CmsError` with `status`, `detail` and, for 400s, `errors` (field key to message). A network failure is a `CmsError` with `status: 0`. In the composables it appears in `error`:

```vue
<p v-if="error?.status === 404">Post not found</p>
<p v-else-if="error">Couldn't load content</p>
```

`useEntry` on an unknown slug gives `data = null` and `error.status === 404`; `useEntries` on an unknown type gives `error.status === 404`.

## Plain functions

For code outside components (route guards, stores):

```ts
import { listEntries, getEntry, getType } from '@aquila/cms-client'

const { items, total } = await listEntries<Post>('blog-post', { limit: 5 })
const post = await getEntry<Post>('blog-post', 'hello-world', { signal })
const type = await getType('blog-post')
```

Path segments are URL-encoded. An aborted request rethrows the browser's `AbortError`.

## Filters

```ts
useEntries('blog-post', { filters: { category: 'NEWS' } })
```

Filters become query parameters, matched by equality. Any `text`, `longText`, `number`, `boolean`, `date`, `dateTime`, `select`, `tags` or `link` field can be filtered; `richText`, `media`, `mediaList`, `links` and `repeater` fields cannot. A `select` takes the enum constant's name (`NEWS`), a `tags` filter matches items that have that tag, and a `link` filter takes the target item's id (`{ author: 3 }`). An unknown or unsupported key, or a value that does not fit the field, is a 400. A field whose key is `limit`, `offset` or `sort` cannot be filtered on, because the server reads those names as paging.

## Working on this library

To try a change in a site before it is released, link the package from a checkout of `aquila-cms`: `"@aquila/cms-client": "file:../aquila-cms/aquila-cms/client"`, after `mvn install` in the checkout. A linked install needs the two settings below.

In `vite.config.ts`:

```ts
export default defineConfig({
  resolve: { dedupe: ['vue'] },
})
```

Without it the package and your site can load two Vue copies and reactivity silently breaks.

For type checking (`vue-tsc`) also add a `paths` entry to the `compilerOptions` in `tsconfig.json`, so TypeScript
resolves one copy of Vue's types:

```json
"paths": { "vue": ["./node_modules/vue"] }
```
