/** Small line icons, shared by every area (24×24, drawn with the current text colour). */
type IconProps = { className?: string }

const base = {
  viewBox: '0 0 24 24',
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.8,
  strokeLinecap: 'round' as const,
  strokeLinejoin: 'round' as const,
  'aria-hidden': true,
}

export function PinIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21Z" />
      <circle cx="12" cy="9.5" r="2.5" />
    </svg>
  )
}

export function CalendarIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <rect x="3.5" y="5" width="17" height="15" rx="1" />
      <path d="M3.5 10h17M8 3v4M16 3v4" />
    </svg>
  )
}

export function VehicleIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M4 16V9.5L6.5 6h11L20 9.5V16H4Z" />
      <path d="M4 11h16" />
      <circle cx="7.5" cy="17.5" r="1.8" />
      <circle cx="16.5" cy="17.5" r="1.8" />
    </svg>
  )
}

/** Moliceiro: a long boat with a raised bow and a small sail, on the water. */
export function BoatIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M2.5 13.5h17.5c.4-1.8 1.3-3.2 2.5-4-.2 4.6-2.6 8.5-6 8.5h-9c-2.4 0-4.2-1.7-5-4.5Z" />
      <path d="M10 13.5V5l5 6.5h-5" />
      <path d="M2 21c1.5 0 1.5-1 3-1s1.5 1 3 1 1.5-1 3-1 1.5 1 3 1 1.5-1 3-1 1.5 1 3 1" />
    </svg>
  )
}

/** Tourist train: the front of a train on its rails. */
export function TrainIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <rect x="5" y="3" width="14" height="13" rx="3" />
      <path d="M5 9.5h14M12 3v6.5" />
      <path d="M8.5 13h.01M15.5 13h.01" />
      <path d="M8 16l-2.5 4.5M16 16l2.5 4.5M6.8 18.5h10.4" />
    </svg>
  )
}

/** Kart: a low kart seen from the side, with its driver. */
export function KartIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <circle cx="5.5" cy="17.5" r="2.5" />
      <circle cx="18.5" cy="17.5" r="2.5" />
      <path d="M2.5 15h19l-1.5-3H14" />
      <path d="M6 15v-4.5c0-1 .5-1.5 1.5-1.5h2.5l3.5 3.5" />
      <path d="M15 12l2-3.5" />
      <circle cx="9.5" cy="5.5" r="2.2" />
    </svg>
  )
}

const VEHICLE_ICONS: Record<string, (props: IconProps) => React.JSX.Element> = {
  MOLICEIRO: BoatIcon,
  KART: KartIcon,
  TOURIST_TRAIN: TrainIcon,
}

/** The icon of a vehicle type; the tuk-tuk, a trip waiting for a vehicle and types without their own icon yet use the general vehicle icon. */
export function VehicleTypeIcon({ type, className }: IconProps & { type: string | null }) {
  const Icon = (type && VEHICLE_ICONS[type]) || VehicleIcon
  return <Icon className={className} />
}

export function CompanyIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M4 20V6l7-3v17M11 9h9v11M4 20h17" />
      <path d="M7 8v.01M7 11v.01M7 14v.01M14.5 12v.01M17 12v.01M14.5 15v.01M17 15v.01" />
    </svg>
  )
}

export function ClockIcon({ className = 'h-4 w-4' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M12 7.5V12l3 2" />
    </svg>
  )
}

export function SeatIcon({ className = 'h-4 w-4' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <circle cx="9" cy="8" r="3" />
      <path d="M3.5 19a5.5 5.5 0 0 1 11 0M16 5.5a3 3 0 0 1 0 5.5M17.5 14.5A5.5 5.5 0 0 1 20.5 19" />
    </svg>
  )
}

export function ChevronIcon({ className = 'h-5 w-5', direction }: IconProps & { direction: 'left' | 'right' }) {
  return (
    <svg {...base} className={className}>
      <path d={direction === 'left' ? 'M15 5l-7 7 7 7' : 'M9 5l7 7-7 7'} />
    </svg>
  )
}

export function CloseIcon({ className = 'h-4 w-4' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M6 6l12 12M18 6L6 18" />
    </svg>
  )
}

export function CheckIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M8.5 12.2l2.3 2.3 4.7-4.8" />
    </svg>
  )
}

export function MinusIcon({ className = 'h-4 w-4' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M6 12h12" />
    </svg>
  )
}

export function PlusIcon({ className = 'h-4 w-4' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M12 6v12M6 12h12" />
    </svg>
  )
}

/** Shopping cart: the basket on its wheels. */
export function CartIcon({ className = 'h-6 w-6' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M2.5 3.5h2.2l2.4 11.2a1.5 1.5 0 0 0 1.5 1.2h8.6a1.5 1.5 0 0 0 1.5-1.1l1.8-6.9H6" />
      <circle cx="9.5" cy="19.5" r="1.5" />
      <circle cx="17" cy="19.5" r="1.5" />
    </svg>
  )
}

export function EyeIcon({ className = 'h-4 w-4' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12Z" />
      <circle cx="12" cy="12" r="2.75" />
    </svg>
  )
}

/** A large, empty cart with dashed lines inside, for the empty cart. */
export function EmptyCartIcon({ className = 'h-20 w-24' }: IconProps) {
  return (
    <svg viewBox="0 0 96 80" fill="none" stroke="currentColor" strokeWidth={2.5} strokeLinecap="round"
      strokeLinejoin="round" aria-hidden className={className}>
      <path d="M4 6h10l9 44h50l9-34H20" />
      <path d="M32 26h40M36 38h30" strokeDasharray="5 6" />
      <circle cx="32" cy="66" r="5" />
      <circle cx="68" cy="66" r="5" />
    </svg>
  )
}

export function LockIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <rect x="5" y="10.5" width="14" height="10" rx="1.5" />
      <path d="M8 10.5V8a4 4 0 0 1 8 0v2.5M12 14.5v2.5" />
    </svg>
  )
}

export function EyeOffIcon({ className = 'h-4 w-4' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M10.6 5.6A9.6 9.6 0 0 1 12 5.5c6 0 9.5 6.5 9.5 6.5a16.6 16.6 0 0 1-2.6 3.4M6.6 6.6C3.9 8.3 2.5 12 2.5 12S6 18.5 12 18.5a9 9 0 0 0 5.4-1.8" />
      <path d="M9.9 9.9a2.75 2.75 0 0 0 3.9 3.9M3 3l18 18" />
    </svg>
  )
}

export function ShieldIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M12 3l7.5 3v5.5c0 4.6-3.2 8.3-7.5 9.5-4.3-1.2-7.5-4.9-7.5-9.5V6L12 3Z" />
      <path d="M8.8 12.2l2.2 2.2 4.3-4.4" />
    </svg>
  )
}

/** A speech bubble with two lines of text: the operator's notifications. */
export function MessageIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M5.5 3.5h13a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3h-6.5l-4.5 3.5v-3.5h-2a3 3 0 0 1-3-3v-8a3 3 0 0 1 3-3Z" />
      <path d="M8 8.5h8M8 12.5h8" />
    </svg>
  )
}

export function BellIcon({ className = 'h-5 w-5' }: IconProps) {
  return (
    <svg {...base} className={className}>
      <path d="M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15L6 16Z" />
      <path d="M10 20.5a2 2 0 0 0 4 0" />
    </svg>
  )
}
