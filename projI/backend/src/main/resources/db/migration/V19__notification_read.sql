-- Whether the user has read a notification (SCRUM-65): the navbar counts the ones left to read. The notifications sent
-- before this are unread.
ALTER TABLE notification ADD COLUMN is_read BOOLEAN NOT NULL DEFAULT FALSE;
