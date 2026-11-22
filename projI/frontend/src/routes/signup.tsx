import { createFileRoute } from '@tanstack/react-router'
import { AuthRedirectPage } from '../pages/AuthRedirectPage'
import { openAuthPage } from '../utils/openAuthPage'

/** Short address of Keycloak's sign-up page (e.g. to share it); see utils/openAuthPage.ts. */
export const Route = createFileRoute('/signup')({
  beforeLoad: ({ context, preload }) => openAuthPage(context.auth, 'signup', preload),
  component: () => <AuthRedirectPage label="Opening the sign-up page…" />,
})
