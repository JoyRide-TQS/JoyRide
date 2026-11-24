import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClientProvider } from '@tanstack/react-query'
import { ReactQueryDevtools } from '@tanstack/react-query-devtools'
import './index.css'
import { App } from './App'
import { KeycloakAuthProvider } from './contexts/KeycloakAuthProvider'
import { queryClient } from './queryClient'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      {/* Login with Keycloak; provides the current user (useAuth) and the API access token */}
      <KeycloakAuthProvider>
        <App />
      </KeycloakAuthProvider>
      {/* Only shown in development; removed from the production build */}
      <ReactQueryDevtools initialIsOpen={false} />
    </QueryClientProvider>
  </StrictMode>,
)
