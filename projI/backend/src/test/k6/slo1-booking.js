// SLO1, booking is fast under normal load: p95 latency of POST /bookings under 500 ms with 50 concurrent users.
//
// 50 tourists each book 1 seat on the trips of "Load Test Tours", one after another, for 3 minutes (after 30 s of
// ramp-up). They never pay: the company's 1 minute to pay (BR15) gives the seats back. Run it against a backend with
// the "loadtest" profile; how to run it is in docs/TESTING.md ("Load tests").

import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { book, loadTestTrips, setUpTourists } from './lib/joyride.js';

const TOURISTS = 50;

export const options = {
    setupTimeout: '3m',
    scenarios: {
        booking: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: '30s', target: TOURISTS },
                { duration: '3m', target: TOURISTS },
            ],
            gracefulRampDown: '10s',
        },
    },
    thresholds: {
        // SLO1
        'http_req_duration{name:POST /api/v1/bookings}': ['p(95)<500'],
        // The bookings must be accepted, so that the latency measured is the real work (BR11 locks the trip)
        'checks{check:booking accepted}': ['rate>0.99'],
    },
};

export function setup() {
    const tokens = setUpTourists(TOURISTS);
    return { tokens, trips: loadTestTrips(tokens[0]) };
}

export default function (data) {
    // One tourist per virtual user; each goes through the trips in its own order, so it never books a trip it still
    // holds an unpaid booking on (one at a time per trip). 280 trips at about 1 a second take longer than the minute
    // to pay.
    const vu = exec.vu.idInTest;
    const token = data.tokens[(vu - 1) % data.tokens.length];
    const trip = data.trips[(exec.vu.iterationInScenario + vu * 7) % data.trips.length];

    const response = book(token, trip, 1);
    check(response, { 'booking accepted': (r) => r.status === 201 });

    sleep(1);
}
