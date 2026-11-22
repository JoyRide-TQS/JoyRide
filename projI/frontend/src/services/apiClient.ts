import { ApiError } from './ApiError'

/**
 * Single entry point for calls to the JoyRide backend. Use it from TanStack Query, e.g.
 *
 *   useQuery({
 *     queryKey: ['vehicles'],
 *     queryFn: ({ signal }) => api.get<Vehicle[]>('/api/v1/vehicles', signal),
 *   })
 *
 * The backend URL comes from VITE_API_URL (see .env.example); it defaults to the local backend. "/" means the app's own
 * origin, as in the Docker image, where the reverse proxy sends /api to the backend.
 */
const API_URL = (import.meta.env.VITE_API_URL ?? 'http://localhost:8080').replace(/\/+$/, '')

type AccessTokenProvider = () => string | undefined | Promise<string | undefined>

let getAccessToken: AccessTokenProvider = () => undefined

/**
 * Registers where the access token comes from; it is sent as "Authorization: Bearer <token>".
 * Called by the authentication layer (KeycloakAuthProvider); without it no token is sent.
 */
export function setAccessTokenProvider(provider: AccessTokenProvider): void {
  getAccessToken = provider
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  signal?: AbortSignal
}

export async function apiRequest<T>(path: string, { method = 'GET', body, signal }: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  const token = await getAccessToken()
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  let response: Response
  try {
    response = await fetch(`${API_URL}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    })
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw error
    }
    throw new ApiError(0, 'Network error', 'Could not reach the server. Check your connection and try again.')
  }

  if (!response.ok) {
    throw await toApiError(response)
  }
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export const api = {
  get: <T>(path: string, signal?: AbortSignal) => apiRequest<T>(path, { signal }),
  post: <T>(path: string, body?: unknown) => apiRequest<T>(path, { method: 'POST', body }),
  put: <T>(path: string, body?: unknown) => apiRequest<T>(path, { method: 'PUT', body }),
  patch: <T>(path: string, body?: unknown) => apiRequest<T>(path, { method: 'PATCH', body }),
  delete: <T = void>(path: string) => apiRequest<T>(path, { method: 'DELETE' }),
}

interface ProblemDetail {
  title?: string
  detail?: string
  errors?: Record<string, string>
}

async function toApiError(response: Response): Promise<ApiError> {
  const fallbackTitle = response.statusText || `Request failed (${response.status})`
  if (!response.headers.get('Content-Type')?.includes('json')) {
    return new ApiError(response.status, fallbackTitle)
  }
  try {
    const problem = (await response.json()) as ProblemDetail
    return new ApiError(response.status, problem.title ?? fallbackTitle, problem.detail, problem.errors ?? {})
  } catch {
    return new ApiError(response.status, fallbackTitle)
  }
}
