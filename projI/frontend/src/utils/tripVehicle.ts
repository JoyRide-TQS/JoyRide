import type { CompanyTrip, Vehicle } from '../types/operator'

/** How often the operator's trip page asks where its vehicle is while the trip runs (SCRUM-432). */
export const TRIP_VEHICLE_REFRESH_MS = 10_000

/** A place on the map. */
export interface Position {
  latitude: number
  longitude: number
}

/** The trip page follows the trip's vehicle only while the trip runs with one. */
export function followsVehicle(trip: CompanyTrip): boolean {
  return trip.state === 'IN_PROGRESS' && trip.vehicleId !== null
}

/**
 * Where the trip's vehicle is now, from the fleet's last telemetry; none while the trip does not run, or if the
 * vehicle is not in the fleet or has not reported a position yet.
 */
export function tripVehiclePosition(trip: CompanyTrip, fleet: Vehicle[] | undefined): Position | undefined {
  if (!followsVehicle(trip)) return undefined
  const vehicle = fleet?.find((candidate) => candidate.id === trip.vehicleId)
  if (vehicle?.latitude == null || vehicle.longitude == null) return undefined
  return { latitude: vehicle.latitude, longitude: vehicle.longitude }
}
