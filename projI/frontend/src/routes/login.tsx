import { createFileRoute } from '@tanstack/react-router'
import { AuthRedirectPage } from '../pages/AuthRedirectPage'
import { openAuthPage } from '../utils/openAuthPage'

/** Short address of Keycloak's login page (e.g. to share it); see utils/openAuthPage.ts. */
export const Route = createFileRoute('/login')({
  beforeLoad: ({ context, preload }) => openAuthPage(context.auth, 'login', preload),
  component: () => <AuthRedirectPage label="Opening the login page…" />,
})
