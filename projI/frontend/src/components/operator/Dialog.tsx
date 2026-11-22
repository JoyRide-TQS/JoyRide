import { useEffect, useId, useRef, type ReactNode } from 'react'
import { CloseIcon } from '../tourist/icons'

interface DialogProps {
  open: boolean
  title: string
  onClose: () => void
  children: ReactNode
  /** Wider dialogs for forms; the default fits a short question */
  size?: 'sm' | 'lg'
}

/**
 * A modal window on top of the page (the browser's <dialog>): it keeps the keyboard focus inside, closes on Escape,
 * on ×, or on a click on the dimmed page around it.
 */
export function Dialog({ open, title, onClose, children, size = 'sm' }: DialogProps) {
  const ref = useRef<HTMLDialogElement>(null)
  const titleId = useId()

  useEffect(() => {
    const dialog = ref.current
    if (!dialog) return
    if (open && !dialog.open) dialog.showModal()
    if (!open && dialog.open) dialog.close()
  }, [open])

  return (
    <dialog
      ref={ref}
      aria-labelledby={titleId}
      onClose={onClose}
      // A click on the backdrop lands on the <dialog> element itself, never on its content
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
      className={`m-auto w-[calc(100%-2rem)] border border-gray-200 bg-white p-0 text-gray-900 shadow-2xl backdrop:bg-brand-navy/40 ${
        size === 'lg' ? 'max-w-2xl' : 'max-w-md'
      }`}
    >
      {open && (
        <div className="p-6 sm:p-8">
          <div className="flex items-start justify-between gap-4">
            <h2 id={titleId} className="text-xl font-semibold text-brand-navy">
              {title}
            </h2>
            <button
              type="button"
              aria-label="Close"
              onClick={onClose}
              className="-mt-1 -mr-2 p-1.5 text-gray-400 hover:bg-gray-100 hover:text-brand-navy"
            >
              <CloseIcon className="h-5 w-5" />
            </button>
          </div>
          <div className="mt-5">{children}</div>
        </div>
      )}
    </dialog>
  )
}
