-- Tourists are told when the vehicle of a trip they booked is taken out of service (SCRUM-56, agreed with the PO):
-- the trip waits for another vehicle and their booking stays as it is. The types must match the NotificationType Java
-- enum. Versioned 12.1, not 13, so it runs before the maintenance ticket migrations of SCRUM-66 and SCRUM-67.
ALTER TABLE notification DROP CONSTRAINT notification_type_check;
ALTER TABLE notification ADD CONSTRAINT notification_type_check
    CHECK (type IN ('TRIP_RESCHEDULED', 'TRIP_CANCELLED', 'TRIP_TIMES_CORRECTED', 'TRIP_VEHICLE_WITHDRAWN'));
