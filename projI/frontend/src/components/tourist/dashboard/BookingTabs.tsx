import { useRef, type KeyboardEvent } from 'react'

export type BookingTab = 'past' | 'active'

/** In the order of the layout: past on the left, active on the right. */
const TABS: { id: BookingTab; label: string }[] = [
  { id: 'past', label: 'Past bookings' },
  { id: 'active', label: 'Active bookings' },
]

interface BookingTabsProps {
  selected: BookingTab
  counts: Record<BookingTab, number | null>
  onSelect: (tab: BookingTab) => void
  /** The id of the list each tab shows (its tabpanel) */
  panelId: string
}

/**
 * Past or active bookings: which list the dashboard shows. A tablist, so the arrow keys move between the two tabs.
 */
export function BookingTabs({ selected, counts, onSelect, panelId }: BookingTabsProps) {
  const refs = useRef<Record<BookingTab, HTMLButtonElement | null>>({ past: null, active: null })

  function onKeyDown(event: KeyboardEvent) {
    if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return
    event.preventDefault()
    const other = selected === 'past' ? 'active' : 'past'
    onSelect(other)
    refs.current[other]?.focus()
  }

  return (
    <div role="tablist" aria-label="Your bookings" className="grid grid-cols-2 gap-1.5 bg-gray-100 p-1.5">
      {TABS.map((tab) => {
        const isSelected = tab.id === selected
        const count = counts[tab.id]
        return (
          <button
            key={tab.id}
            ref={(element) => {
              refs.current[tab.id] = element
            }}
            type="button"
            role="tab"
            id={`${panelId}-${tab.id}`}
            aria-selected={isSelected}
            aria-controls={panelId}
            tabIndex={isSelected ? 0 : -1}
            onClick={() => onSelect(tab.id)}
            onKeyDown={onKeyDown}
            className={`px-4 py-4 text-sm font-medium sm:text-base ${
              isSelected
                ? 'bg-white font-semibold text-brand-navy shadow-sm'
                : 'text-gray-600 hover:bg-white/60 hover:text-brand-navy'
            }`}
          >
            {tab.label}
            {count !== null && (
              <span
                className={`ml-2 inline-block min-w-6 px-1.5 text-xs leading-5 ${
                  isSelected ? 'bg-brand-yellow text-brand-navy' : 'bg-gray-200 text-gray-700'
                }`}
              >
                {count}
              </span>
            )}
          </button>
        )
      })}
    </div>
  )
}
