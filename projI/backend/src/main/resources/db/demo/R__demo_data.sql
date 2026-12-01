-- DEMONSTRATION DATA: the curated dataset of the deployed platform, loaded by the "demo" profile
-- (application-demo.properties). It is not the development data (db/dev), which is re-applied on every start and never
-- runs in CI or production.
--
-- Loaded once, on an empty database: everything below is skipped as soon as a company exists, so the data the platform
-- gathers afterwards (and any change to these rows) is never overwritten by a later deploy. Flyway runs this file again
-- only when its checksum changes, and even then the check below keeps it from loading twice. Edit it only to keep it
-- valid against new migrations (a fresh database runs it after all of them).
--
-- Synthetic data only: example companies, hubs, vehicles, drivers and trips around Aveiro, trips over the 4 weeks
-- after the first deploy. No users or bookings: accounts live in Keycloak (keycloak-init creates the demo ones) and a
-- tourist's JoyRide account is only created at their first login.

-- Today + days, at a time of day, in Lisbon time (the platform's time zone).
CREATE OR REPLACE FUNCTION pg_temp.demo_lisbon(days INTEGER, time_of_day TIME) RETURNS TIMESTAMPTZ AS $$
    SELECT (((now() AT TIME ZONE 'Europe/Lisbon')::date + days) + time_of_day) AT TIME ZONE 'Europe/Lisbon'
$$ LANGUAGE sql;

DO $demo$
BEGIN
    IF EXISTS (SELECT 1 FROM company) THEN
        RAISE NOTICE 'Demonstration data skipped: the database already has companies.';
        RETURN;
    END IF;

    -- Companies
    INSERT INTO company (id, name, email, nif, stripe_account_id, active) VALUES
        ('de000000-0000-4000-8000-00000000c001', 'Ria Tours',        'ria-tours@example.test',  '999999990', NULL, TRUE),
        ('de000000-0000-4000-8000-00000000c002', 'Costa Nova Rides', 'costa-nova@example.test', '999999991', NULL, TRUE),
        ('de000000-0000-4000-8000-00000000c003', 'Dunes Karting',    'dunes@example.test',      '999999992', NULL, TRUE);

    -- Hubs (departure points). "Hub Centro" exists in two companies: the search matches hubs by name.
    INSERT INTO hub (id, name, address, latitude, longitude, max_vehicles, opening_hours, closing_hours, company_id) VALUES
        ('de000000-0000-4000-8000-00000000a001', 'Hub Ria',        'Canal Central, Aveiro',            40.641100, -8.653600, 10, '09:00', '20:00', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-00000000a002', 'Hub Centro',     'Praça do Peixe, Aveiro',           40.642600, -8.655700, 8,  '09:00', '19:00', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-00000000a003', 'Hub Centro',     'Rua João Mendonça, Aveiro',        40.642000, -8.654200, 6,  '10:00', '19:00', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-00000000a004', 'Hub Estação',    'Largo da Estação, Aveiro',         40.643700, -8.640800, 5,  '08:00', '18:00', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-00000000a005', 'Hub Costa Nova', 'Avenida José Estêvão, Costa Nova', 40.614300, -8.751400, 12, '10:00', '20:00', 'de000000-0000-4000-8000-00000000c003');

    -- Vehicles (status and type come from the lookup tables, whose ids differ between databases), with the energy a
    -- trip needs until the simulator reports telemetry
    INSERT INTO vehicle (id, code, energy_type, licence_category, seat_capacity, description, hub_id, type_id,
        status_id, company_id, energy_level)
    SELECT v.id::uuid, v.code, v.energy, v.licence, v.seats, v.description, v.hub::uuid, t.id, s.id, v.company::uuid,
        85.00
    FROM (VALUES
        ('de000000-0000-4000-8000-00000000b001', 'RT-MOL-01', 'ELECTRIC', 'BOAT', 20, 'Moliceiro "Ria"',     'de000000-0000-4000-8000-00000000a001', 'MOLICEIRO',     'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-00000000b002', 'RT-MOL-02', 'ELECTRIC', 'BOAT', 16, 'Moliceiro "Salinas"', 'de000000-0000-4000-8000-00000000a001', 'MOLICEIRO',     'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-00000000b003', 'RT-TUK-01', 'ELECTRIC', 'B',    4,  'Yellow tuk-tuk',      'de000000-0000-4000-8000-00000000a002', 'TUKTUK',        'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-00000000b004', 'CN-TUK-01', 'ELECTRIC', 'B',    6,  'Striped tuk-tuk',     'de000000-0000-4000-8000-00000000a003', 'TUKTUK',        'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-00000000b005', 'CN-TRN-01', 'DIESEL',   'D',    30, 'City train',          'de000000-0000-4000-8000-00000000a004', 'TOURIST_TRAIN', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-00000000b006', 'DK-KRT-01', 'PETROL',   'B',    2,  'Two-seat kart',       'de000000-0000-4000-8000-00000000a005', 'KART',          'de000000-0000-4000-8000-00000000c003'),
        ('de000000-0000-4000-8000-00000000b007', 'DK-KRT-02', 'ELECTRIC', 'B',    1,  'Single-seat kart',    'de000000-0000-4000-8000-00000000a005', 'KART',          'de000000-0000-4000-8000-00000000c003')
    ) AS v(id, code, energy, licence, seats, description, hub, type, company)
    JOIN type t ON t.type = v.type
    JOIN vehicle_status s ON s.status = 'AVAILABLE';

    -- Drivers (SCRUM-53), each with the licence of the vehicles they drive (SCRUM-56)
    INSERT INTO driver (id, fname, lname, licence_number, licence_expiry, company_id) VALUES
        ('de000000-0000-4000-8000-00000000e001', 'Rita',   'Example', 'RT-000001', DATE '2031-06-30', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-00000000e002', 'Bruno',  'Sample',  'RT-000002', DATE '2030-03-31', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-00000000e003', 'Carla',  'Example', 'CN-000001', DATE '2029-09-30', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-00000000e004', 'Nuno',   'Sample',  'CN-000002', DATE '2032-01-31', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-00000000e005', 'Duarte', 'Example', 'DK-000001', DATE '2030-12-31', 'de000000-0000-4000-8000-00000000c003');

    INSERT INTO driver_licence_category (driver_id, licence_category) VALUES
        ('de000000-0000-4000-8000-00000000e001', 'B'),
        ('de000000-0000-4000-8000-00000000e001', 'BOAT'),
        ('de000000-0000-4000-8000-00000000e002', 'B'),
        ('de000000-0000-4000-8000-00000000e003', 'B'),
        ('de000000-0000-4000-8000-00000000e004', 'B'),
        ('de000000-0000-4000-8000-00000000e004', 'D'),
        ('de000000-0000-4000-8000-00000000e005', 'B');

    -- Scheduled trips over the 4 weeks after the first deploy, each with a vehicle and a driver (tourists only see
    -- those, SCRUM-54), within its hub's opening hours and the default rules of use (30 min to 8 h, SCRUM-70). On day
    -- 4, four trips of three companies follow each other at least 15 minutes apart, to try an itinerary (BR13).
    INSERT INTO trip (id, title, scheduled_start, scheduled_end, capacity, price, status_id, actual_start, actual_end,
        hub_id, vehicle_id, driver_id, company_id)
    SELECT v.id::uuid, v.title, v.start_at, v.start_at + v.minutes * INTERVAL '1 minute', v.capacity, v.price, s.id,
        NULL, NULL, v.hub::uuid, v.vehicle::uuid, d.driver::uuid, v.company::uuid
    FROM (VALUES
        -- Ria Tours
        ('de000000-0000-4000-8000-000000001001', 'Ria by boat: the canals of Aveiro',                  pg_temp.demo_lisbon(1, '10:00'),  45,  20, 15.00, 'de000000-0000-4000-8000-00000000a001', 'de000000-0000-4000-8000-00000000b001', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-000000001002', 'Moliceiro to the salt pans',                         pg_temp.demo_lisbon(2, '10:00'),  120, 16, 22.00, 'de000000-0000-4000-8000-00000000a001', 'de000000-0000-4000-8000-00000000b002', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-000000001003', 'Sunset on the Ria',                                  pg_temp.demo_lisbon(3, '18:30'),  60,  20, 18.00, 'de000000-0000-4000-8000-00000000a001', 'de000000-0000-4000-8000-00000000b001', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-000000001004', 'Old town ride with stops at the Art Nouveau houses', pg_temp.demo_lisbon(2, '15:00'),  90,  4,  25.00, 'de000000-0000-4000-8000-00000000a002', 'de000000-0000-4000-8000-00000000b003', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-000000001005', 'Aveiro by tuk-tuk',                                  pg_temp.demo_lisbon(4, '11:00'),  60,  4,  20.00, 'de000000-0000-4000-8000-00000000a002', 'de000000-0000-4000-8000-00000000b003', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-000000001006', 'Moliceiro at golden hour',                           pg_temp.demo_lisbon(4, '17:00'),  60,  20, 19.00, 'de000000-0000-4000-8000-00000000a001', 'de000000-0000-4000-8000-00000000b001', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-000000001007', 'Morning canals',                                     pg_temp.demo_lisbon(8, '09:30'),  45,  20, 15.00, 'de000000-0000-4000-8000-00000000a001', 'de000000-0000-4000-8000-00000000b001', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-000000001008', 'Salt pans and flamingos',                            pg_temp.demo_lisbon(15, '10:00'), 120, 16, 24.00, 'de000000-0000-4000-8000-00000000a001', 'de000000-0000-4000-8000-00000000b002', 'de000000-0000-4000-8000-00000000c001'),
        ('de000000-0000-4000-8000-000000001009', 'Aveiro by tuk-tuk',                                  pg_temp.demo_lisbon(22, '11:00'), 60,  4,  20.00, 'de000000-0000-4000-8000-00000000a002', 'de000000-0000-4000-8000-00000000b003', 'de000000-0000-4000-8000-00000000c001'),
        -- Costa Nova Rides
        ('de000000-0000-4000-8000-000000002001', 'Striped houses of Costa Nova by tuk-tuk',            pg_temp.demo_lisbon(2, '14:00'),  75,  6,  18.00, 'de000000-0000-4000-8000-00000000a003', 'de000000-0000-4000-8000-00000000b004', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-000000002002', 'Sunset tuk-tuk to the lighthouse',                   pg_temp.demo_lisbon(3, '17:00'),  90,  6,  30.00, 'de000000-0000-4000-8000-00000000a003', 'de000000-0000-4000-8000-00000000b004', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-000000002003', 'City train tour',                                    pg_temp.demo_lisbon(1, '11:30'),  60,  30, 8.50,  'de000000-0000-4000-8000-00000000a004', 'de000000-0000-4000-8000-00000000b005', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-000000002004', 'Market breakfast train',                             pg_temp.demo_lisbon(4, '09:00'),  60,  30, 7.50,  'de000000-0000-4000-8000-00000000a004', 'de000000-0000-4000-8000-00000000b005', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-000000002005', 'Morning train through the university campus',        pg_temp.demo_lisbon(5, '09:30'),  50,  30, 7.00,  'de000000-0000-4000-8000-00000000a004', 'de000000-0000-4000-8000-00000000b005', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-000000002006', 'Weekend train to the Ria',                           pg_temp.demo_lisbon(9, '10:00'),  80,  30, 9.50,  'de000000-0000-4000-8000-00000000a004', 'de000000-0000-4000-8000-00000000b005', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-000000002007', 'Striped houses of Costa Nova by tuk-tuk',            pg_temp.demo_lisbon(16, '14:00'), 75,  6,  18.00, 'de000000-0000-4000-8000-00000000a003', 'de000000-0000-4000-8000-00000000b004', 'de000000-0000-4000-8000-00000000c002'),
        ('de000000-0000-4000-8000-000000002008', 'City train tour',                                    pg_temp.demo_lisbon(23, '11:30'), 60,  30, 8.50,  'de000000-0000-4000-8000-00000000a004', 'de000000-0000-4000-8000-00000000b005', 'de000000-0000-4000-8000-00000000c002'),
        -- Dunes Karting
        ('de000000-0000-4000-8000-000000003001', 'Kart circuit by the dunes',                          pg_temp.demo_lisbon(2, '16:00'),  30,  2,  20.00, 'de000000-0000-4000-8000-00000000a005', 'de000000-0000-4000-8000-00000000b006', 'de000000-0000-4000-8000-00000000c003'),
        ('de000000-0000-4000-8000-000000003002', 'Afternoon kart session',                             pg_temp.demo_lisbon(4, '14:00'),  30,  2,  20.00, 'de000000-0000-4000-8000-00000000a005', 'de000000-0000-4000-8000-00000000b006', 'de000000-0000-4000-8000-00000000c003'),
        ('de000000-0000-4000-8000-000000003003', 'Solo kart challenge',                                pg_temp.demo_lisbon(6, '15:00'),  30,  1,  15.00, 'de000000-0000-4000-8000-00000000a005', 'de000000-0000-4000-8000-00000000b007', 'de000000-0000-4000-8000-00000000c003'),
        ('de000000-0000-4000-8000-000000003004', 'Evening kart race',                                  pg_temp.demo_lisbon(12, '18:30'), 45,  2,  28.00, 'de000000-0000-4000-8000-00000000a005', 'de000000-0000-4000-8000-00000000b006', 'de000000-0000-4000-8000-00000000c003'),
        ('de000000-0000-4000-8000-000000003005', 'Kart circuit by the dunes',                          pg_temp.demo_lisbon(26, '16:00'), 30,  2,  20.00, 'de000000-0000-4000-8000-00000000a005', 'de000000-0000-4000-8000-00000000b006', 'de000000-0000-4000-8000-00000000c003')
    ) AS v(id, title, start_at, minutes, capacity, price, hub, vehicle, company)
    JOIN trip_status s ON s.status = 'SCHEDULED'
    -- The driver of each vehicle
    JOIN (VALUES
        ('de000000-0000-4000-8000-00000000b001', 'de000000-0000-4000-8000-00000000e001'),
        ('de000000-0000-4000-8000-00000000b002', 'de000000-0000-4000-8000-00000000e001'),
        ('de000000-0000-4000-8000-00000000b003', 'de000000-0000-4000-8000-00000000e002'),
        ('de000000-0000-4000-8000-00000000b004', 'de000000-0000-4000-8000-00000000e003'),
        ('de000000-0000-4000-8000-00000000b005', 'de000000-0000-4000-8000-00000000e004'),
        ('de000000-0000-4000-8000-00000000b006', 'de000000-0000-4000-8000-00000000e005'),
        ('de000000-0000-4000-8000-00000000b007', 'de000000-0000-4000-8000-00000000e005')
    ) AS d(vehicle, driver) ON d.vehicle = v.vehicle;

    -- A vehicle with a scheduled trip is RESERVED (SCRUM-56)
    UPDATE vehicle SET status_id = (SELECT id FROM vehicle_status WHERE status = 'RESERVED')
    WHERE id::text LIKE 'de000000-0000-4000-8000-00000000b%'
        AND EXISTS (SELECT 1 FROM trip t JOIN trip_status ts ON ts.id = t.status_id
            WHERE t.vehicle_id = vehicle.id AND ts.status = 'SCHEDULED');
END
$demo$;
