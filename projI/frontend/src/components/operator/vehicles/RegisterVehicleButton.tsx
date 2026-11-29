import { Link } from '@tanstack/react-router'
import type { Hub } from '../../../types/operator'
import { primaryButton, secondaryButton } from '../../shared/ui'

/**
 * Opens the registration form. A vehicle is kept at a hub, so a company without hubs is sent to register one first;
 * while the hubs load, the button waits.
 */
export function RegisterVehicleButton({ hubs, onClick }: { hubs?: Hub[]; onClick: () => void }) {
  if (hubs && hubs.length === 0) {
    return (
      <Link to="/operator/hubs" className={secondaryButton}>
        Register a hub first
      </Link>
    )
  }
  return (
    <button type="button" className={primaryButton} disabled={!hubs} onClick={onClick}>
      Register vehicle
    </button>
  )
}
