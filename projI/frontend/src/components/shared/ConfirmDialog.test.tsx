import { fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ConfirmDialog } from './ConfirmDialog'

// jsdom has no modal dialogs: these stand in for the browser's, only opening and closing the element
const showModal = vi.fn(function (this: HTMLDialogElement) {
  this.open = true
})

function renderDialog(pending: boolean) {
  const onCancel = vi.fn()
  render(
    <ConfirmDialog
      open
      title="Cancel the trip?"
      confirmLabel="Cancel trip"
      pending={pending}
      onConfirm={vi.fn()}
      onCancel={onCancel}
    >
      It cannot be undone.
    </ConfirmDialog>,
  )
  return { dialog: screen.getByRole<HTMLDialogElement>('dialog'), onCancel }
}

/** What the browser does on Escape: a cancel event, then it closes the dialog and fires close. */
function browserCloses(dialog: HTMLDialogElement) {
  dialog.open = false
  fireEvent(dialog, new Event('close'))
}

describe('ConfirmDialog', () => {
  beforeEach(() => {
    showModal.mockClear()
    HTMLDialogElement.prototype.showModal = showModal
  })

  afterEach(() => {
    Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal')
  })

  it('closes on Escape when no action is running', () => {
    const { dialog, onCancel } = renderDialog(false)

    const notPrevented = fireEvent(dialog, new Event('cancel', { cancelable: true }))
    browserCloses(dialog)

    expect(notPrevented).toBe(true)
    expect(onCancel).toHaveBeenCalledOnce()
  })

  it('stops Escape while the action is running', () => {
    const { dialog, onCancel } = renderDialog(true)

    const notPrevented = fireEvent(dialog, new Event('cancel', { cancelable: true }))

    expect(notPrevented).toBe(false)
    expect(onCancel).not.toHaveBeenCalled()
  })

  it('opens again if the browser closes it while the action is running', () => {
    const { dialog, onCancel } = renderDialog(true)

    browserCloses(dialog)

    expect(showModal).toHaveBeenCalledTimes(2)
    expect(dialog.open).toBe(true)
    expect(onCancel).not.toHaveBeenCalled()
  })

  it('ignores the close button and the backdrop while the action is running', () => {
    const { dialog, onCancel } = renderDialog(true)

    fireEvent.click(screen.getByRole('button', { name: 'Close', hidden: true }))
    fireEvent.click(dialog)

    expect(onCancel).not.toHaveBeenCalled()
  })
})
