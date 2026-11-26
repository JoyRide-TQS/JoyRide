-- SCRUM-46: the times a component of the platform was down, and the notification that tells the admins.
-- Versioned 21, after the migrations of the open SCRUM-65 (V17 to V19) and SCRUM-70 branches.

-- One row per outage: when the component went down, why (a fixed text without secrets), and when it came back (null
-- while it is still down). The components must match the SystemComponent Java enum.
CREATE TABLE component_outage (
    id         UUID PRIMARY KEY,
    component  VARCHAR(32) NOT NULL CHECK (component IN ('BACKEND', 'DATABASE', 'KEYCLOAK', 'PAYMENT_GATEWAY')),
    reason     VARCHAR(255) NOT NULL,
    started_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    ended_at   TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT ck_component_outage_times CHECK (ended_at IS NULL OR ended_at >= started_at)
);

-- A component is down at most once at a time.
CREATE UNIQUE INDEX ux_component_outage_open ON component_outage (component) WHERE ended_at IS NULL;

-- The admin reads the latest outages first.
CREATE INDEX ix_component_outage_started ON component_outage (started_at DESC);

-- Admins are told when a component goes down. The types must match the NotificationType Java enum.
ALTER TABLE notification DROP CONSTRAINT notification_type_check;
ALTER TABLE notification ADD CONSTRAINT notification_type_check
    CHECK (type IN ('TRIP_RESCHEDULED', 'TRIP_CANCELLED', 'TRIP_TIMES_CORRECTED', 'TRIP_VEHICLE_WITHDRAWN',
                    'SYSTEM_COMPONENT_DOWN'));
