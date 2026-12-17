import { Link } from '@tanstack/react-router'
import { useAuth } from '../../hooks/useAuth'
import { useUnreadNotifications } from '../../hooks/useUnreadNotifications'
import { ADMIN_NAV } from '../../utils/adminNav'

/**
 * A page of the bar, 14px: grey, navy on hover; the current one bold, underlined in navy; a visible keyboard focus. The
 * links are the only things in the bar that react.
 */
const linkClass =
  'flex items-center gap-2 border-b-2 border-transparent pt-1 pb-2 text-sm text-gray-600 hover:border-gray-300 ' +
  'hover:text-brand-navy focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-navy ' +
  'data-[status=active]:border-brand-navy data-[status=active]:font-semibold data-[status=active]:text-brand-navy'

/** A group's title, above its links: small grey spaced capitals, with no background, border or hover. */
const groupLabelClass = 'cursor-default text-[11px] font-normal tracking-[0.08em] text-gray-500 uppercase select-none'

/**
 * The admin's navigation: one white bar with every admin page, in two groups (Management and System, ADMIN_NAV) split
 * by a thin vertical line, each with its name as a title above its links. A group's name is only a visual label: hidden from screen readers (its list is named instead)
 * and never focused. The current page is the only thing that stands out: bold and underlined in navy, with
 * aria-current="page". Notifications shows how many are unread. Every page name keeps its bold width, so the bar never
 * moves from page to page. On narrow screens it scrolls sideways.
 */
export function AdminNav() {
  const { user } = useAuth()
  const unread = useUnreadNotifications(user?.id)

  return (
    <nav aria-label="Admin" className="border-b border-gray-200 bg-white">
      <div className="mx-auto max-w-[100rem] overflow-x-auto px-6 lg:px-16">
        <div className="flex min-w-max items-center gap-8">
          {ADMIN_NAV.map((group, index) => (
            <div key={group.label} className="flex items-center gap-8">
              {index > 0 && <span aria-hidden="true" className="h-4 border-l-[0.5px] border-gray-400" />}
              <div className="flex flex-col items-start pt-2">
                <span aria-hidden="true" className={groupLabelClass}>
                  {group.label}
                </span>
                <ul aria-label={group.label} className="flex items-center gap-5">
                  {group.pages.map((page) => {
                    const badge = page.to === '/admin/notifications' && unread > 0
                    return (
                      <li key={page.to}>
                        <Link
                          to={page.to}
                          activeOptions={{ exact: true }}
                          activeProps={{ 'aria-current': 'page' }}
                          className={linkClass}
                        >
                          <SteadyLabel text={page.label} />
                          {badge && (
                            <>
                              <UnreadBadge count={unread} />
                              {/* Read as "Notifications (2 unread)": the badge itself is only seen */}
                              {' '}
                              <span className="sr-only">({unread} unread)</span>
                            </>
                          )}
                        </Link>
                      </li>
                    )
                  })}
                </ul>
              </div>
            </div>
          ))}
        </div>
      </div>
    </nav>
  )
}

/**
 * A page's name, always as wide as in bold: the current page is bold, and the bar must not move when it changes. An
 * invisible bold copy holds the width; only the visible one is read.
 */
function SteadyLabel({ text }: { text: string }) {
  return (
    <span className="inline-grid">
      <span aria-hidden="true" className="invisible col-start-1 row-start-1 font-semibold">
        {text}
      </span>
      <span className="col-start-1 row-start-1">{text}</span>
    </span>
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
