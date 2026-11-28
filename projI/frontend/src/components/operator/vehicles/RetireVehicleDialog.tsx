import type { Vehicle } from '../../../types/operator'
import { Dialog } from '../../shared/Dialog'
import { primaryButton, secondaryButton } from '../../shared/ui'

interface RetireVehicleDialogProps {
  /** The vehicle to retire; the dialog is closed without one */
  vehicle: Vehicle | null
  onCancel: () => void
  onConfirm: (vehicle: Vehicle) => void
}

/** Retiring can't be undone, so the operator confirms it first. */
export function RetireVehicleDialog({ vehicle, onCancel, onConfirm }: RetireVehicleDialogProps) {
  return (
    <Dialog open={vehicle !== null} title={`Retire ${vehicle?.code ?? ''}?`} onClose={onCancel}>
      <p className="text-gray-600">A retired vehicle leaves the fleet for good: it can't change state or be edited again.</p>
      <div className="mt-6 flex justify-end gap-3">
        <button type="button" className={secondaryButton} onClick={onCancel}>
          Cancel
        </button>
        <button type="button" className={primaryButton} onClick={() => vehicle && onConfirm(vehicle)}>
          Retire vehicle
        </button>
      </div>
    </Dialog>
  )
}
