-- Changing and cancelling trips (SCRUM-55).

-- When the booking's trip was rescheduled: its tourist may then cancel it with a full refund, whatever the usual
-- cancellation rules (AC4).
ALTER TABLE booking ADD COLUMN rescheduled_at TIMESTAMP(6) WITH TIME ZONE;

-- In-app notifications of a user, e.g. a tourist told that a trip they booked was rescheduled or cancelled. The types
-- must match the NotificationType Java enum.
CREATE TABLE notification (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL,
    trip_id    UUID,
    type       VARCHAR(32) NOT NULL CHECK (type IN ('TRIP_RESCHEDULED', 'TRIP_CANCELLED')),
    message    VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_notification_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_notification_trip FOREIGN KEY (trip_id) REFERENCES trip (id)
);

-- A user reads their notifications, newest first.
CREATE INDEX ix_notification_user ON notification (user_id, created_at DESC);

-- Changing a trip's schedule checks the other trips of its vehicle and driver (AC5).
CREATE INDEX ix_trip_vehicle ON trip (vehicle_id);
CREATE INDEX ix_trip_driver ON trip (driver_id);
