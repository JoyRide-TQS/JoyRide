import { flushSync } from 'react-dom'

type StageSetter = (leaving: boolean) => void

let stage: StageSetter | null = null

/**
 * The home page registers itself here while it is shown: only from there does going to Keycloak's login or
 * sign-up page animate (the landing content moves to the left half, see AuthSplitPreview). Returns the cleanup.
 */
export function registerAuthStage(setter: StageSetter): () => void {
  stage = setter
  return () => {
    if (stage === setter) stage = null
  }
}

/** Below this width there is no room for two halves (Tailwind's lg breakpoint) */
const LARGE_SCREEN = '(min-width: 64rem)'

/** The split-screen animation can play: large screen, view transitions supported, no reduced-motion preference */
function canAnimate(): boolean {
  return (
    typeof document.startViewTransition === 'function' &&
    window.matchMedia(LARGE_SCREEN).matches &&
    !window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

/**
 * Runs `go` (the redirect to Keycloak) after the split-screen animation, when there is one: on the home page, on a
 * large screen, in a browser with view transitions and for users who do not prefer reduced motion. Otherwise it
 * redirects at once. Keycloak's page opens with the same layout, so the two pages look like one movement.
 * `go` is told whether Keycloak is opened from the home page: only then may Keycloak's "Back to home" go back in
 * the history (withHomeHint).
 */
export function leaveForAuth(go: (fromHome: boolean) => void): void {
  const setter = stage
  if (setter === null || !canAnimate()) {
    go(setter !== null)
    return
  }
  const transition = document.startViewTransition(() => flushSync(() => setter(true)))
  // Redirect when the animation ends, or at once if the browser skips it
  void transition.finished.finally(() => go(true))
}

/**
 * Tells Keycloak's page that the home page opened it (projI/keycloak-theme/src/main.tsx), so its "Back to home"
 * can go back in the history to the home page instead of loading the app again. Keycloak ignores the parameter.
 */
export function withHomeHint(keycloakUrl: string): string {
  const url = new URL(keycloakUrl)
  url.searchParams.set('joyride_from', 'home')
  return url.href
}

/**
 * Back from Keycloak's "Back to home", which goes back in the history: the browser restores the home page as it was
 * left, showing the split screen, and the landing content animates back to its place (the reverse movement).
 */
export function returnFromAuth(setLeaving: StageSetter): void {
  if (!canAnimate()) {
    setLeaving(false)
    return
  }
  document.startViewTransition(() => flushSync(() => setLeaving(false)))
}
