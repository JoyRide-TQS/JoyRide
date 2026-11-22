-- Itineraries that tourists build and book (SCRUM-60). The itinerary keeps its user; it gets a state, the number of
-- seats of the group (the same on every trip) and its trips, which can come from several companies (BR13).
-- trip.itinerary_id is left as it is: a trip can be in the itineraries of many tourists.

ALTER TABLE itinerary
    ADD COLUMN status     VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'BOOKED')),
    ADD COLUMN seats      INTEGER NOT NULL DEFAULT 1 CHECK (seats > 0),
    ADD COLUMN created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT now();

-- A tourist builds one itinerary at a time.
CREATE UNIQUE INDEX ux_itinerary_one_draft_per_user ON itinerary (user_id) WHERE status = 'DRAFT';

CREATE TABLE itinerary_trip (
    itinerary_id UUID NOT NULL,
    trip_id      UUID NOT NULL,
    CONSTRAINT pk_itinerary_trip PRIMARY KEY (itinerary_id, trip_id),
    CONSTRAINT fk_itinerary_trip_itinerary FOREIGN KEY (itinerary_id) REFERENCES itinerary (id) ON DELETE CASCADE,
    CONSTRAINT fk_itinerary_trip_trip FOREIGN KEY (trip_id) REFERENCES trip (id)
);

CREATE INDEX ix_itinerary_trip_trip ON itinerary_trip (trip_id);

-- The bookings made by booking an itinerary (BR14), so later stories know which ones belong together.
ALTER TABLE booking ADD COLUMN itinerary_id UUID;
ALTER TABLE booking ADD CONSTRAINT fk_booking_itinerary FOREIGN KEY (itinerary_id) REFERENCES itinerary (id);
CREATE INDEX ix_booking_itinerary ON booking (itinerary_id);
