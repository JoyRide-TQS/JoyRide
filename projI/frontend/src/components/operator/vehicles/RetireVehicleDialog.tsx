import type { Vehicle } from '../../../types/operator'
import { ConfirmDialog } from '../../shared/ConfirmDialog'

interface RetireVehicleDialogProps {
  /** The vehicle to retire; the dialog is closed without one */
  vehicle: Vehicle | null
  onCancel: () => void
  onConfirm: (vehicle: Vehicle) => void
}

/** Retiring can't be undone, so the operator confirms it first. */
export function RetireVehicleDialog({ vehicle, onCancel, onConfirm }: RetireVehicleDialogProps) {
  return (
    <ConfirmDialog
      open={vehicle !== null}
      title={`Retire ${vehicle?.code ?? ''}?`}
      confirmLabel="Retire vehicle"
      onCancel={onCancel}
      onConfirm={() => vehicle && onConfirm(vehicle)}
    >
      <p className="text-gray-600">A retired vehicle leaves the fleet for good: it can't change state or be edited again.</p>
    </ConfirmDialog>
  )
}
