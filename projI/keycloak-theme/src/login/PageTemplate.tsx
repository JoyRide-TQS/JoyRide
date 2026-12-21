import { useEffect, type ComponentProps } from 'react'
import Template from 'keycloakify/login/Template'

/** Keycloak's page layout, without the fixed tab order that its login page sets (NFR9, SCRUM-451). */
export function PageTemplate({ children, ...props }: ComponentProps<typeof Template>) {
  return (
    <Template {...props}>
      {children}
      <NaturalTabOrder />
    </Template>
  )
}

/**
 * Removes tabindex 2, 3, ...: with them, the keyboard skips the rest of the page until the form is done. The fields are
 * already in the right order. It is drawn inside the template, which shows nothing until its texts and styles load.
 */
function NaturalTabOrder() {
  useEffect(() => {
    document.querySelectorAll<HTMLElement>('[tabindex]').forEach((element) => {
      if (element.tabIndex > 0) element.removeAttribute('tabindex')
    })
  }, [])
  return null
}
