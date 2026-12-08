// Calls to the JoyRide API shared by the k6 tests, and the setup that gives them logged-in users.

import http from 'k6/http';
import { config, loadTestData } from './config.js';
import { ensureLoadTestClient, ensureUser, keycloakAdmin, login } from './keycloak.js';

// The k6 metrics count only 5xx and network errors as failed (http_req_failed): a 4xx is an answer of the API, such
// as a booking refused by a business rule (422). SLO4 is about 5xx.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 499 }));

export function authHeaders(token) {
    return { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` };
}

function api(path) {
    return `${config.apiUrl}/api/v1${path}`;
}

function touristEmail(n) {
    return `k6-tourist-${String(n).padStart(3, '0')}@example.test`;
}

function operatorEmail(n) {
    return `k6-operator-${String(n).padStart(2, '0')}@example.test`;
}

function range(count) {
    return Array.from({ length: count }, (_, i) => i + 1);
}

/** Creates the JoyRide account of each token's user (as the web UI does after login) and returns the answers. */
function registerInJoyRide(tokens) {
    return http.batch(tokens.map((token) => ({
        method: 'GET',
        url: api('/users/me'),
        params: { headers: authHeaders(token), tags: { name: 'setup' } },
    }))).map((response) => {
        if (response.status !== 200) {
            throw new Error(`GET /api/v1/users/me: HTTP ${response.status} ${response.body}`);
        }
        return response.json();
    });
}

/** Logs in `count` k6 tourists (creating them the first time) and returns their access tokens. */
export function setUpTourists(count) {
    const admin = keycloakAdmin();
    ensureLoadTestClient(admin);
    const accounts = range(count).map((n) => {
        const email = touristEmail(n);
        ensureUser(admin, email, 'TOURIST');
        return { email, password: config.userPassword() };
    });
    const tokens = login(accounts);
    registerInJoyRide(tokens);
    return tokens;
}

/**
 * Logs in `count` k6 operators of "Load Test Tours" (creating them the first time) and returns their access tokens.
 * The JoyRide platform admin gives the company to those that have none yet, as an admin does in the web UI.
 */
export function setUpOperators(count) {
    const admin = keycloakAdmin();
    ensureLoadTestClient(admin);
    const ids = [];
    const accounts = range(count).map((n) => {
        const email = operatorEmail(n);
        ids.push(ensureUser(admin, email, 'OPERATOR'));
        return { email, password: config.userPassword() };
    });
    const tokens = login(accounts);
    const withoutCompany = registerInJoyRide(tokens)
        .map((me, i) => (me.companyId === loadTestData.companyId ? null : ids[i]))
        .filter((id) => id !== null);
    if (withoutCompany.length > 0) {
        const [adminToken] = login([{ email: config.joyrideAdminEmail(), password: config.joyrideAdminPassword() }]);
        registerInJoyRide([adminToken]);
        withoutCompany.forEach((id) => {
            const response = http.put(api(`/accounts/${id}/roles`),
                JSON.stringify({ roles: ['OPERATOR'], companyId: loadTestData.companyId }),
                { headers: authHeaders(adminToken), tags: { name: 'setup' } });
            if (response.status !== 200) {
                throw new Error(`Give operator ${id} its company: HTTP ${response.status} ${response.body}`);
            }
        });
    }
    return tokens;
}

/** The trip search, as the web UI calls it: a day (in Lisbon time) and a company. */
export function searchTrips(token, date, companyId) {
    return http.get(api(`/trips?date=${date}&companyId=${companyId}`),
        { headers: authHeaders(token), tags: { name: 'GET /api/v1/trips' } });
}

export function book(token, tripId, seats) {
    return http.post(api('/bookings'), JSON.stringify({ tripId, seats }),
        { headers: authHeaders(token), tags: { name: 'POST /api/v1/bookings' } });
}

export function payBooking(token, bookingId) {
    return http.post(api(`/bookings/${bookingId}/payments`), JSON.stringify({ method: 'CARD' }),
        { headers: authHeaders(token), tags: { name: 'POST /api/v1/bookings/{id}/payments' } });
}

export function getTrip(token, tripId) {
    return http.get(api(`/trips/${tripId}`), { headers: authHeaders(token), tags: { name: 'GET /api/v1/trips/{id}' } });
}

export function operatorDashboard(token) {
    return http.get(api('/company/dashboard?includeRetired=true'),
        { headers: authHeaders(token), tags: { name: 'GET /api/v1/company/dashboard' } });
}

/** The last Sunday of a month (0-based), at 01:00 UTC: when the EU changes its clocks. */
function lastSundayAt1Utc(year, month) {
    const lastDay = new Date(Date.UTC(year, month + 1, 0, 1));
    return lastDay.getTime() - lastDay.getUTCDay() * 24 * 60 * 60 * 1000;
}

/**
 * The date `days` from today in Lisbon (YYYY-MM-DD), the zone of the trip search's days: UTC in winter, UTC+1 in
 * summer. Computed by hand, as k6's JavaScript runtime has no time zones.
 */
export function lisbonDate(days) {
    const now = Date.now();
    const year = new Date(now).getUTCFullYear();
    const summer = now >= lastSundayAt1Utc(year, 2) && now < lastSundayAt1Utc(year, 9);
    const lisbon = new Date(now + (summer ? 60 * 60 * 1000 : 0) + days * 24 * 60 * 60 * 1000);
    return lisbon.toISOString().slice(0, 10);
}

/** Every trip of "Load Test Tours" on the booking days (1 to 14 days from now), for the booking tests. */
export function loadTestTrips(token) {
    const trips = [];
    for (let day = 1; day <= loadTestData.bookingTripDays; day++) {
        const response = searchTrips(token, lisbonDate(day), loadTestData.companyId);
        if (response.status !== 200) {
            throw new Error(`Trip search: HTTP ${response.status} ${response.body}`);
        }
        response.json()
            .filter((trip) => !trip.title.startsWith(loadTestData.lastSeatsTitle))
            .forEach((trip) => trips.push(trip.id));
    }
    if (trips.length === 0) {
        throw new Error('No trips of "Load Test Tours": start the backend with SPRING_PROFILES_ACTIVE=loadtest.');
    }
    return trips;
}
