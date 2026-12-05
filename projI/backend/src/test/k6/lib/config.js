// Settings of the k6 load tests, from the environment (k6 run -e NAME=value, or the k6 service of
// projI/docker-compose.yaml). Never put credentials here: they come from projI/.env.

function required(name) {
    const value = __ENV[name];
    if (!value) {
        throw new Error(`${name} is not set: see docs/TESTING.md, "Load tests".`);
    }
    return value;
}

function trimSlash(url) {
    return url.replace(/\/+$/, '');
}

export const config = {
    // The backend's API (inside Docker: http://backend:8080) and Keycloak (inside Docker: http://keycloak:8080/auth)
    apiUrl: trimSlash(__ENV.JOYRIDE_API_URL || 'http://localhost:8080'),
    keycloakUrl: trimSlash(__ENV.JOYRIDE_KEYCLOAK_URL || 'http://localhost/auth'),
    realm: 'joyride',
    // Created by the tests in the joyride realm: lets the k6 users log in with a password (see lib/keycloak.js)
    loadTestClientId: 'joyride-loadtest',
    keycloakAdminUser: () => required('KEYCLOAK_ADMIN_USER'),
    keycloakAdminPassword: () => required('KEYCLOAK_ADMIN_PASSWORD'),
    // The JoyRide platform admin, who gives the k6 operators their company (SLO8 only)
    joyrideAdminEmail: () => required('JOYRIDE_ADMIN_EMAIL'),
    joyrideAdminPassword: () => required('JOYRIDE_ADMIN_PASSWORD'),
    // Password of every k6 tourist and operator (synthetic accounts k6-tourist-NNN@example.test, k6-operator-NN@...)
    userPassword: () => required('K6_USER_PASSWORD'),
};

// The load test data (db/loadtest/R__loadtest_data.sql, Spring profile "loadtest")
export const loadTestData = {
    companyId: 'f1000000-0000-4000-8000-00000000c001',
    bookingTripDays: 14,
    lastSeatsTitle: 'Load test last seats',
    lastSeatsDays: [15, 16],
};
