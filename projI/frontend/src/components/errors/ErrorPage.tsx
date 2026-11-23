import { useEffect, type ReactNode } from 'react'
import { ErrorIllustration, type ErrorScene } from './ErrorIllustration'

interface ErrorPageProps {
  /** The HTTP-like code shown big, e.g. 404; none for errors without one (offline) */
  code?: number
  title: string
  message: ReactNode
  scene: ErrorScene
  /** The browser tab's title, without " · JoyRide" */
  tabTitle: string
  /** The buttons and links that lead on (primaryButton first) */
  actions: ReactNode
  /** Only in development: what went wrong, for the developer */
  details?: unknown
  /** Crashes are announced to screen readers; a missing page is not urgent */
  alert?: boolean
}

/**
 * The look shared by every error page (404, 403, 500, offline): a big navy code with a yellow highlight, a short
 * title and message, the ways forward, and a picture of a road whose end tells what happened. It is shown inside the
 * app's layout, so the navbar and footer stay and the page is never a dead end.
 */
export function ErrorPage({ code, title, message, scene, tabTitle, actions, details, alert }: ErrorPageProps) {
  useEffect(() => {
    const previous = document.title
    document.title = `${tabTitle} · JoyRide`
    return () => {
      document.title = previous
    }
  }, [tabTitle])

  return (
    <section
      role={alert ? 'alert' : undefined}
      className="mx-auto grid max-w-6xl items-center gap-10 px-6 py-16 lg:grid-cols-2 lg:px-16 lg:py-24"
    >
      <div className="text-center lg:text-left">
        {code !== undefined && (
          <p className="relative isolate inline-block text-8xl leading-none font-bold text-brand-navy sm:text-9xl">
            <span aria-hidden="true" className="absolute inset-x-1 bottom-2 -z-10 h-6 bg-brand-yellow/70 sm:h-8" />
            <span className="sr-only">Error </span>
            {code}
          </p>
        )}
        <h1 className="mt-6 text-3xl leading-tight font-bold text-brand-navy sm:text-4xl">{title}</h1>
        <p className="mx-auto mt-4 max-w-md text-gray-600 lg:mx-0">{message}</p>
        <div className="mt-8 flex flex-wrap justify-center gap-3 lg:justify-start">{actions}</div>
        {import.meta.env.DEV && details !== undefined && <DevDetails error={details} />}
      </div>
      <div className="flex justify-center">
        <ErrorIllustration scene={scene} />
      </div>
    </section>
  )
}

/** The error's message and stack, folded; never in the production build. */
function DevDetails({ error }: { error: unknown }) {
  const text = error instanceof Error ? (error.stack ?? error.message) : String(error)
  return (
    <details className="mt-8 border border-gray-200 bg-gray-50 p-4 text-left text-xs text-gray-700">
      <summary className="cursor-pointer font-semibold">Details (development only)</summary>
      <pre className="mt-3 overflow-x-auto whitespace-pre-wrap">{text}</pre>
    </details>
  )
}
