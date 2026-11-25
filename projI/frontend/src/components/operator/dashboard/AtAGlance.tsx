import type { ReactNode } from 'react'
import type { OperatorDashboard } from '../../../types/operator'
import { CalendarIcon, CheckIcon, VehicleIcon } from '../../tourist/icons'
import { AlertIcon, WrenchIcon } from './icons'

type Tone = 'calm' | 'good' | 'warning' | 'alert'

const TONES: Record<Tone, string> = {
  calm: 'border-gray-200 bg-white text-brand-navy',
  good: 'border-emerald-200 bg-emerald-50 text-emerald-800',
  warning: 'border-brand-yellow bg-brand-yellow/15 text-brand-navy',
  alert: 'border-red-300 bg-red-50 text-red-800',
}

/**
 * The day in four cards at the top of the dashboard, each a link to its section: today's trips, trips without a
 * vehicle or driver, overdue tickets and vehicles in service. A card that needs attention is coloured; one with
 * nothing to do turns green with a check.
 */
export function AtAGlance({ dashboard }: { dashboard: OperatorDashboard }) {
  const today = dashboard.todayTrips
  const needsAssignment = (trip: { missingVehicle: boolean; missingDriver: boolean }) =>
    trip.missingVehicle || trip.missingDriver
  const unassigned = [...today, ...dashboard.futureTrips].filter(needsAssignment).length
  const overdue = dashboard.tickets.filter((ticket) => ticket.overdue).length
  const counts = dashboard.vehicleCounts
  const inService = counts.AVAILABLE + counts.RESERVED + counts.IN_USE
  const fleet = inService + counts.UNDER_MAINTENANCE + counts.INACTIVE

  return (
    <ul aria-label="At a glance" className="mt-8 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
      <Card href="#todays-trips" tone="calm" icon={<CalendarIcon className="h-6 w-6" />} value={today.length} label="Trips today" />
      <Card
        href={today.some(needsAssignment) ? '#todays-trips' : '#future-trips'}
        tone={unassigned > 0 ? 'warning' : 'good'}
        icon={unassigned > 0 ? <AlertIcon className="h-6 w-6" /> : <CheckIcon className="h-6 w-6" />}
        value={unassigned}
        label="Without vehicle or driver"
      />
      <Card
        href="#maintenance-tickets"
        tone={overdue > 0 ? 'alert' : 'good'}
        icon={overdue > 0 ? <WrenchIcon className="h-6 w-6" /> : <CheckIcon className="h-6 w-6" />}
        value={overdue}
        label="Overdue tickets"
      />
      <Card
        href="#vehicles"
        tone={inService < fleet ? 'warning' : 'calm'}
        icon={<VehicleIcon className="h-6 w-6" />}
        value={`${inService}/${fleet}`}
        label="Vehicles in service"
      />
    </ul>
  )
}

function Card({ href, tone, icon, value, label }: {
  href: string
  tone: Tone
  icon: ReactNode
  value: number | string
  label: string
}) {
  return (
    <li>
      <a
        href={href}
        className={`flex h-full items-center gap-4 border px-5 py-4 transition-colors hover:border-brand-navy focus-visible:outline-2 focus-visible:outline-brand-navy ${TONES[tone]}`}
      >
        {icon}
        <span>
          <span className="block text-3xl leading-none font-bold">{value}</span>
          <span className="mt-1 block text-sm text-gray-600">{label}</span>
        </span>
      </a>
    </li>
  )
}
