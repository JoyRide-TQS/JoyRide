/*
 * Convention: routes + pages.
 * - src/routes/ only connects URLs to pages: path, params, loader (data), access checks. No UI here.
 *   The folder structure is the URL: routes/operator/vehicles.tsx is /operator/vehicles,
 *   routes/operator/vehicles.$vehicleId.tsx is /operator/vehicles/:vehicleId.
 * - src/pages/ holds the UI of each page, one folder per area (tourist/, operator/, admin/).
 * - src/components/ holds UI pieces shared by several pages.
 */
import type { QueryClient } from '@tanstack/react-query'
import { createRootRouteWithContext } from '@tanstack/react-router'
import { RootLayout } from '../components/layout/RootLayout'
import { NotFoundPage } from '../pages/NotFoundPage'

/** Available to every route's loader, e.g. to prefetch data with queryClient.ensureQueryData(...) */
interface RouterContext {
  queryClient: QueryClient
}

export const Route = createRootRouteWithContext<RouterContext>()({
  component: RootLayout,
  notFoundComponent: NotFoundPage,
})
