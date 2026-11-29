import type { TripDetails } from '../../../types/trip'
import { formatDuration, formatLongDay, formatTime, vehicleLabel } from '../../../utils/tripFormat'
import { ClockIcon, CompanyIcon, PinIcon, VehicleTypeIcon } from '../../shared/icons'

/** The trip's facts, under its image. */
export function AboutTrip({ trip }: { trip: TripDetails }) {
  return (
    <section aria-labelledby="about-trip" className="mt-8">
      <h2 id="about-trip" className="text-xs font-semibold tracking-widest text-gray-500 uppercase">
        About this trip
      </h2>
      <ul className="mt-4 grid gap-4 sm:grid-cols-2">
        <Fact icon={<ClockIcon className="h-5 w-5" />} label="When">
          <time dateTime={trip.startTime}>{formatLongDay(trip.startTime)}</time>
          <br />
          {formatTime(trip.startTime)} – {formatTime(trip.endTime)} ({formatDuration(trip.durationMinutes)})
        </Fact>
        <Fact icon={<PinIcon />} label="Departure point">
          {trip.departurePoint}
          {trip.departureAddress && (
            <>
              <br />
              <span className="text-gray-500">{trip.departureAddress}</span>
            </>
          )}
        </Fact>
        <Fact icon={<VehicleTypeIcon type={trip.vehicleType} className="h-5 w-5" />} label="Vehicle">
          {vehicleLabel(trip.vehicleType)}
        </Fact>
        <Fact icon={<CompanyIcon />} label="Run by">
          {trip.companyName}
        </Fact>
      </ul>
    </section>
  )
}

function Fact({ icon, label, children }: { icon: React.ReactNode; label: string; children: React.ReactNode }) {
  return (
    <li className="flex gap-3 border border-gray-200 bg-white p-4">
      <span className="mt-0.5 text-brand-orange">{icon}</span>
      <div>
        <p className="text-sm font-semibold text-brand-navy">{label}</p>
        <p className="mt-0.5 text-sm text-gray-700">{children}</p>
      </div>
    </li>
  )
}
