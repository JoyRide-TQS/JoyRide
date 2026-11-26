import { useProblemReports } from '../../../hooks/useProblemReports'
import { MessagesButton } from '../../notifications/MessagesButton'

/** The operator's notifications in the header: the reported problems they have left to read (SCRUM-65). */
export function NotificationsButton() {
  const { unread, loaded } = useProblemReports()
  return <MessagesButton to="/operator/notifications" unread={unread} loaded={loaded} />
}
