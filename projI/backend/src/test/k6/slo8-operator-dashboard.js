// SLO8, the operator dashboard loads quickly: p95 latency of the dashboard API (fleet, today's trips, tickets) under
// 800 ms with 20 concurrent operators.
//
// 20 operators of "Load Test Tours" (10 vehicles, 300 trips) load GET /company/dashboard with the retired vehicles,
// as the web UI does, for 3 minutes after 30 s of ramp-up, with a pause between loads. Giving them the company needs
// the JoyRide platform admin (JOYRIDE_ADMIN_EMAIL) and the backend's Keycloak client secret
// (JOYRIDE_BACKEND_CLIENT_SECRET). How to run it is in docs/TESTING.md ("Load tests").

import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { operatorDashboard, setUpOperators } from './lib/joyride.js';

const OPERATORS = 20;

export const options = {
    setupTimeout: '3m',
    scenarios: {
        dashboard: {
            executor: 'ramping-vus',
            startVUs: 0,
            stages: [
                { duration: '30s', target: OPERATORS },
                { duration: '3m', target: OPERATORS },
            ],
            gracefulRampDown: '10s',
        },
    },
    thresholds: {
        // SLO8
        'http_req_duration{name:GET /api/v1/company/dashboard}': ['p(95)<800'],
        'checks{check:dashboard loaded}': ['rate>0.99'],
    },
};

export function setup() {
    return { tokens: setUpOperators(OPERATORS) };
}

export default function (data) {
    const token = data.tokens[(exec.vu.idInTest - 1) % data.tokens.length];

    const response = operatorDashboard(token);
    check(response, { 'dashboard loaded': (r) => r.status === 200 });

    sleep(1 + Math.random());
}
