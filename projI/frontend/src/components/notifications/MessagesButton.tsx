import { CountLink } from '../layout/CountLink'
import { MessageIcon } from '../tourist/icons'

interface MessagesButtonProps {
  to: '/operator/notifications' | '/tourist/notifications'
  /** How many are left to read */
  unread: number
  loaded: boolean
}

/** Notifications in the header: a message icon with the number left to read. */
export function MessagesButton({ to, unread, loaded }: MessagesButtonProps) {
  return (
    <CountLink
      to={to}
      label={`Notifications, ${unread} left to read`}
      icon={<MessageIcon className="h-6 w-6" />}
      count={unread}
      loaded={loaded}
    />
  )
}
