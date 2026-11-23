import { useEffect } from 'react'
import { RouterProvider, createRouter } from '@tanstack/react-router'
import { useAuth } from './hooks/useAuth'
import { RouteErrorPage } from './pages/RouteErrorPage'
import { queryClient } from './queryClient'
import { routeTree } from './routeTree.gen'

const router = createRouter({
  routeTree,
  context: { queryClient, auth: undefined! },
  defaultPreload: 'intent',
  // Crashes, failed loads and another role's area (403); the root route also shows NotFoundPage for unknown URLs
  defaultErrorComponent: RouteErrorPage,
})

declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router
  }
}

export function App() {
  const auth = useAuth()

  useEffect(() => {
    router.invalidate()
  }, [auth])

  return <RouterProvider router={router} context={{ auth }} />
}
