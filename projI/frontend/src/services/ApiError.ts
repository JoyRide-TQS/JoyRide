/**
 * An error returned by the backend API. The backend answers errors as RFC 9457 problem details
 * (title, detail, status and, for invalid forms, one message per field in "errors").
 */
export class ApiError extends Error {
  readonly status: number
  readonly title: string
  readonly detail?: string
  readonly fieldErrors: Record<string, string>

  constructor(status: number, title: string, detail?: string, fieldErrors: Record<string, string> = {}) {
    super(detail ?? title)
    this.name = 'ApiError'
    this.status = status
    this.title = title
    this.detail = detail
    this.fieldErrors = fieldErrors
  }

  get isClientError(): boolean {
    return this.status >= 400 && this.status < 500
  }
}

/** The backend's reason (detail, or title) for an ApiError; the fallback for any other error. */
export function apiErrorMessage(error: unknown, fallback: string): string {
  return error instanceof ApiError ? (error.detail ?? error.title) : fallback
}
