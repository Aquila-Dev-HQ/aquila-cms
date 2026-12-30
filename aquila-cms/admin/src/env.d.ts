/// <reference types="vite/client" />
// Lets TypeScript import a .vue file: each one counts as a component of no particular shape.
declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<object, object, unknown>
  export default component
}
