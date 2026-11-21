import { createFileRoute } from '@tanstack/react-router'
import { ContactPage } from '../pages/ContactPage'

/** Contact form for companies that want to join JoyRide; open to everyone. */
export const Route = createFileRoute('/contact')({
  component: ContactPage,
})
