#!/bin/bash
# Configures the joyride realm from the environment (run by the keycloak-init service on every `docker compose up`):
# - the secret and roles of the joyride-backend client's service account (JOYRIDE_BACKEND_CLIENT_SECRET), with which
#   the backend manages accounts;
# and creates the JoyRide users configured there:
# - the first platform admin (JOYRIDE_ADMIN_EMAIL, JOYRIDE_ADMIN_PASSWORD), who then registers companies and operators;
# - optionally, a development or demonstration operator (JOYRIDE_OPERATOR_EMAIL, JOYRIDE_OPERATOR_PASSWORD), without a
#   company until an admin sets it;
# - optionally, a demonstration tourist (JOYRIDE_TOURIST_EMAIL, JOYRIDE_TOURIST_PASSWORD), an adult (BR1).
# On a deployed platform (JOYRIDE_PUBLIC_URL other than http://localhost) it also points the joyride-frontend client to
# that address, so Keycloak only sends users back there.
# Emails and passwords come from projI/.env, never from the repository. A user is skipped if its email or password is
# not set, or if it already exists.
set -euo pipefail

kcadm() {
    /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config
}

# create_user <email> <password> <realm role> <first name> <last name> [birth date]
# Admins and operators lose the default roles (TOURIST); a tourist keeps them and gets a birth date.
create_user() {
    local email=$1 password=$2 role=$3 first_name=$4 last_name=$5 birth_date=${6:-}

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

    local attributes=()
    if [ -n "${birth_date}" ]; then
        attributes=(-s "attributes.birthdate=${birth_date}")
    fi
    kcadm create users -r joyride \
        -s username="${email}" -s email="${email}" \
        -s firstName="${first_name}" -s lastName="${last_name}" -s enabled=true -s emailVerified=true \
        "${attributes[@]}"
    kcadm set-password -r joyride --username "${email}" --new-password "${password}"
    if [ "${role}" = TOURIST ]; then
        # TOURIST comes with the default roles (default-roles-joyride) every new user gets
        echo "${role} user ${email} created."
        return 0
    fi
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
    # Since Keycloak 26.8.2 the admin API only takes tokens meant for it: this built-in scope says so (SCRUM-447)
    local scope_id
    scope_id=$(kcadm get client-scopes -r joyride --fields id,name --format csv --noquotes \
        | sed -n 's/,kc-admin-api$//p')
    kcadm update "clients/${client_id}/default-client-scopes/${scope_id}" -r joyride

    echo "joyride-backend client configured to manage accounts."
}

# On a deployed platform, the web UI's client accepts only the platform's address (the realm file has the local ones:
# http://localhost and npm run dev's http://localhost:3000). Run on every start, so a new address in .env is applied.
configure_frontend_client() {
    local url=${JOYRIDE_PUBLIC_URL:-}
    url=${url%/}
    if [ -z "${url}" ] || [ "${url}" = "http://localhost" ]; then
        echo "joyride-frontend client keeps the local addresses of the realm file."
        return 0
    fi

    local client_id
    client_id=$(kcadm get clients -r joyride -q clientId=joyride-frontend --fields id --format csv --noquotes)
    kcadm update "clients/${client_id}" -r joyride -s "rootUrl=${url}" \
        -s "redirectUris=[\"${url}/*\"]" -s "webOrigins=[\"${url}\"]" \
        -s "attributes.\"post.logout.redirect.uris\"=${url}/*"

    echo "joyride-frontend client configured for ${url}."
}

kcadm config credentials --server "${KEYCLOAK_URL}" --realm master \
    --user "${KEYCLOAK_ADMIN_USER}" --password "${KEYCLOAK_ADMIN_PASSWORD}"

configure_backend_client
configure_frontend_client

create_user "${JOYRIDE_ADMIN_EMAIL:-}" "${JOYRIDE_ADMIN_PASSWORD:-}" ADMIN Platform Admin
create_user "${JOYRIDE_OPERATOR_EMAIL:-}" "${JOYRIDE_OPERATOR_PASSWORD:-}" OPERATOR Demo Operator
create_user "${JOYRIDE_TOURIST_EMAIL:-}" "${JOYRIDE_TOURIST_PASSWORD:-}" TOURIST Demo Tourist 1990-01-01
