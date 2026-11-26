import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { listNotifications } from '../../services/notifications'
import { authAs, renderWithRouter } from '../../test/renderWithRouter'
import type { AppNotification } from '../../types/notification'
import { ADMIN_NAV } from '../../utils/adminNav'
import { markSeen } from '../../utils/notificationsSeen'
import { AdminNav } from './AdminNav'

vi.mock('../../services/notifications', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../services/notifications')>()),
  listNotifications: vi.fn(),
}))

const ADMIN_PATHS = ADMIN_NAV.flatMap((group) => group.pages.map((page) => page.to))

function notification(id: string, createdAt: string): AppNotification {
  return { id, type: 'SYSTEM_COMPONENT_DOWN', message: 'Database is down.', tripId: null, createdAt, read: false }
}

function renderNavAt(path: string) {
  return renderWithRouter(<AdminNav />, { path, paths: ADMIN_PATHS, auth: authAs(['ADMIN'], 'admin-1') })
}

describe('AdminNav', () => {
  beforeEach(() => {
    vi.mocked(listNotifications).mockResolvedValue([])
  })

  it('shows every admin page in one bar, in two groups whose names are not links', async () => {
    renderNavAt('/admin/companies')

    const nav = await screen.findByRole('navigation', { name: 'Admin' })
    const management = within(nav).getByRole('list', { name: 'Management' })
    const system = within(nav).getByRole('list', { name: 'System' })
    // By the names read aloud: each link also holds an invisible bold copy of its name, which keeps its width
    expect(within(management).getAllByRole('link')).toEqual([
      within(management).getByRole('link', { name: 'Companies' }),
      within(management).getByRole('link', { name: 'Accounts' }),
    ])
    expect(within(system).getAllByRole('link')).toEqual([
      within(system).getByRole('link', { name: 'Health' }),
      within(system).getByRole('link', { name: 'Notifications' }),
    ])
    expect(within(nav).queryByRole('link', { name: 'Management' })).not.toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'System' })).not.toBeInTheDocument()
  })

  /** The group names are only labels: plain hidden text, smaller than the links, never focused. */
  it('shows the group names as plain text that is neither a link nor a button, smaller than the links', async () => {
    renderNavAt('/admin/companies')
    await screen.findByRole('link', { name: 'Companies' })

    for (const name of ['Management', 'System']) {
      const label = screen.getByText(name)
      expect(label.tagName).toBe('SPAN')
      expect(label).toHaveAttribute('aria-hidden', 'true')
      expect(label).not.toHaveAttribute('tabindex')
      expect(label.closest('a, button')).toBeNull()
      expect(label).toHaveClass('text-[11px]', 'uppercase', 'tracking-[0.08em]', 'cursor-default', 'select-none')
      // Its title is above its links: first in a left-aligned column, followed by the list
      expect(label.parentElement).toHaveClass('flex-col', 'items-start')
      expect(label.nextElementSibling).toBe(screen.getByRole('list', { name }))
    }
    for (const link of screen.getAllByRole('link')) {
      expect(link).toHaveClass('text-sm')
    }
  })

  it('moves the keyboard focus through the four pages only', async () => {
    const user = userEvent.setup()
    renderNavAt('/admin/health')
    await screen.findByRole('link', { name: 'Health' })

    for (const name of ['Companies', 'Accounts', 'Health', 'Notifications']) {
      await user.tab()
      expect(document.activeElement).toBe(screen.getByRole('link', { name }))
    }
  })

  /** The bar must not move when the current page, which is bold, changes: every name keeps its bold width. */
  it('keeps the width of every name, whichever page is current', async () => {
    renderNavAt('/admin/companies')

    for (const name of ['Companies', 'Accounts', 'Health', 'Notifications']) {
      const link = await screen.findByRole('link', { name })
      const widthHolder = link.querySelector('[aria-hidden="true"].invisible')
      expect(widthHolder).toHaveClass('font-semibold')
      expect(widthHolder).toHaveTextContent(name)
    }
  })

  it.each([
    ['/admin/companies', 'Companies'],
    ['/admin/accounts', 'Accounts'],
    ['/admin/health', 'Health'],
    ['/admin/notifications', 'Notifications'],
  ])('marks the current page at %s, and only it', async (path, current) => {
    renderNavAt(path)

    const active = await screen.findByRole('link', { name: current })
    expect(active).toHaveAttribute('aria-current', 'page')
    for (const link of screen.getAllByRole('link').filter((each) => each !== active)) {
      expect(link).not.toHaveAttribute('aria-current')
    }
  })

  it('counts the notifications newer than the last time the admin opened them', async () => {
    vi.mocked(listNotifications).mockResolvedValue([
      notification('n1', '2026-12-01T09:00:00Z'),
      notification('n2', '2026-12-01T10:00:00Z'),
      notification('n3', '2026-12-01T11:00:00Z'),
    ])
    markSeen('admin-1', Date.parse('2026-12-01T09:30:00Z'))

    renderNavAt('/admin/companies')

    const link = await screen.findByRole('link', { name: 'Notifications (2 unread)' })
    expect(link).toHaveTextContent('2')
  })

  it('shows no counter when every notification was seen', async () => {
    vi.mocked(listNotifications).mockResolvedValue([notification('n1', '2026-12-01T09:00:00Z')])
    markSeen('admin-1', Date.parse('2026-12-01T09:00:00Z'))

    renderNavAt('/admin/companies')

    const link = await screen.findByRole('link', { name: 'Notifications' })
    await vi.waitFor(() => expect(listNotifications).toHaveBeenCalled())
    expect(link).not.toHaveTextContent(/unread/)
  })

  it('shows 9+ past nine unread notifications', async () => {
    vi.mocked(listNotifications).mockResolvedValue(
      Array.from({ length: 12 }, (_, i) => notification(`n${i}`, `2026-12-01T${String(i + 10).padStart(2, '0')}:00:00Z`)),
    )

    renderNavAt('/admin/companies')

    const link = await screen.findByRole('link', { name: 'Notifications (12 unread)' })
    expect(link).toHaveTextContent('9+')
  })
})
