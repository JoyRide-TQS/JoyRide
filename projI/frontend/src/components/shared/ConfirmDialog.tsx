import type { ReactNode } from 'react'
import { Dialog } from './Dialog'
import { FormError } from './FormParts'
import { dangerButton, primaryButton, secondaryButton } from './ui'

interface ConfirmDialogProps {
  open: boolean
  /** The question ("Retire RT-MOL-03?") */
  title: string
  /** What happens if confirmed */
  children: ReactNode
  confirmLabel: string
  /** The confirm button's text while the action runs ("Cancelling…") */
  pendingLabel?: string
  pending?: boolean
  /** A red confirm button, for what destroys or cannot be undone */
  danger?: boolean
  cancelLabel?: string
  /** Why the action failed, shown above the buttons */
  error?: string | null
  onConfirm: () => void
  onCancel: () => void
}

/**
 * Asks before an action that cannot be undone. While the action runs, both buttons are disabled and the dialog
 * cannot be closed, so its result is never lost.
 */
export function ConfirmDialog({
  open,
  title,
  children,
  confirmLabel,
  pendingLabel = 'Saving…',
  pending = false,
  danger = false,
  cancelLabel = 'Cancel',
  error = null,
  onConfirm,
  onCancel,
}: ConfirmDialogProps) {
  return (
    <Dialog open={open} title={title} onClose={pending ? () => undefined : onCancel}>
      {children}
      <FormError message={error} className="mt-4" />
      <div className="mt-6 flex flex-wrap justify-end gap-3">
        <button type="button" className={secondaryButton} disabled={pending} onClick={onCancel}>
          {cancelLabel}
        </button>
        <button type="button" className={danger ? dangerButton : primaryButton} disabled={pending} onClick={onConfirm}>
          {pending ? pendingLabel : confirmLabel}
        </button>
      </div>
    </Dialog>
  )
}
