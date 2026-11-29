import { useState } from 'react'
import { formatDay } from '../../utils/tripFormat'
import { ChevronIcon } from '../shared/icons'

const WEEKDAYS = ['M', 'T', 'W', 'T', 'F', 'S', 'S']
const monthTitle = new Intl.DateTimeFormat('en-GB', { month: 'long', year: 'numeric', timeZone: 'UTC' })

/** A calendar day as yyyy-MM-dd. Dates are built in UTC so that no time zone can move them to another day. */
function isoOf(year: number, month: number, day: number): string {
  return new Date(Date.UTC(year, month, day)).toISOString().slice(0, 10)
}

function addDays(iso: string, days: number): string {
  const date = new Date(`${iso}T00:00:00Z`)
  date.setUTCDate(date.getUTCDate() + days)
  return date.toISOString().slice(0, 10)
}

interface DatePickerProps {
  /** Today in Portuguese time (yyyy-MM-dd); earlier days cannot be chosen, they have no trips left */
  today: string
  selected?: string
  onSelect: (date: string) => void
}

/** Quick choices (today, tomorrow) next to a month calendar, weeks starting on Monday. */
export function DatePicker({ today, selected, onSelect }: DatePickerProps) {
  const [year, month] = (selected ?? today).split('-').map(Number)
  const [shown, setShown] = useState({ year, month: month - 1 })
  const [thisYear, thisMonth] = today.split('-').map(Number)
  const isCurrentMonth = shown.year === thisYear && shown.month === thisMonth - 1

  const firstWeekday = (new Date(Date.UTC(shown.year, shown.month, 1)).getUTCDay() + 6) % 7 // Monday = 0
  const daysInMonth = new Date(Date.UTC(shown.year, shown.month + 1, 0)).getUTCDate()
  const tomorrow = addDays(today, 1)

  function moveMonth(step: number) {
    setShown(({ year: y, month: m }) => {
      const next = new Date(Date.UTC(y, m + step, 1))
      return { year: next.getUTCFullYear(), month: next.getUTCMonth() }
    })
  }

  return (
    <div className="flex flex-col gap-6 sm:flex-row">
      <div className="flex gap-3 sm:w-40 sm:flex-col">
        <QuickChoice label="Today" date={today} selected={selected} onSelect={onSelect} />
        <QuickChoice label="Tomorrow" date={tomorrow} selected={selected} onSelect={onSelect} />
      </div>

      <div className="min-w-0 flex-1">
        <div className="flex items-center justify-between">
          <button
            type="button"
            aria-label="Previous month"
            disabled={isCurrentMonth}
            onClick={() => moveMonth(-1)}
            className="p-1.5 text-brand-navy hover:bg-gray-100 disabled:text-gray-300 disabled:hover:bg-transparent"
          >
            <ChevronIcon direction="left" />
          </button>
          <p className="font-semibold text-brand-navy" aria-live="polite">
            {monthTitle.format(new Date(Date.UTC(shown.year, shown.month, 1)))}
          </p>
          <button
            type="button"
            aria-label="Next month"
            onClick={() => moveMonth(1)}
            className="p-1.5 text-brand-navy hover:bg-gray-100"
          >
            <ChevronIcon direction="right" />
          </button>
        </div>

        <div className="mt-3 grid grid-cols-7 text-center text-xs font-medium text-gray-500">
          {WEEKDAYS.map((day, index) => (
            <span key={index} className="py-1">
              {day}
            </span>
          ))}
        </div>
        <div className="grid grid-cols-7 text-center text-sm">
          {Array.from({ length: firstWeekday }, (_, index) => (
            <span key={`empty-${index}`} />
          ))}
          {Array.from({ length: daysInMonth }, (_, index) => {
            const iso = isoOf(shown.year, shown.month, index + 1)
            const past = iso < today
            const isSelected = iso === selected
            return (
              <button
                key={iso}
                type="button"
                disabled={past}
                aria-pressed={isSelected}
                aria-label={formatDay(`${iso}T12:00:00Z`)}
                onClick={() => onSelect(iso)}
                className={`m-0.5 aspect-square font-medium ${
                  isSelected
                    ? 'bg-brand-navy text-white'
                    : past
                      ? 'text-gray-300'
                      : `text-brand-navy hover:bg-brand-yellow/40 ${iso === today ? 'underline decoration-brand-orange decoration-2 underline-offset-4' : ''}`
                }`}
              >
                {index + 1}
              </button>
            )
          })}
        </div>
      </div>
    </div>
  )
}

function QuickChoice({
  label,
  date,
  selected,
  onSelect,
}: {
  label: string
  date: string
  selected?: string
  onSelect: (date: string) => void
}) {
  const isSelected = date === selected
  return (
    <button
      type="button"
      aria-pressed={isSelected}
      onClick={() => onSelect(date)}
      className={`flex-1 border p-4 text-left transition-colors sm:flex-none ${
        isSelected ? 'border-brand-navy bg-brand-navy text-white' : 'border-gray-200 hover:border-brand-navy'
      }`}
    >
      <span className="block font-semibold">{label}</span>
      <span className={`block text-sm ${isSelected ? 'text-white/75' : 'text-gray-500'}`}>
        {formatDay(`${date}T12:00:00Z`)}
      </span>
    </button>
  )
}
