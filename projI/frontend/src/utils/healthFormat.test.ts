import { describe, expect, it } from 'vitest'
import { ago, percentile95, span } from './healthFormat'

describe('healthFormat', () => {
  it.each([
    [400, '0 s'],
    [40_000, '40 s'],
    [38 * 60_000, '38 min'],
    [2 * 3_600_000, '2 h'],
    [2 * 3_600_000 + 5 * 60_000, '2 h 5 min'],
    [3 * 86_400_000, '3 d'],
    [3 * 86_400_000 + 4 * 3_600_000, '3 d 4 h'],
  ])('writes %i ms as %s', (ms, text) => {
    expect(span(ms)).toBe(text)
  })

  it('says how long ago, or just now', () => {
    const now = Date.parse('2026-12-01T10:00:05Z')

    expect(ago('2026-12-01T10:00:00Z', now)).toBe('5 s ago')
    expect(ago('2026-12-01T10:00:05Z', now)).toBe('just now')
    expect(ago('2026-12-01T10:00:09Z', now)).toBe('just now')
  })

  /** The scale of a sparkline stops at it, so one spike does not flatten the rest. */
  it('finds the value below which 95% are', () => {
    const steady = Array.from({ length: 99 }, () => 10)

    expect(percentile95([...steady, 110])).toBe(10)
    expect(percentile95([1, 2, 3, 4])).toBe(4)
    expect(percentile95([])).toBe(0)
  })
})
