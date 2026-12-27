import { describe, expect, it } from 'vitest'
import { stableKey } from '../src/stableKey'

describe('stableKey', () => {
  it('ignores key order and undefined properties at every level', () => {
    expect(stableKey({ b: 1, a: { d: 2, c: undefined } })).toBe(stableKey({ a: { d: 2 }, b: 1 }))
  })

  it('keeps array order', () => {
    expect(stableKey([1, 2])).not.toBe(stableKey([2, 1]))
  })
})
