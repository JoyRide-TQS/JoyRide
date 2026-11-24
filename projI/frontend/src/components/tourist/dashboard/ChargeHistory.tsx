import { useLayoutEffect, useRef, useState } from 'react'
import type { ChargeEntry } from '../../../types/dashboard'
import { chargeDescription, methodLabel } from '../../../utils/dashboard'
import { formatDay, formatPrice, formatTime } from '../../../utils/tripFormat'

/** The newest payments and refunds shown at once; the older ones are reached by scrolling inside the card. */
const VISIBLE_ENTRIES = 5

/**
 * AC2: the tourist's payments and refunds, newest first. A payment takes money out (−), a refund gives it back (+);
 * a refund the payment provider has not taken yet is "in progress". The card shows the newest five; the rest scroll
 * inside it.
 */
export function ChargeHistory({ entries }: { entries: ChargeEntry[] }) {
  const older = entries.length - VISIBLE_ENTRIES
  const { listRef, maxHeight } = useHeightOfFirst<HTMLUListElement>(VISIBLE_ENTRIES, entries.length)

  return (
    <section aria-labelledby="charge-history" className="border border-gray-200 bg-white p-6 shadow-sm">
      <h2 id="charge-history" className="text-lg font-semibold text-brand-navy">
        Payments and refunds
      </h2>
      {entries.length === 0 ? (
        <p className="mt-4 text-sm text-gray-600">No payments yet. Your payments and refunds will show here.</p>
      ) : (
        <>
          <ul
            ref={listRef}
            style={{ maxHeight }}
            // Scrollable, so it can be reached and scrolled with the keyboard too
            {...(older > 0 && { tabIndex: 0, 'aria-label': 'Payments and refunds, newest first' })}
            className={`relative mt-2 divide-y divide-gray-100 ${older > 0 ? 'overflow-y-auto pr-2' : ''}`}
          >
            {entries.map((entry) => (
              <li key={`${entry.type}-${entry.id}`}>
                <ChargeRow entry={entry} />
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  )
}

/**
 * The height of the list's first `count` items, to show only them and scroll to the others; undefined (no limit)
 * while it has no more items than that. Measured, not fixed, as a row grows with a long title or larger text; measured
 * again when the list changes size (e.g. the window is resized).
 */
function useHeightOfFirst<T extends HTMLElement>(count: number, itemCount: number) {
  const listRef = useRef<T>(null)
  const [maxHeight, setMaxHeight] = useState<number | undefined>(undefined)

  useLayoutEffect(() => {
    const list = listRef.current
    if (!list) return
    const measure = () => {
      const last = list.children[count - 1] as HTMLElement | undefined
      // offsetTop is from the list, as it is positioned (relative)
      setMaxHeight(itemCount > count && last ? last.offsetTop + last.offsetHeight : undefined)
    }
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(list)
    return () => observer.disconnect()
  }, [count, itemCount])

  return { listRef, maxHeight }
}

function ChargeRow({ entry }: { entry: ChargeEntry }) {
  const isRefund = entry.type === 'REFUND'
  return (
    <div className="flex items-start gap-3 py-3">
      <span
        aria-hidden
        className={`flex h-8 w-8 shrink-0 items-center justify-center text-lg font-bold ${
          isRefund ? 'bg-green-100 text-green-700' : 'bg-brand-navy/10 text-brand-navy'
        }`}
      >
        {isRefund ? '+' : '−'}
      </span>
      <div className="min-w-0 flex-1">
        <p className="truncate font-medium text-brand-navy" title={entry.tripTitles.join(', ')}>
          {chargeDescription(entry)}
        </p>
        <p className="text-xs text-gray-500">
          {isRefund ? `Refund ${entry.percent ?? 0}%` : 'Payment'} · {methodLabel(entry.method)}
        </p>
        <p className="text-xs text-gray-500">
          {formatDay(entry.at)} · {formatTime(entry.at)}
          {isRefund && entry.refundStatus === 'PENDING' && (
            <span className="ml-2 bg-brand-yellow/30 px-1.5 py-0.5 font-medium text-brand-navy">In progress</span>
          )}
        </p>
      </div>
      <p className={`shrink-0 font-semibold ${isRefund ? 'text-green-700' : 'text-brand-navy'}`}>
        <span className="sr-only">{isRefund ? 'Refunded ' : 'Paid '}</span>
        {isRefund ? '+' : '−'}
        {formatPrice(entry.amount)}
      </p>
    </div>
  )
}
