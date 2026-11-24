-- Online payments through Stripe (SCRUM-62). A payment has a state, Stripe's id for it (its PaymentIntent, unique, so
-- the same payment is never recorded twice) and a creation time; it pays one booking, or every booking of an
-- itinerary (BR25).

ALTER TABLE payment
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN external_id VARCHAR(255),
    ADD COLUMN created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL DEFAULT now();

ALTER TABLE payment
    ADD CONSTRAINT ck_payment_status CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'REFUNDED')),
    ADD CONSTRAINT uk_payment_external_id UNIQUE (external_id);

CREATE TABLE payment_booking (
    payment_id UUID NOT NULL,
    booking_id UUID NOT NULL,
    CONSTRAINT pk_payment_booking PRIMARY KEY (payment_id, booking_id),
    CONSTRAINT fk_payment_booking_payment FOREIGN KEY (payment_id) REFERENCES payment (id) ON DELETE CASCADE,
    CONSTRAINT fk_payment_booking_booking FOREIGN KEY (booking_id) REFERENCES booking (id)
);

CREATE INDEX ix_payment_booking_booking ON payment_booking (booking_id);
