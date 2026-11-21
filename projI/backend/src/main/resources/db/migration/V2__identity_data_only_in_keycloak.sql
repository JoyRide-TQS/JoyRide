-- Keycloak is the only source of identity data: email, names, birth date and roles are read from the access
-- token (or Keycloak's API), never copied here. Keycloak also enforces that emails are unique ignoring case (BR2).
-- users keeps only the link to the Keycloak account; tourist and operator stay as targets of foreign keys.
ALTER TABLE users DROP COLUMN email;
ALTER TABLE users DROP COLUMN fname;
ALTER TABLE users DROP COLUMN lname;
ALTER TABLE tourist DROP COLUMN birth_date;
