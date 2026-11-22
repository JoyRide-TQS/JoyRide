/** Shown for a moment at /login and /signup while the browser opens Keycloak's page (see utils/openAuthPage.ts). */
export function AuthRedirectPage({ label }: { label: string }) {
  return (
    <p role="status" className="px-6 py-24 text-center text-gray-600">
      {label}
    </p>
  )
}
