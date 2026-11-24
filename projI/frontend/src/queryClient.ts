import { QueryClient } from '@tanstack/react-query'
import { ApiError } from './services/ApiError'

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (failureCount, error) => !(error instanceof ApiError && error.isClientError) && failureCount < 2,
    },
  },
})
