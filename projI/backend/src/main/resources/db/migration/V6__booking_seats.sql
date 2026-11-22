-- Bookings of seats on trips (SCRUM-59).

-- A booking always has at least one seat (AC2).
ALTER TABLE booking ADD CONSTRAINT ck_booking_seats_positive CHECK (seats > 0);

-- Every booking and every trip search counts the seats held on a trip.
CREATE INDEX ix_booking_trip ON booking (trip_id);
