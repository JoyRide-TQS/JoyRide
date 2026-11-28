import { useMutation, useQueryClient } from '@tanstack/react-query'
import { cancelCompanyTrip, companyTripKeys } from '../../../services/companyTrips'
import type { CompanyTrip } from '../../../types/operator'
import { Dialog } from '../../shared/Dialog'
import { secondaryButton } from '../../shared/ui'
import { FormError } from '../../shared/FormParts'
import { apiErrorMessage } from '../../../services/ApiError'

const dangerButton =
  'clip-corners bg-red-700 px-4 py-2 text-sm font-medium text-white hover:bg-red-800 ' +
  'disabled:cursor-not-allowed disabled:opacity-60'

interface CancelTripDialogProps {
  trip: CompanyTrip
  open: boolean
  onClose: () => void
  onCancelled: (trip: CompanyTrip) => void
}

/**
 * Cancelling a trip can't be undone (SCRUM-55), so the operator confirms it first, knowing what happens: the trip
 * leaves the tourists' search, its vehicle and driver are freed, and its bookings are cancelled (those paid online
 * refunded in full), each tourist being notified.
 */
export function CancelTripDialog({ trip, open, onClose, onCancelled }: CancelTripDialogProps) {
  const queryClient = useQueryClient()
  const cancel = useMutation({
    mutationFn: () => cancelCompanyTrip(trip.id),
    onSuccess: async (cancelled) => {
      await queryClient.invalidateQueries({ queryKey: companyTripKeys.all })
      onCancelled(cancelled)
    },
  })

  function close() {
    cancel.reset()
    onClose()
  }

  return (
    <Dialog open={open} title={`Cancel ${trip.title}?`} onClose={close}>
      <p className="text-gray-600">This can't be undone. Cancelling the trip:</p>
      <ul className="mt-3 list-disc space-y-1.5 pl-5 text-sm text-gray-600">
        <li>removes it from the tourists' search;</li>
        <li>frees its vehicle and driver for that time;</li>
        <li>cancels its bookings: those paid online are refunded in full, the others get no refund;</li>
        <li>notifies every tourist who booked it.</li>
      </ul>

      <FormError message={cancel.isError ? apiErrorMessage(cancel.error, 'Could not cancel the trip. Check your connection and try again.') : null} className="mt-4" />

      <div className="mt-6 flex flex-wrap justify-end gap-3">
        <button type="button" className={secondaryButton} onClick={close}>
          Keep the trip
        </button>
        <button type="button" className={dangerButton} disabled={cancel.isPending} onClick={() => cancel.mutate()}>
          {cancel.isPending ? 'Cancelling…' : 'Cancel trip'}
        </button>
      </div>
    </Dialog>
  )
}
