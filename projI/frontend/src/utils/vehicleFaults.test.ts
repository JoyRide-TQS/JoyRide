import { describe, expect, it } from 'vitest'
import { faultBadge, faultName, hasFault } from './vehicleFaults'

describe('faultName', () => {
  it.each([
    ['FLAT_TIRE', 'Flat tyre'],
    ['BRAKE_WEAR', 'Brake wear'],
    ['BATTERY_OVERHEAT', 'Battery overheat'],
  ])('names the simulator fault %s "%s"', (code, name) => {
    expect(faultName(code)).toBe(name)
  })

  it('names an unknown fault from its own words', () => {
    expect(faultName('DOOR_JAMMED')).toBe('Door jammed')
  })
})

describe('faultBadge', () => {
  it('shows a critical fault as an error', () => {
    expect(faultBadge('CRITICAL')).toContain('bg-red-50')
  })

  it('shows a fault whose severity is not known yet like a warning', () => {
    expect(faultBadge(null)).toBe(faultBadge('WARNING'))
  })

  it('shows an informative fault as neutral', () => {
    expect(faultBadge('INFO')).toContain('bg-gray-50')
  })
})

describe('hasFault', () => {
  it('is true only when the vehicle reports a fault', () => {
    expect(hasFault({ faultCode: 'FLAT_TIRE' })).toBe(true)
    expect(hasFault({ faultCode: null })).toBe(false)
  })
})
