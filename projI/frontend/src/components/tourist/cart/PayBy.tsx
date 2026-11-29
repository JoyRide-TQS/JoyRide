import { minutesLeft } from '../../../utils/cart'
import { formatTime } from '../../../utils/tripFormat'
import { ClockIcon } from '../../shared/icons'

/** Until when an item must be paid (BR15), and how many minutes are left; red in the last few minutes. */
export function PayBy({ expiresAt, now }: { expiresAt: string; now: number }) {
  const left = minutesLeft(expiresAt, now)
  const urgent = left <= 3
  return (
    <p className={`flex items-center gap-1.5 text-sm ${urgent ? 'font-semibold text-red-700' : 'text-gray-600'}`}>
      <ClockIcon />
      <span>
        Pay by <time dateTime={expiresAt}>{formatTime(expiresAt)}</time> · {left} min left
      </span>
    </p>
  )
}
