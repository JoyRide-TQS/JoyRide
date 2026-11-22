import type { VehicleType } from '../../types/trip'
import { vehicleLabel } from '../../utils/tripFormat'
import { VehicleTypeIcon } from './icons'

/** Placeholder colours per vehicle type, all from the logo, until trips have their own photos. */
const PLACEHOLDER_COLOURS: Record<string, string> = {
  MOLICEIRO: 'bg-brand-navy text-white',
  TUKTUK: 'bg-brand-orange text-brand-navy',
  KART: 'bg-brand-yellow text-brand-navy',
  TOURIST_TRAIN: 'bg-[#2c3f66] text-white',
}

/** Placeholder colour of a vehicle type without its own colour yet. */
const DEFAULT_PLACEHOLDER_COLOUR = 'bg-brand-navy text-white'

interface TripImageProps {
  vehicleType: VehicleType
  /** Zooms in a little while the surrounding card (a "group") is hovered. */
  zoomOnHover?: boolean
  /** Larger stripes and label, for the trip's own page. */
  large?: boolean
}

/**
 * Stand-in for the trip's photo, used by the search cards and the trip's page: a coloured block with the logo's
 * slanted stripes and the vehicle type.
 */
export function TripImage({ vehicleType, zoomOnHover = false, large = false }: TripImageProps) {
  return (
    <div
      role="img"
      aria-label={`${vehicleLabel(vehicleType)} trip`}
      className={`relative overflow-hidden ${large ? 'aspect-[2/1]' : 'aspect-[4/3]'} ${PLACEHOLDER_COLOURS[vehicleType] ?? DEFAULT_PLACEHOLDER_COLOUR} ${
        zoomOnHover ? 'transition-transform duration-500 ease-out group-hover:scale-105 motion-reduce:transition-none' : ''
      }`}
    >
      <div aria-hidden="true" className={`absolute inset-y-0 flex ${large ? 'right-12 gap-5' : 'right-6 gap-3'}`}>
        <span className={`h-full -skew-x-[20deg] bg-white/20 ${large ? 'w-12' : 'w-6'}`} />
        <span className={`h-full -skew-x-[20deg] bg-white/30 ${large ? 'w-20' : 'w-10'}`} />
        <span className={`h-full -skew-x-[20deg] bg-white/20 ${large ? 'w-6' : 'w-3'}`} />
      </div>
      <div className={`absolute flex items-center ${large ? 'bottom-6 left-6 gap-3' : 'bottom-4 left-4 gap-2'}`}>
        <VehicleTypeIcon type={vehicleType} className={large ? 'h-9 w-9' : 'h-7 w-7'} />
        <span className={`font-semibold tracking-wide uppercase ${large ? 'text-lg' : 'text-sm'}`}>
          {vehicleLabel(vehicleType)}
        </span>
      </div>
    </div>
  )
}
