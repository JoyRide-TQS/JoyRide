-- Cancelling bookings (SCRUM-61). A paid booking cancelled in time is refunded by BR16 (100% from 24h before its
-- trip, 50% from 2h, nothing after): one refund per booking, never more than its payment (BR27), so a payment of
-- several bookings (the cart, an itinerary) is given back booking by booking. A refund of nothing is not recorded.
-- An itinerary whose bookings are all cancelled is CANCELLED.

CREATE TABLE refund (
    id         UUID PRIMARY KEY,
    payment_id UUID NOT NULL,
    booking_id UUID NOT NULL,
    amount     NUMERIC(10, 2) NOT NULL,
    percent    INTEGER NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT fk_refund_payment FOREIGN KEY (payment_id) REFERENCES payment (id),
    CONSTRAINT fk_refund_booking FOREIGN KEY (booking_id) REFERENCES booking (id),
    CONSTRAINT uk_refund_booking UNIQUE (booking_id),
    CONSTRAINT ck_refund_amount CHECK (amount > 0),
    CONSTRAINT ck_refund_percent CHECK (percent BETWEEN 1 AND 100)
);

CREATE INDEX ix_refund_payment ON refund (payment_id);

ALTER TABLE itinerary
    DROP CONSTRAINT itinerary_status_check,
    ADD CONSTRAINT ck_itinerary_status CHECK (status IN ('DRAFT', 'BOOKED', 'CANCELLED'));
