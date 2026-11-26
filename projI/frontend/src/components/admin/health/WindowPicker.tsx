import type { HistoryWindow } from '../../../types/systemHealth'
import { HISTORY_WINDOWS } from '../../../utils/healthFormat'

/** The one selector of the System Health page's window (1 h, 24 h, 7 days); it controls every section below it. */
export function WindowPicker({ value, onChange }: { value: HistoryWindow; onChange: (window: HistoryWindow) => void }) {
  return (
    <div role="group" aria-label="Time window" className="inline-flex border border-gray-300 bg-white">
      {HISTORY_WINDOWS.map((option) => (
        <button
          key={option.value}
          type="button"
          aria-pressed={option.value === value}
          onClick={() => onChange(option.value)}
          className="border-l border-gray-300 px-3 py-1.5 text-sm text-gray-700 first:border-l-0 hover:bg-gray-50 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-navy aria-pressed:bg-brand-navy aria-pressed:font-semibold aria-pressed:text-white"
        >
          {option.label}
        </button>
      ))}
    </div>
  )
}
