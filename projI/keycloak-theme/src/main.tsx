import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { KcPage } from './kc.gen'
import { rememberAppEntry } from './login/appHistory'

// Opened from the web UI (another origin), not by Keycloak itself (a wrong password, login <-> sign-up): the form
// slides in to finish the web UI's split-screen animation (index.css). Set before the first paint.
if (document.referrer && new URL(document.referrer).origin !== window.location.origin) {
  document.documentElement.dataset.fromApp = 'true'
  // Opened by the web UI's home page (it adds joyride_from=home, see withHomeHint in projI/frontend): "Back to home"
  // can go back in the history to it (login/appHistory.ts). From other pages, e.g. /login, it stays a plain link,
  // as going back would return to a page that opens Keycloak again.
  if (new URLSearchParams(window.location.search).get('joyride_from') === 'home') {
    rememberAppEntry()
  }
}

// Restored from the back/forward cache after "Back to home" (forward button): show the form again
window.addEventListener('pageshow', (event) => {
  if (event.persisted) delete document.documentElement.dataset.leaving
})

// To preview a page with `npm run dev` (no Keycloak needed), uncomment this block and pick a pageId
// ("login.ftl", "register.ftl", "error.ftl", ...). Comment it back before building the theme.
/*
import { getKcContextMock } from './login/KcPageStory'

if (import.meta.env.DEV) {
  window.kcContext = getKcContextMock({ pageId: 'register.ftl', overrides: {} })
}
*/

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    {window.kcContext ? <KcPage kcContext={window.kcContext} /> : <h1>No Keycloak context</h1>}
  </StrictMode>,
)
