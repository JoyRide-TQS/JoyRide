-- SCRUM-48: admins register companies. A company has a name, a contact email and a NIF (9 digits). The name is
-- unique ignoring case and the NIF is unique. Companies are only registered through the admin API, which checks
-- this first; the indexes keep two concurrent registrations from creating the same company.
ALTER TABLE company ALTER COLUMN name SET NOT NULL;
ALTER TABLE company ALTER COLUMN email SET NOT NULL;
ALTER TABLE company ALTER COLUMN nif SET NOT NULL;

CREATE UNIQUE INDEX ux_company_name ON company (lower(name));
CREATE UNIQUE INDEX ux_company_nif ON company (nif);

-- Operators of a company, e.g. to disable their accounts when the company is deactivated.
CREATE INDEX ix_operator_company ON operator (company_id);
