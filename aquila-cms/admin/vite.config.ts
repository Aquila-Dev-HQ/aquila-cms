import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import ui from '@nuxt/ui/vite'
import { recordBundledPackages } from './scripts/bundled-packages.mjs'

// The app is served by the CMS (the Java code in ../src) at /cms/admin/, so every asset URL must start with that base.
export default defineConfig({
  base: '/cms/admin/',
  plugins: [vue(), ui(), recordBundledPackages('../target/bundled-packages.json')],
  build: {
    // Written straight into the Maven module's classes folder, so the jar picks it up as /META-INF/resources/cms/admin/.
    outDir: '../target/classes/META-INF/resources/cms/admin',
    emptyOutDir: true,
  },
  server: {
    // During `npm run dev` the API and media come from a running host app (e.g. the example site) on port 8080.
    proxy: {
      '/cms/api': 'http://localhost:8080',
      '/cms/media': 'http://localhost:8080',
    },
  },
  // The component tests run in jsdom, a DOM without a browser.
  test: {
    environment: 'jsdom',
  },
})
