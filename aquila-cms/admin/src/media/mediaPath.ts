/**
 * The root-relative /cms/media/... path of a library URL, or null for anything else. The server may send
 * an absolute URL (aquila.cms.public-base-url); the admin only ever talks to its own origin, so it keeps the path.
 */
export function mediaPath(url: string | null | undefined): string | null {
  if (!url) return null
  try {
    const { pathname } = new URL(url, window.location.origin)
    return pathname.startsWith('/cms/media/') ? pathname : null
  } catch {
    return null
  }
}

/** What the admin should load for a media URL: its own-origin path when it is a library URL. */
export const adminMediaSrc = (url: string): string => mediaPath(url) ?? url
