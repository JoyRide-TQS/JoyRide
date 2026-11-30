import { PlusIcon } from '../../shared/icons'

/** The empty card after the trips: opens the search to choose another trip. */
export function AddTripCard({ onClick, pending, first }: { onClick: () => void; pending: boolean; first: boolean }) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={pending}
      className="flex min-h-44 w-full flex-col items-center justify-center gap-3 border-2 border-dashed border-gray-300 bg-white text-brand-navy transition-colors hover:border-brand-orange hover:bg-brand-yellow/10 disabled:cursor-wait disabled:opacity-60"
    >
      <span className="flex h-12 w-12 items-center justify-center bg-brand-navy text-white">
        <PlusIcon className="h-6 w-6" />
      </span>
      <span className="font-semibold">{first ? 'Add your first trip' : 'Add another trip'}</span>
      <span className="text-sm text-gray-500">From any company, up to 10 trips within 5 days</span>
    </button>
  )
}
