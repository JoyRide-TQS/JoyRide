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

function render() {
  createRoot(document.getElementById('root')!).render(
    <StrictMode>
      {window.kcContext ? <KcPage kcContext={window.kcContext} /> : <h1>No Keycloak context</h1>}
    </StrictMode>,
  )
}

// Preview a page with `npm run dev`, without Keycloak: http://localhost:5173/?page=register.ftl (login.ftl by
// default; also error.ftl, ...). Only in development: the theme Keycloak serves never loads the mock.
if (import.meta.env.DEV && !window.kcContext) {
  import('./login/KcPageStory').then(({ getKcContextMock }) => {
    type PageId = Parameters<typeof getKcContextMock>[0]['pageId']
    const pageId = (new URLSearchParams(window.location.search).get('page') ?? 'login.ftl') as PageId
    window.kcContext = getKcContextMock({ pageId, overrides: {} })
    render()
  })
} else {
  render()
}
