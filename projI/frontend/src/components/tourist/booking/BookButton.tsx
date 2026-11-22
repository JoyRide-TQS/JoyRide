import { seatsLabel } from '../../../utils/tripFormat'

/** The button that books the chosen seats; the panel and the mobile bar differ only in size, set by className. */
export function BookButton({
  seats,
  pending,
  onClick,
  className,
}: {
  seats: number
  pending: boolean
  onClick: () => void
  className: string
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={pending}
      className={`clip-corners bg-brand-navy font-semibold text-white hover:bg-brand-navy/85 disabled:cursor-wait disabled:opacity-70 ${className}`}
    >
      {pending ? 'Booking…' : `Book ${seatsLabel(seats)}`}
    </button>
  )
}
