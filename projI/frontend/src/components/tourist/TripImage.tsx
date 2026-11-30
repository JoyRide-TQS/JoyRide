import type { VehicleType } from '../../types/trip'
import { vehicleLabel } from '../../utils/tripFormat'
import { VehicleTypeIcon } from '../shared/icons'

/** Placeholder colours per vehicle type, all from the logo, until trips have their own photos. */
const PLACEHOLDER_COLOURS: Record<string, string> = {
  MOLICEIRO: 'bg-brand-navy text-white',
  TUKTUK: 'bg-brand-orange text-brand-navy',
  KART: 'bg-brand-yellow text-brand-navy',
  TOURIST_TRAIN: 'bg-[#2c3f66] text-white',
}

/** Placeholder colour of a vehicle type without its own colour yet. */
const DEFAULT_PLACEHOLDER_COLOUR = 'bg-brand-navy text-white'

type ImageSize = 'compact' | 'normal' | 'large'

/** The logo's three slanted stripes, at each size: where they sit and how wide each one is. */
const STRIPES: Record<ImageSize, { position: string; widths: [string, string, string] }> = {
  compact: { position: 'right-2 gap-1.5', widths: ['w-3', 'w-5', 'w-1.5'] },
  normal: { position: 'right-6 gap-3', widths: ['w-6', 'w-10', 'w-3'] },
  large: { position: 'right-12 gap-5', widths: ['w-12', 'w-20', 'w-6'] },
}

function sizeOf(large: boolean, compact: boolean): ImageSize {
  if (large) return 'large'
  return compact ? 'compact' : 'normal'
}

interface TripImageProps {
  /** Null while the trip waits for a vehicle */
  vehicleType: VehicleType | null
  /** Zooms in a little while the surrounding card (a "group") is hovered. */
  zoomOnHover?: boolean
  /** Larger stripes and label, for the trip's own page. */
  large?: boolean
  /** A small thumbnail (e.g. a trip inside a list): the vehicle's icon only, as its name would not fit. */
  compact?: boolean
}

/**
 * Stand-in for the trip's photo, used by the search cards, the trip's page, the itinerary and the tourist's bookings: a
 * coloured block with the logo's slanted stripes and the vehicle type. When trips have their own photos, they go here.
 */
export function TripImage({ vehicleType, zoomOnHover = false, large = false, compact = false }: TripImageProps) {
  const stripes = STRIPES[sizeOf(large, compact)]
  return (
    <div
      role="img"
      aria-label={vehicleType ? `${vehicleLabel(vehicleType)} trip` : vehicleLabel(vehicleType)}
      className={`relative overflow-hidden ${large ? 'aspect-[2/1]' : 'aspect-[4/3]'} ${(vehicleType && PLACEHOLDER_COLOURS[vehicleType]) || DEFAULT_PLACEHOLDER_COLOUR} ${
        zoomOnHover ? 'transition-transform duration-500 ease-out group-hover:scale-105 motion-reduce:transition-none' : ''
      }`}
    >
      <div aria-hidden="true" className={`absolute inset-y-0 flex ${stripes.position}`}>
        <span className={`h-full -skew-x-[20deg] bg-white/20 ${stripes.widths[0]}`} />
        <span className={`h-full -skew-x-[20deg] bg-white/30 ${stripes.widths[1]}`} />
        <span className={`h-full -skew-x-[20deg] bg-white/20 ${stripes.widths[2]}`} />
      </div>
      {compact ? (
        <div className="absolute inset-0 flex items-center justify-center">
          <VehicleTypeIcon type={vehicleType} className="h-6 w-6" />
        </div>
      ) : (
        <div className={`absolute flex items-center ${large ? 'bottom-6 left-6 gap-3' : 'bottom-4 left-4 gap-2'}`}>
          <VehicleTypeIcon type={vehicleType} className={large ? 'h-9 w-9' : 'h-7 w-7'} />
          <span className={`font-semibold tracking-wide uppercase ${large ? 'text-lg' : 'text-sm'}`}>
            {vehicleLabel(vehicleType)}
          </span>
        </div>
      )}
    </div>
  )
}
