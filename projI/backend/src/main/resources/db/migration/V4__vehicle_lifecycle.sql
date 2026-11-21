-- Vehicle lifecycle (SCRUM-51): the RETIRED state and the "not repairable" mark.

-- RETIRED is the final state of a vehicle: reached from INACTIVE, or from UNDER_MAINTENANCE when the vehicle
-- is not repairable. The values must match the VehicleState Java enum.
ALTER TABLE vehicle_status DROP CONSTRAINT vehicle_status_status_check;
ALTER TABLE vehicle_status ADD CONSTRAINT vehicle_status_status_check
    CHECK (status IN ('AVAILABLE', 'RESERVED', 'IN_USE', 'UNDER_MAINTENANCE', 'INACTIVE', 'RETIRED'));

INSERT INTO vehicle_status (id, status) VALUES (gen_random_uuid(), 'RETIRED');

-- A vehicle is repairable until maintenance marks it otherwise; only then can it be retired from maintenance.
ALTER TABLE vehicle ADD COLUMN repairable BOOLEAN NOT NULL DEFAULT TRUE;
