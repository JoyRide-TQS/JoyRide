#!/bin/bash
# Creates the first JoyRide platform admin in the joyride realm (run once by the keycloak-init service).
# The admin then registers companies and their operators. Email and password come from the environment
# (JOYRIDE_ADMIN_EMAIL, JOYRIDE_ADMIN_PASSWORD in projI/.env), never from the repository.
# Does nothing if they are not set or if the admin already exists.
set -euo pipefail

if [ -z "${JOYRIDE_ADMIN_EMAIL:-}" ] || [ -z "${JOYRIDE_ADMIN_PASSWORD:-}" ]; then
    echo "JOYRIDE_ADMIN_EMAIL or JOYRIDE_ADMIN_PASSWORD not set: no platform admin created."
    exit 0
fi

kcadm() {
    /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config
}

kcadm config credentials --server "${KEYCLOAK_URL}" --realm master \
    --user "${KEYCLOAK_ADMIN_USER}" --password "${KEYCLOAK_ADMIN_PASSWORD}"

existing=$(kcadm get users -r joyride -q email="${JOYRIDE_ADMIN_EMAIL}" -q exact=true --fields id --format csv --noquotes)
if [ -n "${existing}" ]; then
    echo "Platform admin ${JOYRIDE_ADMIN_EMAIL} already exists."
    exit 0
fi

kcadm create users -r joyride \
    -s username="${JOYRIDE_ADMIN_EMAIL}" -s email="${JOYRIDE_ADMIN_EMAIL}" \
    -s firstName=Platform -s lastName=Admin -s enabled=true -s emailVerified=true
kcadm set-password -r joyride --username "${JOYRIDE_ADMIN_EMAIL}" --new-password "${JOYRIDE_ADMIN_PASSWORD}"
kcadm add-roles -r joyride --uusername "${JOYRIDE_ADMIN_EMAIL}" --rolename ADMIN
# New users get the default roles (TOURIST); the platform admin is not a tourist.
kcadm remove-roles -r joyride --uusername "${JOYRIDE_ADMIN_EMAIL}" --rolename default-roles-joyride

echo "Platform admin ${JOYRIDE_ADMIN_EMAIL} created."
