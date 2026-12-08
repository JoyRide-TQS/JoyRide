-- Fleet telemetry (SCRUM-264). The fleet simulator reports each vehicle's energy, position, lock state and faults;
-- energy_level, latitude, longitude and last_telemetry_at already exist (V1).

-- Each reading names its vehicle by code, ignoring case (Spring Data's IgnoreCase compares upper())
CREATE INDEX ix_vehicle_code_upper ON vehicle (upper(code));

-- Whether the vehicle is locked, as last reported; NULL until it reports.
ALTER TABLE vehicle ADD COLUMN locked BOOLEAN;

-- The vehicle's current fault, as reported (e.g. FLAT_TIRE). It is only recorded and shown to the operator: it does not
-- change the vehicle's state, nor open a maintenance ticket. The severity is NULL when only a reading reported the fault.
ALTER TABLE vehicle ADD COLUMN fault_code VARCHAR(64);
ALTER TABLE vehicle ADD COLUMN fault_severity VARCHAR(16)
    CONSTRAINT ck_vehicle_fault_severity CHECK (fault_severity IN ('INFO', 'WARNING', 'CRITICAL'));
ALTER TABLE vehicle ADD COLUMN fault_since TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE vehicle ADD CONSTRAINT ck_vehicle_fault_complete
    CHECK ((fault_code IS NULL AND fault_severity IS NULL AND fault_since IS NULL)
        OR (fault_code IS NOT NULL AND fault_since IS NOT NULL));

-- The admin's system health also watches the fleet simulator, through the message broker.
ALTER TABLE component_outage DROP CONSTRAINT component_outage_component_check;
ALTER TABLE component_outage ADD CONSTRAINT component_outage_component_check
    CHECK (component IN ('BACKEND', 'DATABASE', 'KEYCLOAK', 'PAYMENT_GATEWAY', 'FLEET_SIMULATOR'));
