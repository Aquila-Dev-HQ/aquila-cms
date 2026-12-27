import { _api } from '@iconify/vue'

// Nuxt UI renders icons with Iconify. Icons we use are bundled at build time (@iconify-json/lucide), but for a
// name that is NOT bundled Iconify would fall back to its public API (api.iconify.design). The admin app may only
// talk to the site's own /cms/**, so take away the fetch function Iconify uses for its API: with none set, an
// unknown icon simply stays blank and no request is made, whichever host is configured.
export function disableIconifyApi(): void {
  _api.setFetch(undefined as unknown as typeof fetch)
}
