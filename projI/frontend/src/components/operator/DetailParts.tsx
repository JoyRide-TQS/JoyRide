import type { ReactNode } from 'react'
import { Link, useCanGoBack, useRouter, type LinkProps } from '@tanstack/react-router'
import { ApiError, apiErrorMessage } from '../../services/ApiError'
import { ChevronIcon } from '../shared/icons'
import { primaryButton } from '../shared/ui'

const BACK_LINK =
  'inline-flex items-center gap-1 text-sm font-medium text-gray-600 hover:text-brand-navy ' +
  'focus-visible:outline-2 focus-visible:outline-brand-navy'

/** Back to the list the operator came from (keeping its scroll), or to the list when the page was opened directly. */
export function BackLink({ to, children }: { to: LinkProps['to']; children: ReactNode }) {
  const router = useRouter()
  const canGoBack = useCanGoBack()
  const content = (
    <>
      <ChevronIcon direction="left" className="h-4 w-4" />
      {children}
    </>
  )
  if (canGoBack) {
    return (
      <button type="button" onClick={() => router.history.back()} className={BACK_LINK}>
        {content}
      </button>
    )
  }
  return (
    <Link to={to} className={BACK_LINK}>
      {content}
    </Link>
  )
}

/** Grey stand-in for a details page while it loads. */
export function LoadingDetails({ label }: { label: string }) {
  return (
    <div aria-label={label} className="mt-6 motion-safe:animate-pulse">
      <div className="h-4 w-40 bg-gray-200" />
      <div className="mt-3 h-9 w-2/3 bg-gray-200" />
      <div className="mt-8 grid gap-8 md:grid-cols-12 md:gap-10">
        <div className="h-96 bg-gray-200 md:col-span-7" />
        <div className="h-96 bg-gray-200 md:col-span-5" />
      </div>
    </div>
  )
}

/** The item could not be loaded: it does not exist (404), it belongs to another company (403), or no connection. */
export function DetailsError({ what, error, onRetry }: { what: string; error: Error; onRetry: () => void }) {
  const status = error instanceof ApiError ? error.status : undefined
  const title =
    status === 404 ? `${what} not found` : status === 403 ? `This ${what.toLowerCase()} is not yours` : `Could not load the ${what.toLowerCase()}`
  const text =
    status === 404
      ? `This ${what.toLowerCase()} does not exist.`
      : status === 403
        ? `It belongs to another company.`
        : apiErrorMessage(error, error.message)
  return (
    <div role="alert" className="mt-6 border border-red-300 bg-red-50 px-6 py-5 text-red-800">
      <p className="font-semibold">{title}</p>
      <p className="mt-1 text-sm">{text}</p>
      {status !== 404 && status !== 403 && (
        <button type="button" onClick={onRetry} className={`${primaryButton} mt-4`}>
          Try again
        </button>
      )}
    </div>
  )
}

/** A labelled value in a details panel. */
export function DetailRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex items-start justify-between gap-4 py-3">
      <dt className="text-sm text-gray-500">{label}</dt>
      <dd className="text-right text-sm font-medium text-gray-800">{children}</dd>
    </div>
  )
}

/** A card on the side of a details page: a title, an optional action next to it, and its content. */
export function DetailCard({
  id,
  title,
  action,
  children,
}: {
  /** The heading's id, which names the section */
  id: string
  title: string
  action?: ReactNode
  children: ReactNode
}) {
  const heading = (
    <h2 id={id} className="text-lg font-semibold text-brand-navy">
      {title}
    </h2>
  )
  return (
    <section aria-labelledby={id} className="border border-gray-200 bg-white p-6">
      {action ? (
        <div className="flex flex-wrap items-center justify-between gap-3">
          {heading}
          {action}
        </div>
      ) : (
        heading
      )}
      {children}
    </section>
  )
}
