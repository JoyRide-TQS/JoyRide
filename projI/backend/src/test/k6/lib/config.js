// Settings of the k6 load tests, from the environment (k6 run -e NAME=value, or the k6 service of
// projI/docker-compose.yaml). Never put credentials here: they come from projI/.env.

function required(name) {
    const value = __ENV[name];
    if (!value) {
        throw new Error(`${name} is not set: see docs/TESTING.md, "Load tests".`);
    }
    return value;
}

// The tests create a password-login client and users in Keycloak as its administrator: only ever on the local
// Docker Compose stack, never on the deployed platform or any other.
const LOCAL_HOSTS = ['localhost', '127.0.0.1', 'backend', 'keycloak'];

/** The URL without a trailing slash; refused unless it is http on a host of the local stack. */
function localUrl(name, fallback) {
    const url = (__ENV[name] || fallback).replace(/\/+$/, '');
    const match = /^http:\/\/([^/:]+)(:\d+)?(\/.*)?$/.exec(url);
    if (!match || !LOCAL_HOSTS.includes(match[1])) {
        throw new Error(`${name}=${url} is not the local stack (http on ${LOCAL_HOSTS.join(', ')}): `
            + 'the load tests run only there.');
    }
    return url;
}

const MIN_PASSWORD_LENGTH = 12;

function userPassword() {
    const password = required('K6_USER_PASSWORD');
    if (password.length < MIN_PASSWORD_LENGTH) {
        throw new Error(`K6_USER_PASSWORD must have at least ${MIN_PASSWORD_LENGTH} characters.`);
    }
    return password;
}

export const config = {
    // The backend's API (inside Docker: http://backend:8080) and Keycloak (inside Docker: http://keycloak:8080/auth)
    apiUrl: localUrl('JOYRIDE_API_URL', 'http://localhost:8080'),
    keycloakUrl: localUrl('JOYRIDE_KEYCLOAK_URL', 'http://localhost/auth'),
    realm: 'joyride',
    // Created by the tests in the joyride realm: lets the k6 users log in with a password (see lib/keycloak.js)
    loadTestClientId: 'joyride-loadtest',
    keycloakAdminUser: () => required('KEYCLOAK_ADMIN_USER'),
    keycloakAdminPassword: () => required('KEYCLOAK_ADMIN_PASSWORD'),
    // The JoyRide platform admin, who gives the k6 operators their company (SLO8 only)
    joyrideAdminEmail: () => required('JOYRIDE_ADMIN_EMAIL'),
    joyrideAdminPassword: () => required('JOYRIDE_ADMIN_PASSWORD'),
    // Password of every k6 tourist and operator (synthetic accounts k6-tourist-NNN@example.test, k6-operator-NN@...)
    userPassword,
};

// The load test data (db/loadtest/R__loadtest_data.sql, Spring profile "loadtest")
export const loadTestData = {
    companyId: 'f1000000-0000-4000-8000-00000000c001',
    bookingTripDays: 14,
    lastSeatsTitle: 'Load test last seats',
    lastSeatsDays: [15, 16],
};
