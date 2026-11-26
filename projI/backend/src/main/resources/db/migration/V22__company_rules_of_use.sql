-- Rules of use of each company (SCRUM-70): the trip durations it allows, its booking cutoff (BR12), the time a tourist
-- has to pay (BR15), the minimum energy level of its battery vehicles (BR7) and the gap between two trips of the same
-- vehicle or driver (BR8). A company without a row has the platform's defaults (RulesOfUse.defaults() in the backend):
-- 30 min to 8 h, 30 min, 15 min, 30% and 15 min.
CREATE TABLE company_rules (
    company_id             UUID PRIMARY KEY,
    min_trip_minutes       INTEGER       NOT NULL,
    max_trip_minutes       INTEGER       NOT NULL,
    booking_cutoff_minutes INTEGER       NOT NULL,
    payment_hold_minutes   INTEGER       NOT NULL,
    min_energy_level       NUMERIC(5, 2) NOT NULL,
    turnaround_gap_minutes INTEGER       NOT NULL,
    CONSTRAINT fk_company_rules_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT company_rules_trip_minutes_check
        CHECK (min_trip_minutes > 0 AND max_trip_minutes >= min_trip_minutes),
    CONSTRAINT company_rules_booking_check CHECK (booking_cutoff_minutes >= 0 AND payment_hold_minutes > 0),
    CONSTRAINT company_rules_energy_check CHECK (min_energy_level BETWEEN 0 AND 100),
    CONSTRAINT company_rules_gap_check CHECK (turnaround_gap_minutes >= 0)
);

-- Each booking keeps its own deadline to pay, set from its company's hold time when it is made (BR15): a change of the
-- rules applies to new bookings only. Bookings made before had the 15 minutes of the platform.
ALTER TABLE booking ADD COLUMN expires_at TIMESTAMP(6) WITH TIME ZONE;
UPDATE booking SET expires_at = created_at + INTERVAL '15 minutes';
ALTER TABLE booking ALTER COLUMN expires_at SET NOT NULL;

CREATE INDEX booking_trip_expires_idx ON booking (trip_id, expires_at);
