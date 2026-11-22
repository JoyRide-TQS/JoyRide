import type { MouseEvent } from 'react'
import { stepsBackToApp } from './appHistory'

/** How long the form takes to slide out (kc-card-out in index.css) before going back */
const LEAVE_MS = 280

/**
 * Goes back in the history to the web UI's page when it is known (appHistory.ts), after the form slides out, so the
 * web UI is restored without loading again and animates back to the landing page. Otherwise the link is followed.
 */
function goBackToApp(event: MouseEvent<HTMLAnchorElement>) {
  const steps = stepsBackToApp()
  if (steps === null || event.ctrlKey || event.metaKey || event.shiftKey || event.button !== 0) {
    return
  }
  event.preventDefault()
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  if (!reducedMotion) document.documentElement.dataset.leaving = 'true'
  window.setTimeout(() => history.go(-steps), reducedMotion ? 0 : LEAVE_MS)
}

/**
 * Way back to the web UI's home page (the client's base URL), at the top of the form side (the right half on large
 * screens). An orange square with an arrow; on hover or keyboard focus a navy ribbon with "Back to home" unrolls
 * from it (.back-ribbon in index.css). On touch screens, which have no hover, the ribbon is always unrolled.
 * The text is always in the page, so screen readers read the link as "Back to home".
 */
export function BackToApp({ appUrl }: { appUrl?: string }) {
  if (!appUrl) {
    return null
  }
  return (
    <a href={appUrl} onClick={goBackToApp} className="back-ribbon absolute top-4 left-4 lg:left-[calc(50%+1.5rem)]">
      <span className="back-ribbon-arrow">
        <svg
          aria-hidden="true"
          viewBox="0 0 20 20"
          fill="none"
          stroke="currentColor"
          strokeWidth="2.25"
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-5 w-5"
        >
          <path d="M16 10H4M9 5l-5 5 5 5" />
        </svg>
      </span>
      <span className="back-ribbon-label">
        <span className="back-ribbon-clip">
          <span className="back-ribbon-text">Back to home</span>
        </span>
      </span>
    </a>
  )
}
