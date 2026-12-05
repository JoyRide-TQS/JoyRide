-- LOAD TEST DATA ONLY: loaded by the "loadtest" profile (application-loadtest.properties), never in CI or production.
-- The data the k6 load tests (projI/backend/src/test/k6) need to check the SLOs (docs/OBSERVABILITY.md): one company,
-- "Load Test Tours", with enough trips and seats for thousands of bookings, and trips with exactly 10 seats left for
-- the overbooking race (SLO5). The accounts (k6 tourists and operators) live in Keycloak: the k6 scripts create them.
--
-- Re-applied on every start, like the development data: Flyway re-runs a repeatable migration whenever its checksum
-- changes, and the placeholder below changes on every run (applied at ${flyway:timestamp}). Rows have fixed ids, so
-- re-running updates them and moves the trips forward: their times are relative to today (Lisbon time).
--
-- The company gives tourists 1 minute to pay (BR15, its rules of use): the k6 bookings are never paid (the payment
-- waits for a webhook that k6 does not send), so their seats come back a minute later and the tests can run again.

-- Today + days, at a time of day, in Lisbon time (the platform's time zone).
CREATE OR REPLACE FUNCTION pg_temp.loadtest_lisbon(days INTEGER, time_of_day TIME) RETURNS TIMESTAMPTZ AS $$
    SELECT (((now() AT TIME ZONE 'Europe/Lisbon')::date + days) + time_of_day) AT TIME ZONE 'Europe/Lisbon'
$$ LANGUAGE sql;

-- A fixed id from a prefix (one hex digit) and a number: f1000000-0000-4000-8000-<prefix><number, 11 digits>.
CREATE OR REPLACE FUNCTION pg_temp.loadtest_id(prefix TEXT, n INTEGER) RETURNS UUID AS $$
    SELECT ('f1000000-0000-4000-8000-' || prefix || lpad(n::text, 11, '0'))::uuid
$$ LANGUAGE sql;

-- ---------------------------------------------------------------------------
-- The company, its rules of use (1 minute to pay, the platform's defaults otherwise) and its hub
-- ---------------------------------------------------------------------------
INSERT INTO company (id, name, email, nif, stripe_account_id, active) VALUES
    ('f1000000-0000-4000-8000-00000000c001', 'Load Test Tours', 'load-test@example.test', '999999993', NULL, TRUE)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, email = EXCLUDED.email, active = EXCLUDED.active;

INSERT INTO company_rules (company_id, min_trip_minutes, max_trip_minutes, booking_cutoff_minutes,
    payment_hold_minutes, min_energy_level, turnaround_gap_minutes) VALUES
    ('f1000000-0000-4000-8000-00000000c001', 30, 480, 30, 1, 30.00, 15)
ON CONFLICT (company_id) DO UPDATE SET payment_hold_minutes = EXCLUDED.payment_hold_minutes,
    booking_cutoff_minutes = EXCLUDED.booking_cutoff_minutes;

INSERT INTO hub (id, name, address, latitude, longitude, max_vehicles, opening_hours, closing_hours, company_id) VALUES
    ('f1000000-0000-4000-8000-00000000a001', 'Hub Load Test', 'Rua de Exemplo, Aveiro', 40.640500, -8.645000, 12,
        '08:00', '20:00', 'f1000000-0000-4000-8000-00000000c001')
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, address = EXCLUDED.address,
    opening_hours = EXCLUDED.opening_hours, closing_hours = EXCLUDED.closing_hours;

-- ---------------------------------------------------------------------------
-- 10 tourist trains of 100 seats (LT-TRN-01 to 10), with the energy a trip needs, and 10 drivers (licence D), driver n
-- for train n
-- ---------------------------------------------------------------------------
INSERT INTO vehicle (id, code, energy_type, licence_category, seat_capacity, description, hub_id, type_id, status_id,
    company_id, energy_level)
SELECT pg_temp.loadtest_id('b', n), 'LT-TRN-' || lpad(n::text, 2, '0'), 'ELECTRIC', 'D', 100,
    'Load test train ' || n, 'f1000000-0000-4000-8000-00000000a001', t.id, s.id,
    'f1000000-0000-4000-8000-00000000c001', 85.00
FROM generate_series(1, 10) AS n
JOIN type t ON t.type = 'TOURIST_TRAIN'
JOIN vehicle_status s ON s.status = 'RESERVED'
ON CONFLICT (id) DO UPDATE SET code = EXCLUDED.code, seat_capacity = EXCLUDED.seat_capacity,
    hub_id = EXCLUDED.hub_id, status_id = EXCLUDED.status_id, energy_level = EXCLUDED.energy_level;

INSERT INTO driver (id, fname, lname, licence_number, licence_expiry, company_id)
SELECT pg_temp.loadtest_id('e', n), 'Driver', 'Load Test ' || n, 'LT-' || lpad(n::text, 6, '0'), DATE '2035-12-31',
    'f1000000-0000-4000-8000-00000000c001'
FROM generate_series(1, 10) AS n
ON CONFLICT (id) DO UPDATE SET licence_number = EXCLUDED.licence_number, licence_expiry = EXCLUDED.licence_expiry,
    company_id = EXCLUDED.company_id;

-- Their licence categories, set again on every start.
DELETE FROM driver_licence_category WHERE driver_id::text LIKE 'f1000000-0000-4000-8000-e%';
INSERT INTO driver_licence_category (driver_id, licence_category)
SELECT pg_temp.loadtest_id('e', n), 'D' FROM generate_series(1, 10) AS n;

-- ---------------------------------------------------------------------------
-- Trips for the booking tests (SLO1, SLO3, SLO4): over the next 14 days, each train leaves at 10:00 and 15:00 for an
-- hour, with 100 seats: 280 trips, 20 a day. Trip n of day d is f1000000-0000-4000-8000-1<number>.
-- ---------------------------------------------------------------------------
INSERT INTO trip (id, title, scheduled_start, scheduled_end, capacity, price, status_id, actual_start, actual_end,
    hub_id, vehicle_id, driver_id, company_id)
SELECT pg_temp.loadtest_id('1', (d - 1) * 20 + (v - 1) * 2 + slot),
    'Load test train ' || v || ', day ' || d || ', ' || CASE slot WHEN 1 THEN 'morning' ELSE 'afternoon' END,
    pg_temp.loadtest_lisbon(d, CASE slot WHEN 1 THEN TIME '10:00' ELSE TIME '15:00' END),
    pg_temp.loadtest_lisbon(d, CASE slot WHEN 1 THEN TIME '11:00' ELSE TIME '16:00' END),
    100, 10.00, s.id, NULL, NULL, 'f1000000-0000-4000-8000-00000000a001', pg_temp.loadtest_id('b', v),
    pg_temp.loadtest_id('e', v), 'f1000000-0000-4000-8000-00000000c001'
FROM generate_series(1, 14) AS d
CROSS JOIN generate_series(1, 10) AS v
CROSS JOIN generate_series(1, 2) AS slot
JOIN trip_status s ON s.status = 'SCHEDULED'
ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, scheduled_start = EXCLUDED.scheduled_start,
    scheduled_end = EXCLUDED.scheduled_end, capacity = EXCLUDED.capacity, price = EXCLUDED.price,
    status_id = EXCLUDED.status_id, actual_start = NULL, actual_end = NULL, vehicle_id = EXCLUDED.vehicle_id,
    driver_id = EXCLUDED.driver_id;

-- ---------------------------------------------------------------------------
-- Trips for the overbooking race (SLO5): 20 trips of 30 seats in 15 and 16 days, at 18:00, whose first 20 seats are
-- paid by "other people" (two bookings of 10, the most one person may book on a train, BR33), so the last 10 seats are
-- left. Each k6 run takes one of them; its unpaid bookings expire a minute later.
-- ---------------------------------------------------------------------------
INSERT INTO trip (id, title, scheduled_start, scheduled_end, capacity, price, status_id, actual_start, actual_end,
    hub_id, vehicle_id, driver_id, company_id)
SELECT pg_temp.loadtest_id('2', r), 'Load test last seats ' || r,
    pg_temp.loadtest_lisbon(14 + (r + 9) / 10, TIME '18:00'), pg_temp.loadtest_lisbon(14 + (r + 9) / 10, TIME '19:00'),
    30, 10.00, s.id, NULL, NULL, 'f1000000-0000-4000-8000-00000000a001', pg_temp.loadtest_id('b', (r - 1) % 10 + 1),
    pg_temp.loadtest_id('e', (r - 1) % 10 + 1), 'f1000000-0000-4000-8000-00000000c001'
FROM generate_series(1, 20) AS r
JOIN trip_status s ON s.status = 'SCHEDULED'
ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, scheduled_start = EXCLUDED.scheduled_start,
    scheduled_end = EXCLUDED.scheduled_end, capacity = EXCLUDED.capacity, price = EXCLUDED.price,
    status_id = EXCLUDED.status_id, actual_start = NULL, actual_end = NULL, vehicle_id = EXCLUDED.vehicle_id,
    driver_id = EXCLUDED.driver_id;

INSERT INTO booking (id, seats, price, status_id, trip_id, code, created_at, expires_at)
SELECT pg_temp.loadtest_id('3', (r - 1) * 2 + half), 10, 100.00, s.id, pg_temp.loadtest_id('2', r),
    'LT-' || lpad(((r - 1) * 2 + half)::text, 4, '0'), now(), now() + INTERVAL '15 minutes'
FROM generate_series(1, 20) AS r
CROSS JOIN generate_series(1, 2) AS half
JOIN booking_status s ON s.status = 'CONFIRMED'
ON CONFLICT (id) DO UPDATE SET seats = EXCLUDED.seats, status_id = EXCLUDED.status_id, trip_id = EXCLUDED.trip_id,
    code = EXCLUDED.code;
