import type { Vehicle } from '../types/operator'

/** How often the vehicles page asks again: the telemetry keeps changing energy levels, positions and faults. */
export const VEHICLES_REFRESH_MS = 30_000
/** How often while a vehicle waits for its first reading, so its telemetry shows as soon as the simulator sends it. */
export const AWAITING_TELEMETRY_REFRESH_MS = 5_000

/** A vehicle in the fleet that has never reported: the simulator is about to start sending its telemetry (SCRUM-429). */
export function awaitsTelemetry(vehicle: Vehicle): boolean {
  return vehicle.state !== 'RETIRED' && vehicle.lastTelemetryAt === null
}

/** The vehicles page's refresh interval for the vehicles it last got; none yet means the normal one. */
export function vehiclesRefreshInterval(vehicles: Vehicle[] | undefined): number {
  return vehicles?.some(awaitsTelemetry) ? AWAITING_TELEMETRY_REFRESH_MS : VEHICLES_REFRESH_MS
}
