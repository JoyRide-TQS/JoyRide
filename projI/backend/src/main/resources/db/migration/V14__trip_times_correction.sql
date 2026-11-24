-- Starting, ending and correcting the times of a trip by hand (SCRUM-57).

-- Tourists are told when the operator corrects the actual start or end of a trip they booked. The types must match
-- the NotificationType Java enum; PostgreSQL named the inline CHECK of V9 notification_type_check.
ALTER TABLE notification DROP CONSTRAINT notification_type_check;
ALTER TABLE notification ADD CONSTRAINT notification_type_check
    CHECK (type IN ('TRIP_RESCHEDULED', 'TRIP_CANCELLED', 'TRIP_TIMES_CORRECTED'));
