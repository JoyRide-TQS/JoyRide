-- Closing a maintenance ticket (SCRUM-67).

-- A closed ticket records when it was closed, whether that was by its SLA deadline (BR30) and whether the vehicle was
-- repaired. The outcomes must match the MaintenanceOutcome Java enum. Open and cancelled tickets leave them empty.
ALTER TABLE maintenance_ticket ADD COLUMN closed_at TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE maintenance_ticket ADD COLUMN sla_met BOOLEAN;
ALTER TABLE maintenance_ticket ADD COLUMN outcome VARCHAR(16);
ALTER TABLE maintenance_ticket ADD CONSTRAINT maintenance_ticket_outcome_check
    CHECK (outcome IN ('REPAIRED', 'NOT_REPAIRABLE'));

-- The open tickets of a vehicle, read when one of them is closed or cancelled.
CREATE INDEX maintenance_ticket_vehicle_idx ON maintenance_ticket (vehicle_id);
