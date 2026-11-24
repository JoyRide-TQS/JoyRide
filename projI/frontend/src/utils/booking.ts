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
