import { Fragment } from 'react'
import { Link } from '@tanstack/react-router'
import { useAuth } from '../../hooks/useAuth'
import { useUnreadNotifications } from '../../hooks/useUnreadNotifications'
import { ADMIN_NAV } from '../../utils/adminNav'

/** A page of the bar: grey, navy on hover; the current one bold, underlined in navy; a visible keyboard focus. */
const linkClass =
  'flex items-center gap-2 border-b-2 border-transparent py-3 text-sm text-gray-600 hover:border-gray-300 ' +
  'hover:text-brand-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy ' +
  'data-[status=active]:border-brand-navy data-[status=active]:font-semibold data-[status=active]:text-brand-navy'

/**
 * The admin's navigation: one bar with every admin page, in two groups (Management and System, ADMIN_NAV), a thin line
 * between them. The group names are only labels. The current page is underlined in navy and bold, with
 * aria-current="page"; Notifications shows how many are unread. On narrow screens the bar scrolls sideways.
 */
export function AdminNav() {
  const { user } = useAuth()
  const unread = useUnreadNotifications(user?.id)

  return (
    <nav aria-label="Admin" className="border-b border-gray-200 bg-white">
      <div className="mx-auto max-w-[100rem] overflow-x-auto px-6 lg:px-16">
        <div className="flex min-w-max items-center gap-6">
          {ADMIN_NAV.map((group, index) => (
            <Fragment key={group.label}>
              {index > 0 && <span aria-hidden="true" className="h-5 w-px bg-gray-300" />}
              <div className="flex items-center gap-5">
                <span id={`admin-nav-${group.label}`} className="text-xs text-gray-500">
                  {group.label}
                </span>
                <ul aria-labelledby={`admin-nav-${group.label}`} className="flex items-center gap-5">
                  {group.pages.map((page) => {
                    const badge = page.to === '/admin/notifications' && unread > 0
                    return (
                      <li key={page.to}>
                        <Link
                          to={page.to}
                          activeOptions={{ exact: true }}
                          activeProps={{ 'aria-current': 'page' }}
                          // Read as "Notifications (2 unread)": the badge itself is only seen
                          aria-label={badge ? `${page.label} (${unread} unread)` : undefined}
                          className={linkClass}
                        >
                          {page.label}
                          {badge && <UnreadBadge count={unread} />}
                        </Link>
                      </li>
                    )
                  })}
                </ul>
              </div>
            </Fragment>
          ))}
        </div>
      </div>
    </nav>
  )
}

/** The number of unread notifications, as "9+" past nine; only seen (the link's label says it). */
function UnreadBadge({ count }: { count: number }) {
  return (
    <span
      aria-hidden="true"
      className="inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-red-600 px-1.5 text-xs leading-none font-semibold text-white"
    >
      {count > 9 ? '9+' : count}
    </span>
  )
}
