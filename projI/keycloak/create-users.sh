#!/bin/bash
# Creates the JoyRide users configured in the environment in the joyride realm (run by the keycloak-init service on
# every `docker compose up`):
# - the first platform admin (JOYRIDE_ADMIN_EMAIL, JOYRIDE_ADMIN_PASSWORD), who then registers companies and operators;
# - optionally, a development operator (JOYRIDE_OPERATOR_EMAIL, JOYRIDE_OPERATOR_PASSWORD), without a company until an
#   admin sets it.
# Emails and passwords come from projI/.env, never from the repository. A user is skipped if its email or password is
# not set, or if it already exists.
set -euo pipefail

kcadm() {
    /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config
}

# create_user <email> <password> <realm role> <first name> <last name>
create_user() {
    local email=$1 password=$2 role=$3 first_name=$4 last_name=$5

    if [ -z "${email}" ] || [ -z "${password}" ]; then
        echo "No ${role} user configured (email or password not set): skipped."
        return 0
    fi

    local existing
    existing=$(kcadm get users -r joyride -q email="${email}" -q exact=true --fields id --format csv --noquotes)
    if [ -n "${existing}" ]; then
        echo "${role} user ${email} already exists."
        return 0
    fi

    kcadm create users -r joyride \
        -s username="${email}" -s email="${email}" \
        -s firstName="${first_name}" -s lastName="${last_name}" -s enabled=true -s emailVerified=true
    kcadm set-password -r joyride --username "${email}" --new-password "${password}"
    kcadm add-roles -r joyride --uusername "${email}" --rolename "${role}"
    # New users get the default roles (TOURIST); admins and operators are not tourists.
    kcadm remove-roles -r joyride --uusername "${email}" --rolename default-roles-joyride

    echo "${role} user ${email} created."
}

kcadm config credentials --server "${KEYCLOAK_URL}" --realm master \
    --user "${KEYCLOAK_ADMIN_USER}" --password "${KEYCLOAK_ADMIN_PASSWORD}"

create_user "${JOYRIDE_ADMIN_EMAIL:-}" "${JOYRIDE_ADMIN_PASSWORD:-}" ADMIN Platform Admin
create_user "${JOYRIDE_OPERATOR_EMAIL:-}" "${JOYRIDE_OPERATOR_PASSWORD:-}" OPERATOR Dev Operator
