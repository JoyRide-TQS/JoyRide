import { QueryClient } from '@tanstack/react-query'

/**
 * The single TanStack Query client of the app: it caches the data fetched from the backend API.
 * Shared with the router (see main.tsx), so route loaders can prefetch data with it.
 */
export const queryClient = new QueryClient()
