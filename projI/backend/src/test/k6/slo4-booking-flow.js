// SLO4, the booking flow is reliable under load: under 1% of HTTP 5xx errors in the search -> book -> pay flow, with
// 50 virtual users for 5 minutes.
//
// Each of 50 tourists searches the trips of "Load Test Tours" on a random day, books 1 seat on one it does not hold
// yet, and starts paying it by card. With the fake payment gateway the payment waits for a webhook that k6 does not
// send, so the booking stays unpaid and the company's 1 minute to pay (BR15) gives the seat back. The confirmation by
// the webhook is SLO6, checked by integration tests. How to run it is in docs/TESTING.md ("Load tests").

import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { loadTestData } from './lib/config.js';
import { book, lisbonDate, payBooking, searchTrips, setUpTourists } from './lib/joyride.js';

const TOURISTS = 50;
// A tourist holds an unpaid booking on a trip for 1 minute, and cannot book that trip again meanwhile
const HOLD_MS = 70 * 1000;

export const options = {
    setupTimeout: '3m',
    scenarios: {
        flow: {
            executor: 'constant-vus',
            vus: TOURISTS,
            duration: '5m',
        },
    },
    thresholds: {
        // SLO4: only 5xx and network errors count as failed (lib/joyride.js); only the flow's requests, not setup()'s
        'http_req_failed{scenario:flow}': ['rate<0.01'],
        // Each step must succeed, so the flow really runs (a run where everything is refused would have no 5xx)
        'checks{check:search answered}': ['rate>0.99'],
        'checks{check:booking accepted}': ['rate>0.99'],
        'checks{check:payment started}': ['rate>0.99'],
    },
};

export function setup() {
    return { tokens: setUpTourists(TOURISTS) };
}

// Per virtual user: the trips this tourist booked, and when
const booked = new Map();

function bookable(trip, now) {
    return !trip.full && !trip.title.startsWith(loadTestData.lastSeatsTitle)
        && !(booked.has(trip.id) && now - booked.get(trip.id) < HOLD_MS);
}

export default function (data) {
    const token = data.tokens[(exec.vu.idInTest - 1) % data.tokens.length];

    const date = lisbonDate(1 + Math.floor(Math.random() * loadTestData.bookingTripDays));
    const search = searchTrips(token, date, loadTestData.companyId);
    if (!check(search, { 'search answered': (r) => r.status === 200 })) {
        sleep(1);
        return;
    }
    const now = Date.now();
    const trips = search.json().filter((trip) => bookable(trip, now));
    sleep(0.5);
    if (trips.length === 0) {
        return;
    }

    const trip = trips[Math.floor(Math.random() * trips.length)];
    const booking = book(token, trip.id, 1);
    booked.set(trip.id, now);
    if (!check(booking, { 'booking accepted': (r) => r.status === 201 })) {
        sleep(1);
        return;
    }
    sleep(0.5);

    const payment = payBooking(token, booking.json('id'));
    check(payment, { 'payment started': (r) => r.status === 201 });
    sleep(1);
}
