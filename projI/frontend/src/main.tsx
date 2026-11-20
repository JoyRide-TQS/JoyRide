import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClientProvider } from '@tanstack/react-query'
import { ReactQueryDevtools } from '@tanstack/react-query-devtools'
import './index.css'
import { App } from './App'
import { FakeAuthProvider } from './contexts/FakeAuthProvider'
import { queryClient } from './queryClient'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      {/* Temporary login until Keycloak is set up */}
      <FakeAuthProvider>
        <App />
      </FakeAuthProvider>
      {/* Only shown in development; removed from the production build */}
      <ReactQueryDevtools initialIsOpen={false} />
    </QueryClientProvider>
  </StrictMode>,
)
