import { describe, expect, it } from 'vitest'
import { bookingCutoffLabel } from './booking'

describe('bookingCutoffLabel', () => {
  it.each([
    [30, '30 minutes before departure'],
    [1, '1 minute before departure'],
    [45, '45 minutes before departure'],
    [60, '1 hour before departure'],
    [120, '2 hours before departure'],
    [90, '90 minutes before departure'],
  ])('says a cutoff of %i minutes as "%s"', (minutes, label) => {
    expect(bookingCutoffLabel(minutes)).toBe(label)
  })

  it('says a company without a cutoff takes bookings until the trip leaves', () => {
    expect(bookingCutoffLabel(0)).toBe('at departure')
  })
})
