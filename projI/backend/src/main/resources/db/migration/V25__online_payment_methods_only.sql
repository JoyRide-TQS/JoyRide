-- Tourists only pay online (SCRUM-458): the other methods were never used by a payment and are out of the scope. If a
-- payment did use one, its foreign key stops this migration instead of losing the payment's method.

DELETE FROM payment_method WHERE method NOT IN ('CARD', 'MB_WAY');

ALTER TABLE payment_method DROP CONSTRAINT payment_method_method_check;
ALTER TABLE payment_method ADD CONSTRAINT payment_method_method_check CHECK (method IN ('CARD', 'MB_WAY'));
