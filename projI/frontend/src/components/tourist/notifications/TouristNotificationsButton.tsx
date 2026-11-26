import { useNotifications } from '../../../hooks/useNotifications'
import { MessagesButton } from '../../notifications/MessagesButton'

/** The tourist's notifications in the header: the changes to their trips they have left to read. */
export function TouristNotificationsButton() {
  const { unread, loaded } = useNotifications()
  return <MessagesButton to="/tourist/notifications" unread={unread} loaded={loaded} />
}
