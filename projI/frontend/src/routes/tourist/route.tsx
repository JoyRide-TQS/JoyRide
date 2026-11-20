import { createFileRoute } from '@tanstack/react-router'
import { TouristLayout } from '../../pages/tourist/TouristLayout'

/** Layout route for every URL under /tourist. */
export const Route = createFileRoute('/tourist')({
  component: TouristLayout,
})
