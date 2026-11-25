import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { ApiError, apiErrorMessage } from '../../../services/ApiError'
import { reportProblem } from '../../../services/problemReports'
import type { DashboardBooking } from '../../../types/dashboard'
import { formatDay, formatTime, vehicleLabel } from '../../../utils/tripFormat'
import { Dialog } from '../../operator/Dialog'

const DESCRIPTION_MAX = 2000

interface ReportProblemDialogProps {
  /** The completed booking whose vehicle is reported; null while the dialog is closed */
  booking: DashboardBooking | null
  onClose: () => void
  onReported: (booking: DashboardBooking) => void
}

/** Reports a problem with the vehicle of a completed trip (SCRUM-65): its company's operators read it. */
export function ReportProblemDialog({ booking, onClose, onReported }: ReportProblemDialogProps) {
  return (
    <Dialog open={booking !== null} size="lg" title="Report a problem" onClose={onClose}>
      {booking && <ReportProblemForm key={booking.id} booking={booking} onClose={onClose} onReported={onReported} />}
    </Dialog>
  )
}

interface ReportProblemFormProps {
  booking: DashboardBooking
  onClose: () => void
  onReported: (booking: DashboardBooking) => void
}

function ReportProblemForm({ booking, onClose, onReported }: ReportProblemFormProps) {
  const { trip } = booking
  const [description, setDescription] = useState('')
  const [isEmpty, setIsEmpty] = useState(false)

  const report = useMutation({
    mutationFn: (text: string) => reportProblem(booking.id, text),
    onSuccess: () => onReported(booking),
  })

  // A description the API refuses is shown under the field (400), any other reason above the buttons
  const refused = report.error instanceof ApiError ? report.error.fieldErrors.description : undefined
  const fieldError = isEmpty ? 'Describe the problem.' : refused
  const formError = report.isError && !refused ? report.error : null

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const text = description.trim()
    setIsEmpty(!text)
    if (text) report.mutate(text)
  }

  return (
    <form onSubmit={handleSubmit} noValidate className="space-y-5">
      <div className="border-l-4 border-brand-yellow bg-brand-yellow/10 py-3 pr-3 pl-4 text-sm">
        <p className="font-medium text-brand-navy">{trip.title}</p>
        <p className="mt-0.5 text-gray-700">
          {trip.companyName} · {vehicleLabel(trip.vehicleType)}
        </p>
        <p className="mt-0.5 text-gray-600">
          {formatDay(trip.startTime)} · {formatTime(trip.startTime)}–{formatTime(trip.endTime)}
        </p>
      </div>

      <div>
        <label htmlFor="problem-description" className="block text-sm font-medium text-gray-700">
          What was wrong with the vehicle?
        </label>
        <textarea
          id="problem-description"
          name="description"
          value={description}
          onChange={(event) => {
            setDescription(event.target.value)
            setIsEmpty(false)
          }}
          rows={5}
          required
          maxLength={DESCRIPTION_MAX}
          placeholder="The left door does not close"
          aria-invalid={fieldError ? true : undefined}
          aria-describedby={fieldError ? 'problem-description-error' : 'problem-description-count'}
          className={`mt-1 block w-full border bg-white px-3 py-2 focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 focus:outline-none ${
            fieldError ? 'border-red-400' : 'border-gray-300'
          }`}
        />
        <p id="problem-description-count" className="mt-1 text-right text-xs text-gray-500">
          {description.length}/{DESCRIPTION_MAX}
        </p>
        {fieldError && (
          <p id="problem-description-error" role="alert" className="mt-1 text-sm text-red-700">
            {fieldError}
          </p>
        )}
      </div>

      {formError && (
        <p role="alert" className="border border-red-300 bg-red-50 px-4 py-3 text-sm text-red-800">
          {apiErrorMessage(formError, 'Could not send the report. Check your connection and try again.')}
        </p>
      )}

      <div className="flex flex-wrap justify-end gap-3 border-t border-gray-100 pt-5">
        <button
          type="button"
          onClick={onClose}
          className="clip-corners border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-brand-navy hover:bg-gray-50"
        >
          Close
        </button>
        <button
          type="submit"
          disabled={report.isPending}
          className="clip-corners bg-brand-navy px-4 py-2 text-sm font-medium text-white hover:bg-brand-navy/85 disabled:opacity-50"
        >
          {report.isPending ? 'Sending…' : 'Send report'}
        </button>
      </div>
    </form>
  )
}
