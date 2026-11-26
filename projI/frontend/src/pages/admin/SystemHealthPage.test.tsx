import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { getHistory, getSystemHealth, listOutages } from '../../services/systemHealth'
import type { ComponentHealth, HealthHistory, SystemHealth } from '../../types/systemHealth'
import { SystemHealthPage } from './SystemHealthPage'

vi.mock('../../services/systemHealth', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../services/systemHealth')>()),
  getSystemHealth: vi.fn(),
  getHistory: vi.fn(),
  listOutages: vi.fn(),
}))

const CHECKED = '2026-12-01T10:00:00Z'

function component(name: string, status: ComponentHealth['status'], reason: string | null = null): ComponentHealth {
  return {
    component: name === 'Database' ? 'DATABASE' : 'BACKEND',
    name,
    status,
    reason,
    since: '2026-12-01T09:22:00Z',
    checkedAt: CHECKED,
    responseTimeMs: status === 'DOWN' ? 5000 : 12,
  }
}

function health(...components: ComponentHealth[]): SystemHealth {
  const down = components.some((each) => each.status === 'DOWN')
  return { status: down ? 'DOWN' : 'UP', checkedAt: CHECKED, components }
}

const history: HealthHistory = {
  window: 'HOUR',
  from: '2026-12-01T09:00:00Z',
  to: CHECKED,
  buckets: [
    { start: '2026-12-01T09:00:00Z', end: '2026-12-01T09:30:00Z', components: [] },
    {
      start: '2026-12-01T09:30:00Z',
      end: CHECKED,
      components: [{ component: 'BACKEND', averageMs: 12, maxMs: 15, worst: 'UP', checks: 2 }],
    },
  ],
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <SystemHealthPage />
    </QueryClientProvider>,
  )
}

describe('SystemHealthPage', () => {
  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true, now: Date.parse('2026-12-01T10:00:05Z') })
    vi.mocked(getHistory).mockResolvedValue(history)
    vi.mocked(listOutages).mockResolvedValue([])
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('says how long each component has had its status and when it was checked, without an empty Reason column', async () => {
    vi.mocked(getSystemHealth).mockResolvedValue(health(component('Backend API', 'UP'), component('Database', 'UP')))

    renderPage()

    const table = await screen.findByRole('table')
    expect(within(table).queryByRole('columnheader', { name: 'Reason' })).not.toBeInTheDocument()
    expect(within(table).getAllByText('for 38 min')).toHaveLength(2)
    expect(screen.getByText('5 s ago')).toBeInTheDocument()
  })

  it('shows the Reason column when a component is not up', async () => {
    vi.mocked(getSystemHealth).mockResolvedValue(
      health(component('Backend API', 'UP'), component('Database', 'DOWN', 'Connection refused')),
    )

    renderPage()

    const table = await screen.findByRole('table')
    expect(within(table).getByRole('columnheader', { name: 'Reason' })).toBeInTheDocument()
    expect(within(table).getByText('Connection refused')).toBeInTheDocument()
  })

  it('has one window for every section: choosing 24 h reloads the response times and the outages', async () => {
    vi.mocked(getSystemHealth).mockResolvedValue(health(component('Backend API', 'UP')))
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    renderPage()
    await screen.findByRole('table')
    expect(screen.getByRole('button', { name: '1 h' })).toHaveAttribute('aria-pressed', 'true')

    await user.click(screen.getByRole('button', { name: '24 h' }))

    expect(screen.getByRole('button', { name: '24 h' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('button', { name: '1 h' })).toHaveAttribute('aria-pressed', 'false')
    await vi.waitFor(() => {
      expect(getHistory).toHaveBeenCalledWith('DAY', expect.anything())
      expect(listOutages).toHaveBeenCalledWith('DAY', expect.anything())
    })
    expect(await screen.findByText('No component was down in the last 24 hours.')).toBeInTheDocument()
  })
})
