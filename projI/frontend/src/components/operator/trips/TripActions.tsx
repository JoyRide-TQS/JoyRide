import type { CompanyTrip } from '../../../types/operator'
import { canCorrectTimes, canStart, startHint } from '../../../utils/companyTrip'
import { primaryButton, secondaryButton } from '../../shared/ui'
import type { TripTimesAction } from './TripTimesDialog'

/** What the operator can open from a trip's page. */
export type TripPanel = 'edit' | 'cancel' | 'assign' | TripTimesAction

interface TripActionsProps {
  trip: CompanyTrip
  now: Date
  /** The hubs the edit form needs are still loading */
  hubsLoading: boolean
  onOpen: (panel: TripPanel) => void
}

/**
 * The buttons of a trip's page: a scheduled trip can be started once its time has come, edited or cancelled
 * (SCRUM-55); a running trip ended; and the actual times corrected while it runs or up to 24 hours after (SCRUM-57).
 */
export function TripActions({ trip, now, hubsLoading, onOpen }: TripActionsProps) {
  // Only a scheduled trip can be changed or cancelled (SCRUM-55 AC10)
  const changeable = trip.state === 'SCHEDULED'
  const startable = canStart(trip, now)
  const correctable = canCorrectTimes(trip, now)
  if (!changeable && !correctable) return null

  return (
    <div className="flex flex-wrap gap-3">
      {changeable && (
        <button
          type="button"
          className={primaryButton}
          disabled={!startable}
          title={startable ? undefined : startHint(trip)}
          onClick={() => onOpen('start')}
        >
          Start trip
        </button>
      )}
      {trip.state === 'IN_PROGRESS' && (
        <button type="button" className={primaryButton} onClick={() => onOpen('end')}>
          End trip
        </button>
      )}
      {correctable && (
        <button type="button" className={secondaryButton} onClick={() => onOpen('correct')}>
          {trip.state === 'IN_PROGRESS' ? 'Correct start' : 'Correct times'}
        </button>
      )}
      {changeable && (
        <button type="button" className={secondaryButton} onClick={() => onOpen('edit')} disabled={hubsLoading}>
          Edit trip
        </button>
      )}
      {changeable && (
        <button
          type="button"
          className={`${secondaryButton} border-red-300 text-red-700 hover:bg-red-50`}
          onClick={() => onOpen('cancel')}
        >
          Cancel trip
        </button>
      )}
    </div>
  )
}
