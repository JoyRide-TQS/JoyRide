import { useEffect, useRef, useState, type ReactNode } from 'react'
import type { CompanyOption, DeparturePointOption, TripSearchFilters, VehicleType } from '../../types/trip'
import { formatDay, vehicleLabel } from '../../utils/tripFormat'
import { DatePicker } from './DatePicker'
import { CalendarIcon, CloseIcon, CompanyIcon, PinIcon, VehicleIcon, VehicleTypeIcon } from '../shared/icons'

type Field = 'departurePoint' | 'date' | 'vehicleType' | 'companyId'

interface TripSearchBarProps {
  filters: TripSearchFilters
  onChange: (filters: TripSearchFilters) => void
  departurePoints: DeparturePointOption[]
  companies: CompanyOption[]
  vehicleTypes: VehicleType[]
  /** The departure point and company choices are still loading */
  optionsLoading?: boolean
  /** Today in Portuguese time, yyyy-MM-dd */
  today: string
}

/**
 * The trip search filters (AC1) as a bar of four parts. Each opens a panel of choices instead of a text box, so a
 * tourist can only pick values that exist. Choosing applies the filter at once; × clears it.
 */
export function TripSearchBar({
  filters,
  onChange,
  departurePoints,
  companies,
  vehicleTypes,
  optionsLoading = false,
  today,
}: TripSearchBarProps) {
  const [open, setOpen] = useState<Field | null>(null)
  const barRef = useRef<HTMLDivElement>(null)

  // Close the open panel on a click outside the bar or on Escape
  useEffect(() => {
    if (!open) return
    function onPointerDown(event: PointerEvent) {
      if (!barRef.current?.contains(event.target as Node)) setOpen(null)
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') setOpen(null)
    }
    document.addEventListener('pointerdown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('pointerdown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [open])

  function choose(change: Partial<TripSearchFilters>) {
    onChange({ ...filters, ...change })
    setOpen(null)
  }

  function clear(field: Field) {
    onChange({ ...filters, [field]: undefined })
  }

  // Until the choices load (or if the company has no upcoming trips any more), a chosen company has no name to show
  const companyName = filters.companyId
    ? (companies.find((company) => company.id === filters.companyId)?.name ?? 'Selected company')
    : undefined

  return (
    <div ref={barRef} className="relative">
      <div className="grid border border-gray-200 bg-white shadow-md sm:grid-cols-2 lg:grid-cols-4">
        <Segment
          field="departurePoint"
          label="Departure point"
          icon={<PinIcon />}
          value={filters.departurePoint}
          placeholder="Any hub"
          open={open}
          onToggle={setOpen}
          onClear={clear}
        />
        <Segment
          field="date"
          label="When"
          icon={<CalendarIcon />}
          value={filters.date && formatDay(`${filters.date}T12:00:00Z`)}
          placeholder="Any day"
          open={open}
          onToggle={setOpen}
          onClear={clear}
        />
        <Segment
          field="vehicleType"
          label="Vehicle"
          icon={filters.vehicleType ? <VehicleTypeIcon type={filters.vehicleType} /> : <VehicleIcon />}
          value={filters.vehicleType && vehicleLabel(filters.vehicleType)}
          placeholder="Any vehicle"
          open={open}
          onToggle={setOpen}
          onClear={clear}
        />
        <Segment
          field="companyId"
          label="Company"
          icon={<CompanyIcon />}
          value={companyName}
          placeholder="Any company"
          open={open}
          onToggle={setOpen}
          onClear={clear}
        />
      </div>

      {open && (
        <div
          id={panelId(open)}
          className={`absolute z-20 mt-2 max-h-[70vh] w-full overflow-y-auto border border-gray-200 bg-white p-5 shadow-xl ${
            open === 'date' ? 'lg:left-1/4 lg:w-[38rem]' : 'sm:w-96'
          } ${open === 'vehicleType' ? 'lg:left-1/2' : ''} ${open === 'companyId' ? 'lg:right-0 lg:left-auto' : ''}`}
        >
          {open === 'departurePoint' && (
            <OptionList
              title="Departure points"
              loading={optionsLoading}
              emptyText="No departure points yet."
            >
              {departurePoints.map((point) => (
                <Option
                  key={point.name}
                  selected={filters.departurePoint?.toLowerCase() === point.name.toLowerCase()}
                  icon={<PinIcon className="h-6 w-6" />}
                  title={point.name}
                  subtitle={addressesText(point.addresses)}
                  onSelect={() => choose({ departurePoint: point.name })}
                />
              ))}
            </OptionList>
          )}
          {open === 'date' && (
            <DatePicker today={today} selected={filters.date} onSelect={(date) => choose({ date })} />
          )}
          {open === 'vehicleType' && (
            <OptionList title="Vehicle types" loading={optionsLoading} emptyText="No vehicle types yet.">
              {vehicleTypes.map((type) => (
                <Option
                  key={type}
                  selected={filters.vehicleType === type}
                  icon={<VehicleTypeIcon type={type} className="h-6 w-6" />}
                  title={vehicleLabel(type)}
                  onSelect={() => choose({ vehicleType: type })}
                />
              ))}
            </OptionList>
          )}
          {open === 'companyId' && (
            <OptionList title="Companies" loading={optionsLoading} emptyText="No companies yet.">
              {companies.map((company) => (
                <Option
                  key={company.id}
                  selected={filters.companyId === company.id}
                  icon={<CompanyIcon className="h-6 w-6" />}
                  title={company.name}
                  onSelect={() => choose({ companyId: company.id })}
                />
              ))}
            </OptionList>
          )}
        </div>
      )}
    </div>
  )
}

function panelId(field: Field) {
  return `trip-filter-${field}`
}

interface SegmentProps {
  field: Field
  label: string
  icon: ReactNode
  value?: string
  placeholder: string
  open: Field | null
  onToggle: (field: Field | null) => void
  onClear: (field: Field) => void
}

/** One part of the bar: its label and the chosen value (or "Any …"); a slanted orange bar marks the open one. */
function Segment({ field, label, icon, value, placeholder, open, onToggle, onClear }: SegmentProps) {
  const isOpen = open === field
  return (
    <div
      className={`relative flex items-center border-b border-gray-200 last:border-b-0 sm:odd:border-r sm:[&:nth-child(n+3)]:border-b-0 lg:border-r lg:border-b-0 lg:last:border-r-0 ${
        isOpen ? 'bg-gray-50' : ''
      }`}
    >
      <button
        type="button"
        aria-expanded={isOpen}
        aria-controls={isOpen ? panelId(field) : undefined}
        onClick={() => onToggle(isOpen ? null : field)}
        className="flex min-w-0 flex-1 items-center gap-3 px-5 py-4 text-left hover:bg-gray-50"
      >
        <span className={value ? 'text-brand-orange' : 'text-gray-400'}>{icon}</span>
        <span className="min-w-0">
          <span className="block text-xs font-semibold tracking-wide text-brand-navy uppercase">{label}</span>
          <span className={`block truncate ${value ? 'font-medium text-brand-navy' : 'text-gray-500'}`}>
            {value ?? placeholder}
          </span>
        </span>
      </button>
      {value && (
        <button
          type="button"
          aria-label={`Clear ${label.toLowerCase()}`}
          onClick={() => onClear(field)}
          className="mr-3 p-1.5 text-gray-400 hover:bg-gray-100 hover:text-brand-navy"
        >
          <CloseIcon />
        </button>
      )}
      {isOpen && (
        <span aria-hidden="true" className="absolute inset-x-5 bottom-0 h-1 -skew-x-[30deg] bg-brand-orange" />
      )}
    </div>
  )
}

/** "Canal Central, Aveiro", or "2 locations" when hubs of several companies share the name. */
function addressesText(addresses: string[]): string | undefined {
  if (addresses.length > 1) return `${addresses.length} locations`
  return addresses[0]
}

interface OptionListProps {
  title: string
  children: ReactNode
  loading?: boolean
  /** Shown when there are no choices */
  emptyText?: string
}

function OptionList({ title, children, loading = false, emptyText }: OptionListProps) {
  const empty = Array.isArray(children) && children.length === 0
  return (
    <div>
      <p className="mb-3 text-xs font-semibold tracking-widest text-gray-500 uppercase">{title}</p>
      {loading && <p className="text-sm text-gray-500">Loading…</p>}
      {!loading && empty && <p className="text-sm text-gray-500">{emptyText}</p>}
      {!loading && !empty && <ul className="space-y-1">{children}</ul>}
    </div>
  )
}

interface OptionProps {
  selected: boolean
  icon: ReactNode
  title: string
  subtitle?: string
  onSelect: () => void
}

/** A choice with a tinted icon tile, like a list of suggested destinations. */
function Option({ selected, icon, title, subtitle, onSelect }: OptionProps) {
  return (
    <li>
      <button
        type="button"
        aria-pressed={selected}
        onClick={onSelect}
        className={`flex w-full items-center gap-4 p-2 text-left transition-colors ${
          selected ? 'bg-brand-yellow/30' : 'hover:bg-gray-50'
        }`}
      >
        <span
          className={`flex h-12 w-12 shrink-0 items-center justify-center ${
            selected ? 'bg-brand-navy text-white' : 'bg-brand-yellow/25 text-brand-navy'
          }`}
        >
          {icon}
        </span>
        <span className="min-w-0">
          <span className="block font-medium text-brand-navy">{title}</span>
          {subtitle && <span className="block truncate text-sm text-gray-500">{subtitle}</span>}
        </span>
      </button>
    </li>
  )
}
