# @aquila-cms/client

Fetch functions and Vue 3 composables for the public API of [Aquila CMS](https://docs.aquila-cms.dev), for a site's
own Vue front end.

## Install

```
npm install @aquila-cms/client
```

The package needs Vue 3.5 or newer, which your site provides. It is written in TypeScript and brings its own types.

## Use

```vue
<script setup lang="ts">
import { useEntries } from '@aquila-cms/client'

interface Article {
  title: string | null
}

const { data: articles, loading, error } = useEntries<Article>('article')
</script>
```

How to set up a front end, read lists and single items, type the data, show media, rich text and links, handle
errors, filter, and where the front end runs: [Showing content](https://docs.aquila-cms.dev/basics/showing-content).

## Working on this library

To try a change in a site before it is released, link the package from a checkout of `aquila-cms`: `"@aquila-cms/client": "file:../aquila-cms/aquila-cms/client"`, after `mvn install` in the checkout. A linked install needs the two settings below.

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
