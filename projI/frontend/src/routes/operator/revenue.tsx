import { createFileRoute } from '@tanstack/react-router'
import { RevenuePage } from '../../pages/operator/RevenuePage'

interface RevenueSearch {
  from?: string
  to?: string
}

const ISO_DAY = /^\d{4}-\d{2}-\d{2}$/

function day(value: unknown): string | undefined {
  return typeof value === 'string' && ISO_DAY.test(value) ? value : undefined
}

/** The revenue dashboard (SCRUM-72); ?from=&to= (yyyy-MM-dd) choose the period, the last 30 days without them (AC4). */
export const Route = createFileRoute('/operator/revenue')({
  validateSearch: (search: Record<string, unknown>): RevenueSearch => ({
    from: day(search.from),
    to: day(search.to),
  }),
  component: RevenuePage,
})
