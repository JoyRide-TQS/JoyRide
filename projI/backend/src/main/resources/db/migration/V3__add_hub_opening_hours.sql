-- Hub management (SCRUM-50).

-- Opening hours of a hub (domain model, Hub: opening_hours and closing_hours).
-- Stored as times of day, with no date or time zone: they repeat every day, in Europe/Lisbon time.
-- A closing time earlier than the opening time means the hub closes after midnight (e.g. 19:00-02:00).
-- BR31: the opening time can never be equal to the closing time.
ALTER TABLE hub
    ADD COLUMN opening_hours TIME(0),
    ADD COLUMN closing_hours TIME(0),
    ADD CONSTRAINT ck_hub_opening_hours CHECK (opening_hours <> closing_hours);

-- A hub name is unique within its company, ignoring case. Other companies may use the same name.
CREATE UNIQUE INDEX ux_hub_company_name ON hub (company_id, lower(name));
