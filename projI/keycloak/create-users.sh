#!/bin/bash
# Configures the joyride realm from the environment (run by the keycloak-init service on every `docker compose up`):
# - the secret and roles of the joyride-backend client's service account (JOYRIDE_BACKEND_CLIENT_SECRET), with which
#   the backend manages accounts;
# and creates the JoyRide users configured there:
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

# Lets the backend manage accounts (admin features, SCRUM-48) as the service account of the joyride-backend client:
# sets the client's secret from JOYRIDE_BACKEND_CLIENT_SECRET and gives the service account the realm-management roles
# it needs. Run on every start, so a new secret in .env is applied.
configure_backend_client() {
    local secret=${JOYRIDE_BACKEND_CLIENT_SECRET:-}
    if [ -z "${secret}" ]; then
        echo "JOYRIDE_BACKEND_CLIENT_SECRET not set: the backend cannot manage accounts (admin features answer 502)."
        return 0
    fi

    local client_id
    client_id=$(kcadm get clients -r joyride -q clientId=joyride-backend --fields id --format csv --noquotes)
    # serviceAccountsEnabled is also in the realm file; set here too for realms imported before it was
    kcadm update "clients/${client_id}" -r joyride -s serviceAccountsEnabled=true -s "secret=${secret}"
    kcadm add-roles -r joyride --uusername service-account-joyride-backend --cclientid realm-management \
        --rolename manage-users --rolename view-users --rolename query-users --rolename view-realm

    echo "joyride-backend client configured to manage accounts."
}

kcadm config credentials --server "${KEYCLOAK_URL}" --realm master \
    --user "${KEYCLOAK_ADMIN_USER}" --password "${KEYCLOAK_ADMIN_PASSWORD}"

configure_backend_client

create_user "${JOYRIDE_ADMIN_EMAIL:-}" "${JOYRIDE_ADMIN_PASSWORD:-}" ADMIN Platform Admin
create_user "${JOYRIDE_OPERATOR_EMAIL:-}" "${JOYRIDE_OPERATOR_PASSWORD:-}" OPERATOR Dev Operator
