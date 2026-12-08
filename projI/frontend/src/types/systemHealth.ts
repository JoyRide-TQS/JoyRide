/** The status of a component, from the best to the worst (backend: ComponentStatus). */
export type ComponentStatus = 'UP' | 'DEGRADED' | 'UNKNOWN' | 'DOWN'

/** A component of the platform (backend: SystemComponent). */
type SystemComponent = 'BACKEND' | 'DATABASE' | 'KEYCLOAK' | 'PAYMENT_GATEWAY' | 'FLEET_SIMULATOR'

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

/** How far back the page looks: its response times and its outages (backend: HistoryWindow). */
export type HistoryWindow = 'HOUR' | 'DAY' | 'WEEK'

/** One component in one interval of the history (backend: HealthHistoryResponse.Component). */
interface ComponentInterval {
  component: SystemComponent
  /** Average response time over the checks it answered; null when it answered none */
  averageMs: number | null
  /** Slowest answer; null when it answered none */
  maxMs: number | null
  /** Worst status in the interval */
  worst: ComponentStatus
  checks: number
}

/** GET /api/v1/system-health/history: a window in 120 equal intervals, oldest first (backend: HealthHistoryResponse). */
export interface HealthHistory {
  window: HistoryWindow
  from: string
  to: string
  /** An interval without checks (e.g. before the backend started) has no components */
  buckets: { start: string; end: string; components: ComponentInterval[] }[]
}
