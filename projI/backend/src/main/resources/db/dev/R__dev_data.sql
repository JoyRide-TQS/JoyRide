-- DEVELOPMENT DATA ONLY: loaded by the "dev" profile (application-dev.properties), never in CI or production.
-- Synthetic companies, hubs, vehicles, drivers, trips and bookings for trying the web UI (e.g. the trip search, SCRUM-58,
-- and the operator dashboard, SCRUM-69).
--
-- Re-applied on every start: Flyway re-runs a repeatable migration whenever its checksum changes, and the
-- placeholder below changes on every run (applied at ${flyway:timestamp}). Rows have fixed ids, so re-running
-- updates them instead of duplicating them, and moves the trips forward: their times are relative to today
-- (Lisbon time), so there are always upcoming trips to search.

-- Today + days, at a time of day, in Lisbon time (the platform's time zone).
CREATE FUNCTION pg_temp.lisbon(days INTEGER, time_of_day TIME) RETURNS TIMESTAMPTZ AS $$
    SELECT (((now() AT TIME ZONE 'Europe/Lisbon')::date + days) + time_of_day) AT TIME ZONE 'Europe/Lisbon'
$$ LANGUAGE sql;

-- ---------------------------------------------------------------------------
-- Companies
-- ---------------------------------------------------------------------------
INSERT INTO company (id, name, email, nif, stripe_account_id, active) VALUES
    ('d0000000-0000-4000-8000-00000000c001', 'Ria Tours',        'ria-tours@example.test',  '999999990', NULL, TRUE),
    ('d0000000-0000-4000-8000-00000000c002', 'Costa Nova Rides', 'costa-nova@example.test', '999999991', NULL, TRUE),
    ('d0000000-0000-4000-8000-00000000c003', 'Dunes Karting',    'dunes@example.test',      '999999992', NULL, TRUE)
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, email = EXCLUDED.email, active = EXCLUDED.active;

-- ---------------------------------------------------------------------------
-- Hubs (departure points). "Hub Centro" exists in two companies: the search matches hubs by name.
-- ---------------------------------------------------------------------------
INSERT INTO hub (id, name, address, latitude, longitude, max_vehicles, opening_hours, closing_hours, company_id) VALUES
    ('d0000000-0000-4000-8000-00000000a001', 'Hub Ria',        'Canal Central, Aveiro',              40.641100, -8.653600, 10, '09:00', '20:00', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-00000000a002', 'Hub Centro',     'Praça do Peixe, Aveiro',             40.642600, -8.655700, 8,  '09:00', '19:00', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-00000000a003', 'Hub Centro',     'Rua João Mendonça, Aveiro',          40.642000, -8.654200, 6,  '10:00', '19:00', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-00000000a004', 'Hub Estação',    'Largo da Estação, Aveiro',           40.643700, -8.640800, 5,  '08:00', '18:00', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-00000000a005', 'Hub Costa Nova', 'Avenida José Estêvão, Costa Nova',   40.614300, -8.751400, 12, '10:00', '20:00', 'd0000000-0000-4000-8000-00000000c003')
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, address = EXCLUDED.address,
    opening_hours = EXCLUDED.opening_hours, closing_hours = EXCLUDED.closing_hours;

-- ---------------------------------------------------------------------------
-- Vehicles (status and type come from the lookup tables, whose ids differ between databases)
-- ---------------------------------------------------------------------------
INSERT INTO vehicle (id, code, energy_type, licence_category, seat_capacity, description, hub_id, type_id, status_id,
    company_id)
SELECT v.id::uuid, v.code, v.energy, v.licence, v.seats, v.description, v.hub::uuid, t.id, s.id, v.company::uuid
FROM (VALUES
    ('d0000000-0000-4000-8000-00000000b001', 'RT-MOL-01', 'ELECTRIC', 'BOAT', 20, 'Moliceiro "Ria"',     'd0000000-0000-4000-8000-00000000a001', 'MOLICEIRO',     'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-00000000b002', 'RT-MOL-02', 'ELECTRIC', 'BOAT', 16, 'Moliceiro "Salinas"', 'd0000000-0000-4000-8000-00000000a001', 'MOLICEIRO',     'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-00000000b003', 'RT-TUK-01', 'ELECTRIC', 'B',    4,  'Yellow tuk-tuk',      'd0000000-0000-4000-8000-00000000a002', 'TUKTUK',        'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-00000000b004', 'CN-TUK-01', 'ELECTRIC', 'B',    6,  'Striped tuk-tuk',     'd0000000-0000-4000-8000-00000000a003', 'TUKTUK',        'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-00000000b005', 'CN-TRN-01', 'DIESEL',   'D',    30, 'City train',          'd0000000-0000-4000-8000-00000000a004', 'TOURIST_TRAIN', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-00000000b006', 'DK-KRT-01', 'PETROL',   'B',    2,  'Two-seat kart',       'd0000000-0000-4000-8000-00000000a005', 'KART',          'd0000000-0000-4000-8000-00000000c003'),
    ('d0000000-0000-4000-8000-00000000b007', 'DK-KRT-02', 'ELECTRIC', 'B',    1,  'Single-seat kart',    'd0000000-0000-4000-8000-00000000a005', 'KART',          'd0000000-0000-4000-8000-00000000c003')
) AS v(id, code, energy, licence, seats, description, hub, type, company)
JOIN type t ON t.type = v.type
JOIN vehicle_status s ON s.status = 'AVAILABLE'
ON CONFLICT (id) DO UPDATE SET code = EXCLUDED.code, energy_type = EXCLUDED.energy_type,
    licence_category = EXCLUDED.licence_category, seat_capacity = EXCLUDED.seat_capacity, description = EXCLUDED.description, hub_id = EXCLUDED.hub_id, type_id = EXCLUDED.type_id;

-- ---------------------------------------------------------------------------
-- Drivers (SCRUM-53), each with the licence of the vehicles they drive. Tourists only see trips with a vehicle and
-- a driver (SCRUM-54 AC9), so every trip below gets the driver of its vehicle.
-- ---------------------------------------------------------------------------
INSERT INTO driver (id, fname, lname, licence_number, licence_expiry, company_id) VALUES
    ('d0000000-0000-4000-8000-00000000e001', 'Rita', 'Example', 'RT-000001', DATE '2031-06-30', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-00000000e002', 'Bruno', 'Sample', 'RT-000002', DATE '2030-03-31', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-00000000e003', 'Carla', 'Example', 'CN-000001', DATE '2029-09-30', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-00000000e004', 'Nuno', 'Sample', 'CN-000002', DATE '2032-01-31', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-00000000e005', 'Duarte', 'Example', 'DK-000001', DATE '2030-12-31', 'd0000000-0000-4000-8000-00000000c003')
ON CONFLICT (id) DO UPDATE SET fname = EXCLUDED.fname, lname = EXCLUDED.lname,
    licence_number = EXCLUDED.licence_number, licence_expiry = EXCLUDED.licence_expiry,
    company_id = EXCLUDED.company_id;

-- Their licence categories (SCRUM-56: a driver may hold several), set again on every start.
DELETE FROM driver_licence_category WHERE driver_id::text LIKE 'd0000000-0000-4000-8000-00000000e%';
INSERT INTO driver_licence_category (driver_id, licence_category) VALUES
    ('d0000000-0000-4000-8000-00000000e001', 'B'),
    ('d0000000-0000-4000-8000-00000000e001', 'BOAT'),
    ('d0000000-0000-4000-8000-00000000e002', 'B'),
    ('d0000000-0000-4000-8000-00000000e003', 'B'),
    ('d0000000-0000-4000-8000-00000000e004', 'B'),
    ('d0000000-0000-4000-8000-00000000e004', 'D'),
    ('d0000000-0000-4000-8000-00000000e005', 'B');

-- ---------------------------------------------------------------------------
-- Trips, over the next two weeks. Besides the normal ones: one cancelled and one leaving in 20 minutes (both not
-- offered, BR12), and some full or almost full (see the bookings below). In 4 days, 4 trips from 3 companies follow
-- each other with at least 15 minutes between them, to try building an itinerary (SCRUM-60, BR13): the market
-- train 09:00, the tuk-tuk 11:00, the kart 14:00 (2 seats: a bigger group is refused) and the moliceiro 17:00.
-- ---------------------------------------------------------------------------
INSERT INTO trip (id, title, scheduled_start, scheduled_end, capacity, price, status_id, actual_start, actual_end,
    hub_id, vehicle_id, driver_id, company_id)
SELECT v.id::uuid, v.title, v.start_at, v.start_at + v.minutes * INTERVAL '1 minute', v.capacity, v.price, s.id,
    NULL, NULL, v.hub::uuid, v.vehicle::uuid, d.driver::uuid, v.company::uuid
FROM (VALUES
    -- Ria Tours
    ('d0000000-0000-4000-8000-000000001001', 'Ria by boat: the canals of Aveiro',           date_trunc('hour', now()) + INTERVAL '3 hours', 45,  20, 15.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a001', 'd0000000-0000-4000-8000-00000000b001', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-000000001002', 'Moliceiro to the salt pans',                  pg_temp.lisbon(1, '10:00'),                      120, 16, 22.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a001', 'd0000000-0000-4000-8000-00000000b002', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-000000001003', 'Sunset on the Ria',                           pg_temp.lisbon(2, '18:30'),                      60,  20, 18.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a001', 'd0000000-0000-4000-8000-00000000b001', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-000000001004', 'Old town ride with stops at the Art Nouveau houses', pg_temp.lisbon(1, '15:00'),              90,  4,  25.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a002', 'd0000000-0000-4000-8000-00000000b003', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-000000001005', 'Aveiro by tuk-tuk',                           pg_temp.lisbon(4, '11:00'),                      60,  4,  20.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a002', 'd0000000-0000-4000-8000-00000000b003', 'd0000000-0000-4000-8000-00000000c001'),
    ('d0000000-0000-4000-8000-000000001006', 'Moliceiro morning tour (cancelled)',          pg_temp.lisbon(3, '09:30'),                      45,  20, 15.00, 'CANCELLED', 'd0000000-0000-4000-8000-00000000a001', 'd0000000-0000-4000-8000-00000000b001', 'd0000000-0000-4000-8000-00000000c001'),
    -- Costa Nova Rides
    ('d0000000-0000-4000-8000-000000002001', 'Striped houses of Costa Nova by tuk-tuk',     pg_temp.lisbon(2, '14:00'),                      75,  6,  18.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a003', 'd0000000-0000-4000-8000-00000000b004', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-000000002002', 'Sunset tuk-tuk to the lighthouse',            pg_temp.lisbon(3, '17:30'),                      90,  6,  30.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a003', 'd0000000-0000-4000-8000-00000000b004', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-000000002003', 'City train tour',                             pg_temp.lisbon(1, '11:30'),                      60,  30, 8.50,  'SCHEDULED', 'd0000000-0000-4000-8000-00000000a004', 'd0000000-0000-4000-8000-00000000b005', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-000000002004', 'Morning train through the university campus', pg_temp.lisbon(5, '09:30'),                      50,  30, 7.00,  'SCHEDULED', 'd0000000-0000-4000-8000-00000000a004', 'd0000000-0000-4000-8000-00000000b005', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-000000002005', 'Weekend train to the Ria',                    pg_temp.lisbon(9, '10:00'),                      80,  30, 9.50,  'SCHEDULED', 'd0000000-0000-4000-8000-00000000a004', 'd0000000-0000-4000-8000-00000000b005', 'd0000000-0000-4000-8000-00000000c002'),
    -- Dunes Karting
    ('d0000000-0000-4000-8000-000000003001', 'Kart circuit by the dunes',                   pg_temp.lisbon(2, '16:00'),                      30,  2,  20.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a005', 'd0000000-0000-4000-8000-00000000b006', 'd0000000-0000-4000-8000-00000000c003'),
    ('d0000000-0000-4000-8000-000000003002', 'Solo kart challenge',                         pg_temp.lisbon(6, '15:00'),                      20,  1,  15.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a005', 'd0000000-0000-4000-8000-00000000b007', 'd0000000-0000-4000-8000-00000000c003'),
    ('d0000000-0000-4000-8000-000000003003', 'Night kart race',                             pg_temp.lisbon(12, '21:00'),                     45,  2,  28.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a005', 'd0000000-0000-4000-8000-00000000b006', 'd0000000-0000-4000-8000-00000000c003'),
    -- An itinerary day, in 4 days (see above); the tuk-tuk of Ria Tours at 11:00 is 1005
    ('d0000000-0000-4000-8000-000000002006', 'Market breakfast train',                    pg_temp.lisbon(4, '09:00'),                      60,  30, 7.50,  'SCHEDULED', 'd0000000-0000-4000-8000-00000000a004', 'd0000000-0000-4000-8000-00000000b005', 'd0000000-0000-4000-8000-00000000c002'),
    ('d0000000-0000-4000-8000-000000003005', 'Afternoon kart session',                    pg_temp.lisbon(4, '14:00'),                      30,  2,  20.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a005', 'd0000000-0000-4000-8000-00000000b006', 'd0000000-0000-4000-8000-00000000c003'),
    ('d0000000-0000-4000-8000-000000001007', 'Moliceiro at golden hour',                  pg_temp.lisbon(4, '17:00'),                      60,  20, 19.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a001', 'd0000000-0000-4000-8000-00000000b001', 'd0000000-0000-4000-8000-00000000c001'),
    -- Leaves in 20 minutes: not offered any more (BR12)
    ('d0000000-0000-4000-8000-000000003004', 'Last-minute kart lap',                        now() + INTERVAL '20 minutes',                   20,  2,  12.00, 'SCHEDULED', 'd0000000-0000-4000-8000-00000000a005', 'd0000000-0000-4000-8000-00000000b006', 'd0000000-0000-4000-8000-00000000c003')
) AS v(id, title, start_at, minutes, capacity, price, status, hub, vehicle, company)
JOIN trip_status s ON s.status = v.status
-- The driver of each vehicle (see the drivers above)
JOIN (VALUES
    ('d0000000-0000-4000-8000-00000000b001', 'd0000000-0000-4000-8000-00000000e001'),
    ('d0000000-0000-4000-8000-00000000b002', 'd0000000-0000-4000-8000-00000000e001'),
    ('d0000000-0000-4000-8000-00000000b003', 'd0000000-0000-4000-8000-00000000e002'),
    ('d0000000-0000-4000-8000-00000000b004', 'd0000000-0000-4000-8000-00000000e003'),
    ('d0000000-0000-4000-8000-00000000b005', 'd0000000-0000-4000-8000-00000000e004'),
    ('d0000000-0000-4000-8000-00000000b006', 'd0000000-0000-4000-8000-00000000e005'),
    ('d0000000-0000-4000-8000-00000000b007', 'd0000000-0000-4000-8000-00000000e005')
) AS d(vehicle, driver) ON d.vehicle = v.vehicle
ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, scheduled_start = EXCLUDED.scheduled_start,
    scheduled_end = EXCLUDED.scheduled_end, capacity = EXCLUDED.capacity, price = EXCLUDED.price,
    status_id = EXCLUDED.status_id, actual_start = NULL, actual_end = NULL, driver_id = EXCLUDED.driver_id;

-- A vehicle with a scheduled trip is RESERVED (SCRUM-56). Until the simulator reports telemetry, the vehicles get an
-- energy level above the 20% a trip needs, so they can be assigned.
UPDATE vehicle SET energy_level = 85.00
WHERE id::text LIKE 'd0000000-0000-4000-8000-00000000b%' AND energy_level IS NULL;
UPDATE vehicle SET status_id = (SELECT id FROM vehicle_status WHERE status = 'RESERVED')
WHERE id::text LIKE 'd0000000-0000-4000-8000-00000000b%'
    AND status_id = (SELECT id FROM vehicle_status WHERE status = 'AVAILABLE')
    AND EXISTS (SELECT 1 FROM trip t JOIN trip_status ts ON ts.id = t.status_id
        WHERE t.vehicle_id = vehicle.id AND ts.status = 'SCHEDULED');

-- ---------------------------------------------------------------------------
-- The operator dashboard (SCRUM-69), for Ria Tours (two hubs, to try the hub filter): a moliceiro in maintenance with
-- two open tickets, one past its SLA deadline (overdue) and one assigned to a technician, and a retired tuk-tuk (hidden
-- by default). Neither has trips. The deadlines are set again on every start, relative to now.
-- ---------------------------------------------------------------------------
INSERT INTO vehicle (id, code, energy_type, licence_category, seat_capacity, description, hub_id, type_id, status_id,
    company_id, energy_level, repairable)
SELECT v.id::uuid, v.code, 'ELECTRIC', v.licence, v.seats, v.description, v.hub::uuid, t.id, s.id,
    'd0000000-0000-4000-8000-00000000c001', v.energy, v.repairable
FROM (VALUES
    ('d0000000-0000-4000-8000-00000000b008', 'RT-MOL-03', 'BOAT', 20, 'Moliceiro "Barra" (broken rudder)', 'd0000000-0000-4000-8000-00000000a001', 'MOLICEIRO', 'UNDER_MAINTENANCE', 60.00, TRUE),
    ('d0000000-0000-4000-8000-00000000b009', 'RT-TUK-02', 'B',    4,  'Old green tuk-tuk',                 'd0000000-0000-4000-8000-00000000a002', 'TUKTUK',    'RETIRED',           25.00, FALSE)
) AS v(id, code, licence, seats, description, hub, type, status, energy, repairable)
JOIN type t ON t.type = v.type
JOIN vehicle_status s ON s.status = v.status
ON CONFLICT (id) DO UPDATE SET code = EXCLUDED.code, hub_id = EXCLUDED.hub_id, status_id = EXCLUDED.status_id,
    energy_level = EXCLUDED.energy_level, repairable = EXCLUDED.repairable;

INSERT INTO maintenance_ticket (id, vehicle_id, company_id, title, description, status_id, priority, opened_at,
    sla_deadline)
SELECT v.id::uuid, 'd0000000-0000-4000-8000-00000000b008', 'd0000000-0000-4000-8000-00000000c001', v.title,
    v.description, s.id, v.priority, now() - v.opened_hours_ago * INTERVAL '1 hour',
    now() - v.opened_hours_ago * INTERVAL '1 hour' + v.sla_hours * INTERVAL '1 hour'
FROM (VALUES
    ('d0000000-0000-4000-8000-00000000f501', 'Broken rudder', 'The rudder does not turn to port', 'OPEN',     'HIGH',   6, 4),   -- 2 hours overdue
    ('d0000000-0000-4000-8000-00000000f502', 'Torn seat',     NULL,                               'ASSIGNED', 'MEDIUM', 4, 24)   -- 20 hours left
) AS v(id, title, description, status, priority, opened_hours_ago, sla_hours)
JOIN maintenance_ticket_status s ON s.status = v.status
ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, description = EXCLUDED.description,
    status_id = EXCLUDED.status_id, priority = EXCLUDED.priority, opened_at = EXCLUDED.opened_at,
    sla_deadline = EXCLUDED.sla_deadline, closed_at = NULL, sla_met = NULL, outcome = NULL;

-- ---------------------------------------------------------------------------
-- Bookings (no tourist: seats taken by "other people"): one trip full, others almost full.
-- Only paid bookings have a code (it is created when the payment confirms the booking). An unpaid booking holds its
-- seats for 15 minutes only (BR15), so the one that always holds seats is paid, and the unpaid one is old enough to
-- have expired: it does not take seats. created_at is set again on every start, so the minutes are always counted from
-- the start of the application.
-- ---------------------------------------------------------------------------
INSERT INTO booking (id, seats, price, status_id, trip_id, code, created_at, expires_at)
SELECT v.id::uuid, v.seats, v.price, s.id, v.trip::uuid, v.code, now() - v.minutes_ago * interval '1 minute',
    now() - v.minutes_ago * interval '1 minute' + interval '15 minutes'
FROM (VALUES
    ('d0000000-0000-4000-8000-00000000e001', 6, 180.00, 'CONFIRMED',       'd0000000-0000-4000-8000-000000002002', 'DEV-0001', 0),  -- full
    ('d0000000-0000-4000-8000-00000000e002', 2, 50.00,  'CONFIRMED',       'd0000000-0000-4000-8000-000000001004', 'DEV-0002', 0),  -- 2 seats left
    ('d0000000-0000-4000-8000-00000000e003', 1, 15.00,  'CONFIRMED',       'd0000000-0000-4000-8000-000000003002', 'DEV-0003', 0),  -- full (1 seat)
    ('d0000000-0000-4000-8000-00000000e004', 5, 75.00,  'CONFIRMED',       'd0000000-0000-4000-8000-000000001001', 'DEV-0004', 0),
    ('d0000000-0000-4000-8000-00000000e005', 4, 72.00,  'CANCELLED',       'd0000000-0000-4000-8000-000000002001', 'DEV-0005', 0),  -- does not take seats
    ('d0000000-0000-4000-8000-00000000e006', 3, 45.00,  'PENDING_PAYMENT', 'd0000000-0000-4000-8000-000000001001', NULL,       60)   -- unpaid for an hour: expired, does not take seats
) AS v(id, seats, price, status, trip, code, minutes_ago)
JOIN booking_status s ON s.status = v.status
ON CONFLICT (id) DO UPDATE SET seats = EXCLUDED.seats, status_id = EXCLUDED.status_id, trip_id = EXCLUDED.trip_id,
    code = EXCLUDED.code, created_at = EXCLUDED.created_at, expires_at = EXCLUDED.expires_at;

-- ---------------------------------------------------------------------------
-- Payments of the paid bookings, for the revenue dashboard (SCRUM-72): each confirmed by card on an earlier day, so
-- the last 30 days show several days, with each company's part (payment_alloc, BR25). The cancelled booking was paid
-- and then refunded in full the day after. Times are relative to the start, like the bookings.
-- ---------------------------------------------------------------------------
INSERT INTO payment (id, method_id, amount, status, created_at, confirmed_at)
SELECT v.id::uuid, m.id, v.amount, v.status, now() - v.days_ago * interval '1 day' - interval '2 minutes',
    now() - v.days_ago * interval '1 day'
FROM (VALUES
    ('d0000000-0000-4000-8000-00000000f001', 180.00, 'SUCCEEDED', 2),
    ('d0000000-0000-4000-8000-00000000f002', 50.00,  'SUCCEEDED', 5),
    ('d0000000-0000-4000-8000-00000000f003', 15.00,  'SUCCEEDED', 5),
    ('d0000000-0000-4000-8000-00000000f004', 75.00,  'SUCCEEDED', 9),
    ('d0000000-0000-4000-8000-00000000f005', 72.00,  'REFUNDED',  12)
) AS v(id, amount, status, days_ago)
JOIN payment_method m ON m.method = 'CARD'
ON CONFLICT (id) DO UPDATE SET amount = EXCLUDED.amount, status = EXCLUDED.status, created_at = EXCLUDED.created_at,
    confirmed_at = EXCLUDED.confirmed_at;

INSERT INTO payment_booking (payment_id, booking_id) VALUES
    ('d0000000-0000-4000-8000-00000000f001', 'd0000000-0000-4000-8000-00000000e001'),
    ('d0000000-0000-4000-8000-00000000f002', 'd0000000-0000-4000-8000-00000000e002'),
    ('d0000000-0000-4000-8000-00000000f003', 'd0000000-0000-4000-8000-00000000e003'),
    ('d0000000-0000-4000-8000-00000000f004', 'd0000000-0000-4000-8000-00000000e004'),
    ('d0000000-0000-4000-8000-00000000f005', 'd0000000-0000-4000-8000-00000000e005')
ON CONFLICT DO NOTHING;

INSERT INTO payment_alloc (id, purpose, amount, booking_id, payment_id, company_id)
SELECT v.id::uuid, 'BOOKING', b.price, b.id, v.payment::uuid, t.company_id
FROM (VALUES
    ('d0000000-0000-4000-8000-0000000fa001', 'd0000000-0000-4000-8000-00000000e001', 'd0000000-0000-4000-8000-00000000f001'),
    ('d0000000-0000-4000-8000-0000000fa002', 'd0000000-0000-4000-8000-00000000e002', 'd0000000-0000-4000-8000-00000000f002'),
    ('d0000000-0000-4000-8000-0000000fa003', 'd0000000-0000-4000-8000-00000000e003', 'd0000000-0000-4000-8000-00000000f003'),
    ('d0000000-0000-4000-8000-0000000fa004', 'd0000000-0000-4000-8000-00000000e004', 'd0000000-0000-4000-8000-00000000f004'),
    ('d0000000-0000-4000-8000-0000000fa005', 'd0000000-0000-4000-8000-00000000e005', 'd0000000-0000-4000-8000-00000000f005')
) AS v(id, booking, payment)
JOIN booking b ON b.id = v.booking::uuid
JOIN trip t ON t.id = b.trip_id
ON CONFLICT (id) DO UPDATE SET amount = EXCLUDED.amount, booking_id = EXCLUDED.booking_id,
    payment_id = EXCLUDED.payment_id, company_id = EXCLUDED.company_id;

INSERT INTO refund (id, payment_id, booking_id, amount, percent, status, created_at) VALUES
    ('d0000000-0000-4000-8000-0000000fb005', 'd0000000-0000-4000-8000-00000000f005',
     'd0000000-0000-4000-8000-00000000e005', 72.00, 100, 'SUCCEEDED', now() - interval '11 days')
ON CONFLICT (id) DO UPDATE SET amount = EXCLUDED.amount, percent = EXCLUDED.percent, status = EXCLUDED.status,
    created_at = EXCLUDED.created_at;
