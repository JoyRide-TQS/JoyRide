-- Driver registration (SCRUM-53). A company registers a licence number only once, while another company may use it
-- (BR34); the application stores it trimmed in upper case, so an exact comparison is enough. The licence categories
-- must match the LicenceCategory Java enum, as on vehicle.licence_category.

ALTER TABLE driver ADD CONSTRAINT driver_licence_category_check
    CHECK (licence_category IN ('AM', 'A1', 'A2', 'A', 'B', 'C', 'D', 'BOAT'));

CREATE UNIQUE INDEX ux_driver_company_licence_number ON driver (company_id, licence_number);
