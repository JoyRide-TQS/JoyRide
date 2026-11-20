import { useEffect } from 'react'
import { RouterProvider, createRouter } from '@tanstack/react-router'
import { useAuth } from './hooks/useAuth'
import { queryClient } from './queryClient'
import { routeTree } from './routeTree.gen'

const router = createRouter({
  routeTree,
  context: { queryClient, auth: undefined! },
  defaultPreload: 'intent',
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
