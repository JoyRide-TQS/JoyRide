import type { TripDetails } from '../types/trip'
import { seatsLabel, vehicleLabel } from './tripFormat'

/** Most seats the tourist can book on this trip now: those left, and at most the limit per person (BR11, BR33). */
export function maxBookableSeats(trip: TripDetails): number {
  return Math.min(trip.seatsLeft, trip.maxSeatsPerPerson)
}

/** Seats times the price per seat, rounded to cents (the backend computes the same total). */
export function totalPrice(trip: TripDetails, seats: number): number {
  return Math.round(trip.price * seats * 100) / 100
}

/** Why the seats cannot go any higher: the limit per person of this vehicle type, or the seats left on the trip. */
export function seatLimitMessage(trip: TripDetails): string {
  if (trip.maxSeatsPerPerson <= trip.seatsLeft) {
    return `For this ${vehicleLabel(trip.vehicleType).toLowerCase()} trip, you can book at most ${seatsLabel(trip.maxSeatsPerPerson)} per person.`
  }
  return `Only ${seatsLabel(trip.seatsLeft)} left on this trip.`
}

/** When the trip's company closes its bookings, for the booking page: "30 minutes before departure" (BR12). */
export function bookingCutoffLabel(cutoffMinutes: number): string {
  if (cutoffMinutes <= 0) return 'at departure'
  if (cutoffMinutes % 60 === 0) {
    const hours = cutoffMinutes / 60
    return `${hours} ${hours === 1 ? 'hour' : 'hours'} before departure`
  }
  return `${cutoffMinutes} ${cutoffMinutes === 1 ? 'minute' : 'minutes'} before departure`
}

/** How long the trip's company holds the seats of an unpaid booking, for the booking page: "15 minutes" (BR15). */
export function paymentHoldLabel(holdMinutes: number): string {
  if (holdMinutes % 60 === 0) {
    const hours = holdMinutes / 60
    return `${hours} ${hours === 1 ? 'hour' : 'hours'}`
  }
  return `${holdMinutes} ${holdMinutes === 1 ? 'minute' : 'minutes'}`
}
