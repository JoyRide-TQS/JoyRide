import type { ReactNode } from 'react'
import { primaryButton } from './ui'
import { apiErrorMessage } from '../../services/ApiError'

/** Title of a page, with its main action on the right. */
export function PageHeader({ eyebrow, title, children }: { eyebrow: string; title: string; children?: ReactNode }) {
  return (
    <header className="flex flex-wrap items-end justify-between gap-4">
      <div>
        <p className="font-semibold text-brand-orange-dark">{eyebrow}</p>
        <h1 className="mt-1 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">{title}</h1>
      </div>
      {children}
    </header>
  )
}

/** Grey stand-ins while a list loads. */
export function LoadingBlocks({ label, count = 3 }: { label: string; count?: number }) {
  return (
    <ul aria-label={label} className="mt-6 grid gap-6 sm:grid-cols-2 xl:grid-cols-3">
      {Array.from({ length: count }, (_, index) => (
        <li key={index} className="space-y-3 border border-gray-200 bg-white p-5 motion-safe:animate-pulse">
          <div className="h-5 w-2/3 bg-gray-200" />
          <div className="h-4 w-4/5 bg-gray-200" />
          <div className="h-4 w-1/2 bg-gray-200" />
        </li>
      ))}
    </ul>
  )
}

interface LoadErrorProps {
  title: string
  /** The failed request's error: the API's reason is shown */
  error: unknown
  /** Shown instead of the API's reason (e.g. "This trip does not exist.") */
  message?: string
  /** Without it there is no button: trying again would not help */
  onRetry?: () => void
  retryLabel?: string
  /** The space above it; mt-6 by default */
  className?: string
}

/** A request failed: what could not be loaded, the reason, and a way to try again. */
export function LoadError({ title, error, message, onRetry, retryLabel = 'Try again', className = 'mt-6' }: LoadErrorProps) {
  return (
    <div role="alert" className={`${className} border border-red-300 bg-red-50 px-6 py-5 text-red-800`}>
      <p className="font-semibold">{title}</p>
      <p className="mt-1 text-sm">{message ?? apiErrorMessage(error, 'Something went wrong. Check your connection.')}</p>
      {onRetry && (
        <button type="button" onClick={onRetry} className={`${primaryButton} mt-4`}>
          {retryLabel}
        </button>
      )}
    </div>
  )
}

/** An empty list: the logo's three slanted stripes, a message and, optionally, what to do next. */
export function EmptyState({ title, text, children }: { title: string; text?: string; children?: ReactNode }) {
  return (
    <div className="mt-6 flex flex-col items-center border border-dashed border-gray-300 px-6 py-16 text-center">
      <span aria-hidden="true" className="flex gap-1.5">
        <span className="h-8 w-2 -skew-x-[20deg] bg-brand-yellow" />
        <span className="h-8 w-3 -skew-x-[20deg] bg-brand-orange" />
        <span className="h-8 w-2 -skew-x-[20deg] bg-brand-navy" />
      </span>
      <p className="mt-4 text-lg font-semibold text-brand-navy">{title}</p>
      {text && <p className="mt-1 max-w-md text-sm text-gray-600">{text}</p>}
      {children && <div className="mt-6">{children}</div>}
    </div>
  )
}

/** A message about the last action, at the top of the page; it can be dismissed. */
export function Notice({ tone, children, onDismiss }: { tone: 'error' | 'success'; children: ReactNode; onDismiss: () => void }) {
  const colours = tone === 'error' ? 'border-red-300 bg-red-50 text-red-800' : 'border-emerald-300 bg-emerald-50 text-emerald-800'
  return (
    <div
      role={tone === 'error' ? 'alert' : 'status'}
      className={`mt-6 flex items-start justify-between gap-4 border px-5 py-3 text-sm ${colours}`}
    >
      <div>{children}</div>
      <button type="button" onClick={onDismiss} className="shrink-0 font-medium underline">
        Dismiss
      </button>
    </div>
  )
}
