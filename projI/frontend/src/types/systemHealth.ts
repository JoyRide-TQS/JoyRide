/** The status of a component, from the best to the worst (backend: ComponentStatus). */
export type ComponentStatus = 'UP' | 'DEGRADED' | 'UNKNOWN' | 'DOWN'

/** A component of the platform (backend: SystemComponent). */
export type SystemComponent = 'BACKEND' | 'DATABASE' | 'KEYCLOAK' | 'PAYMENT_GATEWAY'

/** One component at the last check (backend: SystemHealthResponse.Component). */
export interface ComponentHealth {
  component: SystemComponent
  /** How to name it, e.g. "Database" */
  name: string
  status: ComponentStatus
  /** Why it is not UP, e.g. "Connection refused"; null when it is UP */
  reason: string | null
  /** Since when it has this status; an instant, ISO 8601 */
  since: string
  /** When it was last checked; an instant, ISO 8601 */
  checkedAt: string
  /** How long it took to answer; null when it could not be checked */
  responseTimeMs: number | null
}

/** GET /api/v1/system-health (backend: SystemHealthResponse). */
export interface SystemHealth {
  /** The worst status of the components */
  status: ComponentStatus
  checkedAt: string
  components: ComponentHealth[]
}

/** A time a component was down, from GET /api/v1/system-health/outages (backend: OutageResponse). */
export interface Outage {
  id: string
  component: SystemComponent
  name: string
  reason: string
  startedAt: string
  /** When it came back; null while it is still down */
  endedAt: string | null
}
