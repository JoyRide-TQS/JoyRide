import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { KcPage } from './kc.gen'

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
