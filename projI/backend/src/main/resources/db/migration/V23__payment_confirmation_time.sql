-- The revenue dashboard (SCRUM-72) counts a payment on the day Stripe confirmed it (AC1, AC5), so a payment records
-- when that happened; payments never confirmed (waiting, declined, or paid too late and given back) have none.
-- Payments confirmed before this column existed are the ones with company parts: they get their creation time, the
-- closest record of it (Stripe confirms within the 15 minutes to pay, BR15).

ALTER TABLE payment ADD COLUMN confirmed_at TIMESTAMP(6) WITH TIME ZONE;

UPDATE payment p SET confirmed_at = p.created_at
WHERE EXISTS (SELECT 1 FROM payment_alloc a WHERE a.payment_id = p.id);

-- A company's parts and refunds in a period
CREATE INDEX ix_payment_alloc_company ON payment_alloc (company_id);
CREATE INDEX ix_payment_confirmed_at ON payment (confirmed_at) WHERE confirmed_at IS NOT NULL;
CREATE INDEX ix_refund_created_at ON refund (created_at);
