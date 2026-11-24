/*
 * Going back to the web UI through the browser history instead of a link. The web UI's page is then restored as the
 * user left it (back/forward cache), without loading the app again, and it animates back to the landing page.
 * Uses the Navigation API (Chrome, Edge); where it is missing, "Back to home" stays a plain link.
 */

const APP_ENTRY_KEY = 'joyride.appEntryKey'

/**
 * Called on a page opened from the web UI: remembers its history entry. It is the first of Keycloak's entries in a
 * row (navigation.entries() lists only the same-origin entries around the current one), so the web UI is just before.
 */
export function rememberAppEntry(): void {
  try {
    const entry = typeof navigation === 'undefined' ? null : navigation.currentEntry
    if (entry) sessionStorage.setItem(APP_ENTRY_KEY, entry.key)
  } catch {
    // No storage (e.g. blocked site data): "Back to home" stays a plain link
  }
}

/** How many steps back in the history the web UI's page is, or null when that is not known. */
export function stepsBackToApp(): number | null {
  try {
    if (typeof navigation === 'undefined' || !navigation.currentEntry) return null
    const first = navigation.entries()[0]
    if (!first || sessionStorage.getItem(APP_ENTRY_KEY) !== first.key) return null
    return navigation.currentEntry.index + 1
  } catch {
    return null
  }
}
