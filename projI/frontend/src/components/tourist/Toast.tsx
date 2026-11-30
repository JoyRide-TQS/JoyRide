import { useEffect } from 'react'
import { CloseIcon } from '../shared/icons'

/** How long a toast stays on screen. */
const TOAST_MS = 5000

/**
 * A short message that appears over the page and goes away by itself (or with its close button). Render it with a
 * different `key` for each message, so the countdown starts again for a new message.
 */
export function Toast({ message, onClose }: { message: string; onClose: () => void }) {
  useEffect(() => {
    const timer = setTimeout(onClose, TOAST_MS)
    return () => clearTimeout(timer)
  }, [onClose])

  return (
    <div
      role="status"
      className="fixed top-20 right-6 z-30 flex w-[calc(100%-3rem)] max-w-md items-start gap-3 border-l-4 border-brand-orange bg-brand-navy px-4 py-3 text-sm text-white shadow-lg"
    >
      <p className="flex-1">{message}</p>
      <button
        type="button"
        onClick={onClose}
        aria-label="Close message"
        className="mt-0.5 text-white/70 hover:text-white focus-visible:outline-2 focus-visible:outline-white"
      >
        <CloseIcon />
      </button>
    </div>
  )
}
