// SLO5, no overbooking under concurrency: 0 bookings above the trip's capacity when 100 users book the last 10 seats
// at the same time.
//
// 100 tourists each ask for 1 seat of one trip that has exactly 10 seats left (the "Load test last seats" trips of the
// load test data), all at once. SLO5: at most 10 bookings are accepted (BR11); the others are refused (422), never
// failed (5xx). Afterwards the trip must have 0 seats left, so the race sold every seat. Each run takes a trip that
// still has 10 seats; their unpaid bookings expire a minute later (BR15). The database check is in docs/TESTING.md
// ("Load tests").

import { check } from 'k6';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';
import { loadTestData } from './lib/config.js';
import { book, getTrip, lisbonDate, searchTrips, setUpTourists } from './lib/joyride.js';

const TOURISTS = 100;
const LAST_SEATS = 10;

const accepted = new Counter('bookings_accepted');
const refused = new Counter('bookings_refused');

export const options = {
    setupTimeout: '3m',
    scenarios: {
        race: {
            executor: 'per-vu-iterations',
            vus: TOURISTS,
            iterations: 1,
            maxDuration: '1m',
        },
    },
    thresholds: {
        // SLO5: never more bookings than seats (each booking is 1 seat). That every seat was sold is checked in
        // teardown(); bookings_refused is only shown in the summary.
        bookings_accepted: [`count<=${LAST_SEATS}`],
        // No booking fails: the ones too late are refused by the rule (422). Any other answer (401, 403, 404, 400...)
        // means the race did not really run, and only 5xx count in http_req_failed (lib/joyride.js)
        http_req_failed: ['rate==0'],
        'checks{check:accepted or refused by BR11}': ['rate==1'],
    },
};

/** A "last seats" trip that still has exactly its 10 seats left. */
function lastSeatsTrip(token) {
    for (const day of loadTestData.lastSeatsDays) {
        const response = searchTrips(token, lisbonDate(day), loadTestData.companyId);
        const trip = response.status === 200 && response.json()
            .find((t) => t.title.startsWith(loadTestData.lastSeatsTitle) && t.seatsLeft === LAST_SEATS);
        if (trip) {
            return trip.id;
        }
    }
    throw new Error('No trip with exactly 10 seats left: start the backend with SPRING_PROFILES_ACTIVE=loadtest, '
        + 'or wait a minute for the bookings of the last run to expire.');
}

export function setup() {
    const tokens = setUpTourists(TOURISTS);
    return { tokens, trip: lastSeatsTrip(tokens[0]) };
}

export default function (data) {
    const token = data.tokens[exec.vu.idInTest - 1];
    const response = book(token, data.trip, 1);
    if (response.status === 201) {
        accepted.add(1);
    } else if (response.status === 422) {
        refused.add(1);
    }
    check(response, { 'accepted or refused by BR11': (r) => r.status === 201 || r.status === 422 });
}

export function teardown(data) {
    const trip = getTrip(data.tokens[0], data.trip);
    if (trip.status !== 200) {
        exec.test.fail(`GET /api/v1/trips/${data.trip} after the race: HTTP ${trip.status}, not 200.`);
        return;
    }
    const seatsLeft = trip.json('seatsLeft');
    check(trip, { 'the trip has 0 seats left': () => seatsLeft === 0 });
    if (seatsLeft !== 0) {
        exec.test.fail(`The trip ${data.trip} has ${seatsLeft} seats left after the race, not 0.`);
    }
}
