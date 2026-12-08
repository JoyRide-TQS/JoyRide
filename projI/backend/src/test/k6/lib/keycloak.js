// The k6 users and their tokens, in Keycloak.
//
// The web UI logs in with the authorization code flow (a browser and Keycloak's login page), which k6 cannot do. So,
// as Keycloak's administrator (KEYCLOAK_ADMIN_USER, local stack only), the tests add to the joyride realm:
//   - the public client joyride-loadtest, the only one allowed to log in with a password (direct access grant), with
//     the joyride-backend audience the backend demands and tokens valid for an hour, longer than any test;
//   - synthetic users with the password K6_USER_PASSWORD: tourists k6-tourist-NNN@example.test (adults, BR1) and
//     operators k6-operator-NN@example.test.
// Both are created only when missing, so the tests can run again. The deployed platform never gets them.

import http from 'k6/http';
import { config } from './config.js';

const JSON_HEADERS = { 'Content-Type': 'application/json' };

function adminUrl(path) {
    return `${config.keycloakUrl}/admin/realms/${config.realm}${path}`;
}

function expectStatus(response, statuses, what) {
    if (!statuses.includes(response.status)) {
        throw new Error(`${what}: HTTP ${response.status} ${response.body}`);
    }
    return response;
}

/** Logs in as Keycloak's administrator (master realm, admin-cli) and returns the request headers to use. */
export function keycloakAdmin() {
    const response = http.post(`${config.keycloakUrl}/realms/master/protocol/openid-connect/token`, {
        grant_type: 'password',
        client_id: 'admin-cli',
        username: config.keycloakAdminUser(),
        password: config.keycloakAdminPassword(),
    }, { tags: { name: 'keycloak admin login' } });
    expectStatus(response, [200], 'Keycloak admin login');
    return { ...JSON_HEADERS, Authorization: `Bearer ${response.json('access_token')}` };
}

/** Creates the joyride-loadtest client if it does not exist. */
export function ensureLoadTestClient(admin) {
    const found = http.get(adminUrl(`/clients?clientId=${config.loadTestClientId}`), { headers: admin });
    if (expectStatus(found, [200], 'Find the load test client').json().length > 0) {
        return;
    }
    const client = {
        clientId: config.loadTestClientId,
        name: 'k6 load tests',
        description: 'Local load tests only (projI/backend/src/test/k6): password login of the k6 users',
        publicClient: true,
        standardFlowEnabled: false,
        implicitFlowEnabled: false,
        directAccessGrantsEnabled: true,
        serviceAccountsEnabled: false,
        attributes: { 'access.token.lifespan': '3600' },
        protocolMappers: [{
            name: 'joyride-backend audience',
            protocol: 'openid-connect',
            protocolMapper: 'oidc-audience-mapper',
            config: {
                'included.client.audience': 'joyride-backend',
                'id.token.claim': 'false',
                'access.token.claim': 'true',
                'introspection.token.claim': 'true',
            },
        }],
    };
    const created = http.post(adminUrl('/clients'), JSON.stringify(client), { headers: admin });
    // 409: another test created it at the same time
    expectStatus(created, [201, 409], 'Create the load test client');
}

/** The Keycloak id of the user with this email, or null. */
function findUser(admin, email) {
    const found = http.get(adminUrl(`/users?email=${encodeURIComponent(email)}&exact=true`), { headers: admin });
    const users = expectStatus(found, [200], `Find ${email}`).json();
    return users.length > 0 ? users[0].id : null;
}

/**
 * Creates the user if it does not exist and returns its Keycloak id. A tourist keeps the realm's default roles
 * (TOURIST) and gets an adult's birth date, in the same request that creates it. An operator gets OPERATOR instead of
 * them on every run, even if it exists: a run that failed after creating it may have left it a tourist.
 */
export function ensureUser(admin, email, role) {
    const id = findUser(admin, email) || createUser(admin, email, role);
    if (role === 'OPERATOR') {
        makeOperator(admin, email, id);
    }
    return id;
}

function createUser(admin, email, role) {
    const user = {
        username: email,
        email,
        firstName: role === 'OPERATOR' ? 'Operator' : 'Tourist',
        lastName: 'Load Test',
        enabled: true,
        emailVerified: true,
        attributes: role === 'TOURIST' ? { birthdate: ['1990-01-01'] } : {},
        credentials: [{ type: 'password', value: config.userPassword(), temporary: false }],
    };
    const created = http.post(adminUrl('/users'), JSON.stringify(user), { headers: admin });
    expectStatus(created, [201], `Create ${email}`);
    return findUser(admin, email);
}

/**
 * Gives the user OPERATOR and takes the realm's default roles (TOURIST) from them. Safe to repeat: Keycloak accepts
 * adding a role the user has and removing one they do not.
 */
function makeOperator(admin, email, id) {
    const operatorRole = expectStatus(http.get(adminUrl('/roles/OPERATOR'), { headers: admin }), [200],
        'Find the OPERATOR role').json();
    const defaults = expectStatus(http.get(adminUrl(`/roles/default-roles-${config.realm}`), { headers: admin }),
        [200], 'Find the default roles').json();
    const mappings = adminUrl(`/users/${id}/role-mappings/realm`);
    expectStatus(http.post(mappings, JSON.stringify([operatorRole]), { headers: admin }), [204],
        `Give ${email} the OPERATOR role`);
    expectStatus(http.del(mappings, JSON.stringify([defaults]), { headers: admin }), [204],
        `Take the default roles from ${email}`);
}

/**
 * Logs these accounts in with the joyride-loadtest client, a few at a time, and returns their access tokens in the
 * same order.
 */
export function login(accounts) {
    const tokens = [];
    const batchSize = 10;
    for (let start = 0; start < accounts.length; start += batchSize) {
        const batch = accounts.slice(start, start + batchSize).map((account) => ({
            method: 'POST',
            url: `${config.keycloakUrl}/realms/${config.realm}/protocol/openid-connect/token`,
            body: {
                grant_type: 'password',
                client_id: config.loadTestClientId,
                username: account.email,
                password: account.password,
            },
            params: { tags: { name: 'keycloak login' } },
        }));
        http.batch(batch).forEach((response, i) => {
            expectStatus(response, [200], `Log in ${batch[i].body.username}`);
            tokens.push(response.json('access_token'));
        });
    }
    return tokens;
}
