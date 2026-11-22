-- Registering and editing vehicles (SCRUM-52): the energy type comes from a fixed list, and each vehicle states
-- the driving licence it requires. The values must match the EnergyType and LicenceCategory Java enums.
-- Both stay nullable for vehicles stored before this migration.
ALTER TABLE vehicle ADD CONSTRAINT vehicle_energy_type_check
    CHECK (energy_type IN ('ELECTRIC', 'DIESEL', 'PETROL', 'HYBRID'));

ALTER TABLE vehicle ADD COLUMN licence_category VARCHAR(16);
ALTER TABLE vehicle ADD CONSTRAINT vehicle_licence_category_check
    CHECK (licence_category IN ('AM', 'A1', 'A2', 'A', 'B', 'C', 'D', 'BOAT'));
