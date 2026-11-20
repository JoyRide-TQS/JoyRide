-- Initial schema of the JoyRide domain model (Product Specification, section 3.1).

-- ---------------------------------------------------------------------------
-- Lookup tables (values must match the Java enums)
-- ---------------------------------------------------------------------------

CREATE TABLE vehicle_status (
    id     UUID PRIMARY KEY,
    status VARCHAR(255) NOT NULL UNIQUE
        CHECK (status IN ('AVAILABLE', 'RESERVED', 'IN_USE', 'UNDER_MAINTENANCE', 'INACTIVE'))
);

CREATE TABLE trip_status (
    id     UUID PRIMARY KEY,
    status VARCHAR(255) NOT NULL UNIQUE
        CHECK (status IN ('SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'))
);

CREATE TABLE booking_status (
    id     UUID PRIMARY KEY,
    status VARCHAR(255) NOT NULL UNIQUE
        CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'EXPIRED'))
);

CREATE TABLE maintenance_ticket_status (
    id     UUID PRIMARY KEY,
    status VARCHAR(255) NOT NULL UNIQUE
        CHECK (status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'CLOSED', 'CANCELLED'))
);

CREATE TABLE payment_method (
    id     UUID PRIMARY KEY,
    method VARCHAR(255) NOT NULL UNIQUE
        CHECK (method IN ('CASH', 'CARD_IN_PERSON', 'CARD', 'MB_WAY'))
);

CREATE TABLE type (
    id   UUID PRIMARY KEY,
    type VARCHAR(255) NOT NULL UNIQUE
        CHECK (type IN ('MOLICEIRO', 'TUKTUK', 'KART', 'TOURIST_TRAIN'))
);

-- ---------------------------------------------------------------------------
-- Users and role profiles
-- ---------------------------------------------------------------------------

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    external_id   VARCHAR(255) NOT NULL UNIQUE, -- "sub" claim from Keycloak; no passwords are stored
    email         VARCHAR(255) NOT NULL UNIQUE,
    role          VARCHAR(255) NOT NULL CHECK (role IN ('ADMIN', 'OPERATOR', 'TOURIST')),
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    fname         VARCHAR(255),
    lname         VARCHAR(255)
);

CREATE TABLE company (
    id                UUID PRIMARY KEY,
    name              VARCHAR(255),
    email             VARCHAR(255),
    nif               VARCHAR(255),
    stripe_account_id VARCHAR(255),
    active            BOOLEAN NOT NULL
);

CREATE TABLE admin (
    user_id UUID PRIMARY KEY,
    CONSTRAINT fk_admin_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE operator (
    user_id    UUID PRIMARY KEY,
    company_id UUID,
    CONSTRAINT fk_operator_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_operator_company FOREIGN KEY (company_id) REFERENCES company (id)
);

CREATE TABLE tourist (
    user_id    UUID PRIMARY KEY,
    birth_date DATE,
    CONSTRAINT fk_tourist_user FOREIGN KEY (user_id) REFERENCES users (id)
);

-- ---------------------------------------------------------------------------
-- Operator: staff, services, hubs and fleet
-- ---------------------------------------------------------------------------

CREATE TABLE driver (
    id               UUID PRIMARY KEY,
    licence_number   VARCHAR(255),
    licence_category VARCHAR(255),
    licence_expiry   DATE,
    fname            VARCHAR(255),
    lname            VARCHAR(255),
    company_id       UUID,
    CONSTRAINT fk_driver_company FOREIGN KEY (company_id) REFERENCES company (id)
);

CREATE TABLE service (
    id           UUID PRIMARY KEY,
    service_type VARCHAR(255),
    description  VARCHAR(255),
    company_id   UUID,
    CONSTRAINT fk_service_company FOREIGN KEY (company_id) REFERENCES company (id)
);

CREATE TABLE hub (
    id           UUID PRIMARY KEY,
    name         VARCHAR(255),
    address      VARCHAR(255),
    latitude     NUMERIC(9, 6),
    longitude    NUMERIC(9, 6),
    max_vehicles INTEGER,
    service_id   UUID,
    company_id   UUID,
    CONSTRAINT fk_hub_service FOREIGN KEY (service_id) REFERENCES service (id),
    CONSTRAINT fk_hub_company FOREIGN KEY (company_id) REFERENCES company (id)
);

CREATE TABLE vehicle (
    id                UUID PRIMARY KEY,
    code              VARCHAR(255),
    energy_type       VARCHAR(255),
    seat_capacity     INTEGER,
    description       VARCHAR(255),
    hub_id            UUID,
    type_id           UUID,
    latitude          NUMERIC(9, 6),
    longitude         NUMERIC(9, 6),
    last_telemetry_at TIMESTAMP(6) WITH TIME ZONE,
    energy_level      NUMERIC(5, 2),
    status_id         UUID,
    company_id        UUID,
    CONSTRAINT fk_vehicle_hub FOREIGN KEY (hub_id) REFERENCES hub (id),
    CONSTRAINT fk_vehicle_type FOREIGN KEY (type_id) REFERENCES type (id),
    CONSTRAINT fk_vehicle_status FOREIGN KEY (status_id) REFERENCES vehicle_status (id),
    CONSTRAINT fk_vehicle_company FOREIGN KEY (company_id) REFERENCES company (id)
);

CREATE TABLE vehicle_history (
    id           UUID PRIMARY KEY,
    vehicle_id   UUID,
    latitude     NUMERIC(9, 6),
    longitude    NUMERIC(9, 6),
    recorded_at  TIMESTAMP(6) WITH TIME ZONE,
    energy_level NUMERIC(5, 2),
    CONSTRAINT fk_vehicle_history_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicle (id)
);

CREATE TABLE maintenance_ticket (
    id          UUID PRIMARY KEY,
    vehicle_id  UUID,
    company_id  UUID,
    title       VARCHAR(255),
    description VARCHAR(255),
    status_id   UUID,
    CONSTRAINT fk_maintenance_ticket_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicle (id),
    CONSTRAINT fk_maintenance_ticket_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_maintenance_ticket_status FOREIGN KEY (status_id) REFERENCES maintenance_ticket_status (id)
);

-- ---------------------------------------------------------------------------
-- Itineraries and trips (shared by operators and tourists)
-- ---------------------------------------------------------------------------

CREATE TABLE itinerary (
    id         UUID PRIMARY KEY,
    name       VARCHAR(255),
    user_id    UUID,
    company_id UUID,
    CONSTRAINT fk_itinerary_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_itinerary_company FOREIGN KEY (company_id) REFERENCES company (id)
);

CREATE TABLE trip (
    id              UUID PRIMARY KEY,
    title           VARCHAR(255),
    route           JSONB,
    scheduled_start TIMESTAMP(6) WITH TIME ZONE,
    scheduled_end   TIMESTAMP(6) WITH TIME ZONE,
    capacity        INTEGER,
    price           NUMERIC(10, 2),
    status_id       UUID,
    actual_start    TIMESTAMP(6) WITH TIME ZONE,
    actual_end      TIMESTAMP(6) WITH TIME ZONE,
    itinerary_id    UUID,
    hub_id          UUID,
    vehicle_id      UUID,
    driver_id       UUID,
    company_id      UUID,
    CONSTRAINT fk_trip_status FOREIGN KEY (status_id) REFERENCES trip_status (id),
    CONSTRAINT fk_trip_itinerary FOREIGN KEY (itinerary_id) REFERENCES itinerary (id),
    CONSTRAINT fk_trip_hub FOREIGN KEY (hub_id) REFERENCES hub (id),
    CONSTRAINT fk_trip_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicle (id),
    CONSTRAINT fk_trip_driver FOREIGN KEY (driver_id) REFERENCES driver (id),
    CONSTRAINT fk_trip_company FOREIGN KEY (company_id) REFERENCES company (id)
);

-- ---------------------------------------------------------------------------
-- Tourist side: bookings
-- ---------------------------------------------------------------------------

CREATE TABLE booking (
    id            UUID PRIMARY KEY,
    seats         INTEGER,
    price         NUMERIC(10, 2),
    status_id     UUID,
    tourist_id    UUID,
    trip_id       UUID,
    code          VARCHAR(255),
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    checked_in_at TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT fk_booking_status FOREIGN KEY (status_id) REFERENCES booking_status (id),
    CONSTRAINT fk_booking_tourist FOREIGN KEY (tourist_id) REFERENCES tourist (user_id),
    CONSTRAINT fk_booking_trip FOREIGN KEY (trip_id) REFERENCES trip (id)
);

-- ---------------------------------------------------------------------------
-- Payments
-- ---------------------------------------------------------------------------

CREATE TABLE payment (
    id         UUID PRIMARY KEY,
    method_id  UUID,
    amount     NUMERIC(10, 2),
    tourist_id UUID,
    CONSTRAINT fk_payment_method FOREIGN KEY (method_id) REFERENCES payment_method (id),
    CONSTRAINT fk_payment_tourist FOREIGN KEY (tourist_id) REFERENCES tourist (user_id)
);

CREATE TABLE payment_alloc (
    id         UUID PRIMARY KEY,
    purpose    VARCHAR(255),
    amount     NUMERIC(10, 2),
    booking_id UUID,
    payment_id UUID,
    company_id UUID,
    CONSTRAINT fk_payment_alloc_booking FOREIGN KEY (booking_id) REFERENCES booking (id),
    CONSTRAINT fk_payment_alloc_payment FOREIGN KEY (payment_id) REFERENCES payment (id),
    CONSTRAINT fk_payment_alloc_company FOREIGN KEY (company_id) REFERENCES company (id)
);

-- ---------------------------------------------------------------------------
-- Lookup values
-- ---------------------------------------------------------------------------

INSERT INTO vehicle_status (id, status) VALUES
    (gen_random_uuid(), 'AVAILABLE'),
    (gen_random_uuid(), 'RESERVED'),
    (gen_random_uuid(), 'IN_USE'),
    (gen_random_uuid(), 'UNDER_MAINTENANCE'),
    (gen_random_uuid(), 'INACTIVE');

INSERT INTO trip_status (id, status) VALUES
    (gen_random_uuid(), 'SCHEDULED'),
    (gen_random_uuid(), 'IN_PROGRESS'),
    (gen_random_uuid(), 'COMPLETED'),
    (gen_random_uuid(), 'CANCELLED');

INSERT INTO booking_status (id, status) VALUES
    (gen_random_uuid(), 'PENDING_PAYMENT'),
    (gen_random_uuid(), 'CONFIRMED'),
    (gen_random_uuid(), 'COMPLETED'),
    (gen_random_uuid(), 'CANCELLED'),
    (gen_random_uuid(), 'EXPIRED');

INSERT INTO maintenance_ticket_status (id, status) VALUES
    (gen_random_uuid(), 'OPEN'),
    (gen_random_uuid(), 'ASSIGNED'),
    (gen_random_uuid(), 'IN_PROGRESS'),
    (gen_random_uuid(), 'CLOSED'),
    (gen_random_uuid(), 'CANCELLED');

INSERT INTO payment_method (id, method) VALUES
    (gen_random_uuid(), 'CASH'),
    (gen_random_uuid(), 'CARD_IN_PERSON'),
    (gen_random_uuid(), 'CARD'),
    (gen_random_uuid(), 'MB_WAY');

INSERT INTO type (id, type) VALUES
    (gen_random_uuid(), 'MOLICEIRO'),
    (gen_random_uuid(), 'TUKTUK'),
    (gen_random_uuid(), 'KART'),
    (gen_random_uuid(), 'TOURIST_TRAIN');
