// A copy in which every object has its keys in alphabetical order and no undefined properties. Arrays keep their order.
function sorted(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(sorted)
  if (value !== null && typeof value === 'object') {
    const out: Record<string, unknown> = {}
    for (const key of Object.keys(value).sort()) {
      const v = (value as Record<string, unknown>)[key]
      if (v !== undefined) out[key] = sorted(v)
    }
    return out
  }
  return value
}

/** JSON with object keys sorted at every level and undefined properties dropped, so equal values give equal strings. */
export function stableKey(value: unknown): string {
  return JSON.stringify(sorted(value)) ?? 'undefined'
}
