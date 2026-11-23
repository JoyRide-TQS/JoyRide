import type { Driver, DriverInput } from '../types/operator'
import { api } from './apiClient'

/** Query keys of the operator's drivers, for TanStack Query. */
export const driverKeys = {
  all: ['drivers'] as const,
}

/** GET /api/v1/drivers: the drivers of the operator's company, sorted by last name, then first name (SCRUM-53). */
export function listDrivers(signal?: AbortSignal): Promise<Driver[]> {
  return api.get<Driver[]>('/api/v1/drivers', signal)
}

/** POST /api/v1/drivers: registers a driver in the operator's company; no account is created for them. */
export function registerDriver(driver: DriverInput): Promise<Driver> {
  return api.post<Driver>('/api/v1/drivers', driver)
}
