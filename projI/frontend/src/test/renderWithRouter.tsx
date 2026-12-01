import type { ReactNode } from 'react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import {
  createMemoryHistory,
  createRootRoute,
  createRoute,
  createRouter,
  Outlet,
  RouterProvider,
} from '@tanstack/react-router'
import { render } from '@testing-library/react'
import { AuthContext, type AuthState, type Role } from '../contexts/AuthContext'

/** A logged-in user with these roles, for tests; login and logout do nothing. */
export function authAs(roles: Role[], id = 'user-1'): AuthState {
  return {
    user: { id, name: 'Test User', email: 'test@example.test', roles, companyId: null },
    authenticated: true,
    error: null,
    hasRole: (role) => roles.includes(role),
    login: () => undefined,
    register: () => undefined,
    logout: () => undefined,
  }
}

/**
 * Renders this element above a page, at this address, with a router that knows the given paths (each an empty page),
 * a fresh query cache and the given user: enough for links to know which one is current.
 */
export function renderWithRouter(element: ReactNode, { path, paths, auth }: { path: string; paths: string[]; auth: AuthState }) {
  const rootRoute = createRootRoute({
    component: () => (
      <>
        {element}
        <Outlet />
      </>
    ),
  })
  const pages = paths.map((pagePath) =>
    createRoute({ getParentRoute: () => rootRoute, path: pagePath, component: () => <p>Page {pagePath}</p> }),
  )
  const router = createRouter({
    routeTree: rootRoute.addChildren(pages),
    history: createMemoryHistory({ initialEntries: [path] }),
  })
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <AuthContext.Provider value={auth}>
        <RouterProvider router={router} />
      </AuthContext.Provider>
    </QueryClientProvider>,
  )
}
