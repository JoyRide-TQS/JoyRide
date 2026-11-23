-- Cancelling bookings (SCRUM-61). A paid booking cancelled in time is refunded by BR16 (100% from 24h before its
-- trip, 50% from 2h, nothing after): one refund per booking, never more than its payment (BR27), so a payment of
-- several bookings (the cart, an itinerary) is given back booking by booking. A refund of nothing is not recorded.
-- A refund is recorded (PENDING) with the cancellation and sent to the payment provider once that is committed, then
-- SUCCEEDED; one the provider did not take is sent again later, with the same amount and idempotency key.
-- An itinerary whose bookings are all cancelled is CANCELLED.

CREATE TABLE refund (
    id         UUID PRIMARY KEY,
    payment_id UUID NOT NULL,
    booking_id UUID NOT NULL,
    amount     NUMERIC(10, 2) NOT NULL,
    percent    INTEGER NOT NULL,
    status     VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT fk_refund_payment FOREIGN KEY (payment_id) REFERENCES payment (id),
    CONSTRAINT fk_refund_booking FOREIGN KEY (booking_id) REFERENCES booking (id),
    CONSTRAINT uk_refund_booking UNIQUE (booking_id),
    CONSTRAINT ck_refund_amount CHECK (amount > 0),
    CONSTRAINT ck_refund_percent CHECK (percent BETWEEN 1 AND 100),
    CONSTRAINT ck_refund_status CHECK (status IN ('PENDING', 'SUCCEEDED'))
);

CREATE INDEX ix_refund_payment ON refund (payment_id);

-- The refunds still to send to the payment provider.
CREATE INDEX ix_refund_pending ON refund (created_at) WHERE status = 'PENDING';

ALTER TABLE itinerary
    DROP CONSTRAINT itinerary_status_check,
    ADD CONSTRAINT ck_itinerary_status CHECK (status IN ('DRAFT', 'BOOKED', 'CANCELLED'));
