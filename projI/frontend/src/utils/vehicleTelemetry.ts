import type { Vehicle } from '../types/operator'

/** How often the vehicles page asks again: the telemetry keeps changing energy levels, positions and faults. */
export const VEHICLES_REFRESH_MS = 30_000
/** How often while a vehicle waits for its first reading, so its telemetry shows as soon as the simulator sends it. */
export const AWAITING_TELEMETRY_REFRESH_MS = 5_000
/** How often while a vehicle is out on a trip: it unlocks, moves along the route and drains its energy. */
export const IN_USE_REFRESH_MS = 10_000

/** A vehicle in the fleet that has never reported: the simulator is about to start sending its telemetry (SCRUM-429). */
export function awaitsTelemetry(vehicle: Vehicle): boolean {
  return vehicle.state !== 'RETIRED' && vehicle.lastTelemetryAt === null
}

/** The vehicles page's refresh interval for the vehicles it last got; none yet means the normal one. */
export function vehiclesRefreshInterval(vehicles: Vehicle[] | undefined): number {
  if (vehicles?.some(awaitsTelemetry)) return AWAITING_TELEMETRY_REFRESH_MS
  if (vehicles?.some((vehicle) => vehicle.state === 'IN_USE')) return IN_USE_REFRESH_MS
  return VEHICLES_REFRESH_MS
}
