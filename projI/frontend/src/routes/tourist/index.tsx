import { createFileRoute } from '@tanstack/react-router'
import { TouristHomePage } from '../../pages/tourist/TouristHomePage'

export const Route = createFileRoute('/tourist/')({
  component: TouristHomePage,
})
