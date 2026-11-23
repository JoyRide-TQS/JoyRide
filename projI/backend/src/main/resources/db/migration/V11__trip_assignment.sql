-- Assigning a vehicle and a driver to a trip (SCRUM-56).

-- A driver holds one or more licence categories and drives only vehicles that require one of them (AC6). The
-- categories must match the LicenceCategory Java enum, as on vehicle.licence_category. They go with their driver,
-- also on bulk deletes.
CREATE TABLE driver_licence_category (
    driver_id        UUID        NOT NULL,
    licence_category VARCHAR(16) NOT NULL,
    CONSTRAINT pk_driver_licence_category PRIMARY KEY (driver_id, licence_category),
    CONSTRAINT fk_driver_licence_category_driver FOREIGN KEY (driver_id) REFERENCES driver (id) ON DELETE CASCADE,
    CONSTRAINT driver_licence_category_check
        CHECK (licence_category IN ('AM', 'A1', 'A2', 'A', 'B', 'C', 'D', 'BOAT'))
);

-- Each driver registered before keeps the one category they had.
INSERT INTO driver_licence_category (driver_id, licence_category)
SELECT id, licence_category FROM driver WHERE licence_category IS NOT NULL;

ALTER TABLE driver DROP CONSTRAINT driver_licence_category_check;
ALTER TABLE driver DROP COLUMN licence_category;

-- A vehicle is RESERVED while it has a scheduled trip (AC1, AC9); vehicles assigned before keep that rule.
UPDATE vehicle SET status_id = (SELECT id FROM vehicle_status WHERE status = 'RESERVED')
WHERE status_id = (SELECT id FROM vehicle_status WHERE status = 'AVAILABLE')
  AND EXISTS (SELECT 1 FROM trip t JOIN trip_status ts ON ts.id = t.status_id
              WHERE t.vehicle_id = vehicle.id AND ts.status = 'SCHEDULED');
