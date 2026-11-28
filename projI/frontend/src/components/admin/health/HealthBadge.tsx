import type { ComponentStatus } from '../../../types/systemHealth'
import { Badge } from '../StatusBadge'

const STATUS: Record<ComponentStatus, { label: string; colours: string }> = {
  UP: { label: 'Up', colours: 'bg-emerald-50 text-emerald-800' },
  DEGRADED: { label: 'Degraded', colours: 'bg-amber-50 text-amber-800' },
  UNKNOWN: { label: 'Unknown', colours: 'bg-gray-100 text-gray-700' },
  DOWN: { label: 'Down', colours: 'bg-red-50 text-red-800' },
}

/** A component's status, or the platform's overall one (SCRUM-46). */
export function HealthBadge({ status }: { status: ComponentStatus }) {
  return <Badge colours={STATUS[status].colours}>{STATUS[status].label}</Badge>
}
