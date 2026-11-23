-- Opening a maintenance ticket with an SLA deadline (SCRUM-66).

-- A ticket has a priority, the time it was opened and its SLA deadline: 4 h (HIGH), 24 h (MEDIUM) or 72 h (LOW)
-- after the opening (BR29). The priorities must match the MaintenancePriority Java enum. No API created tickets
-- before this story; any older row gets MEDIUM, opened now, so the columns can be NOT NULL.
ALTER TABLE maintenance_ticket ADD COLUMN priority VARCHAR(16);
ALTER TABLE maintenance_ticket ADD COLUMN opened_at TIMESTAMP(6) WITH TIME ZONE;
ALTER TABLE maintenance_ticket ADD COLUMN sla_deadline TIMESTAMP(6) WITH TIME ZONE;

UPDATE maintenance_ticket
SET priority = 'MEDIUM', opened_at = now(), sla_deadline = now() + INTERVAL '24 hours'
WHERE priority IS NULL;

ALTER TABLE maintenance_ticket ALTER COLUMN priority SET NOT NULL;
ALTER TABLE maintenance_ticket ALTER COLUMN opened_at SET NOT NULL;
ALTER TABLE maintenance_ticket ALTER COLUMN sla_deadline SET NOT NULL;
ALTER TABLE maintenance_ticket ADD CONSTRAINT maintenance_ticket_priority_check
    CHECK (priority IN ('HIGH', 'MEDIUM', 'LOW'));

-- The operator describes the problem in up to 2000 characters (agreed with the PO).
ALTER TABLE maintenance_ticket ALTER COLUMN description TYPE VARCHAR(2000);

-- The company's list of tickets, by state and deadline.
CREATE INDEX maintenance_ticket_company_deadline_idx ON maintenance_ticket (company_id, sla_deadline);
