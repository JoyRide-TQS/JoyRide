// SLO3, trip search is responsive: p95 latency of GET /trips?date=…&companyId=… under 300 ms with 100 concurrent
// users.
//
// 100 tourists search the trips of a random day in the next two weeks and a random company of the platform (from
// GET /trips/filter-options), for 3 minutes after 30 s of ramp-up, with a short pause between searches. How to run it
// is in docs/TESTING.md ("Load tests").

import http from 'k6/http';
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { config } from './lib/config.js';
import { authHeaders, lisbonDate, searchTrips, setUpTourists } from './lib/joyride.js';

const TOURISTS = 100;
const DAYS = 14;

export const options = {
    setupTimeout: '3m',
    scenarios: {
        search: {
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
        // SLO3
        'http_req_duration{name:GET /api/v1/trips}': ['p(95)<300'],
        'checks{check:search answered}': ['rate>0.99'],
    },
};

export function setup() {
    const tokens = setUpTourists(TOURISTS);
    const filters = http.get(`${config.apiUrl}/api/v1/trips/filter-options`,
        { headers: authHeaders(tokens[0]), tags: { name: 'setup' } });
    if (filters.status !== 200) {
        throw new Error(`GET /api/v1/trips/filter-options: HTTP ${filters.status} ${filters.body}`);
    }
    const companies = filters.json('companies').map((company) => company.id);
    if (companies.length === 0) {
        throw new Error('No companies to search: start the backend with SPRING_PROFILES_ACTIVE=loadtest.');
    }
    return { tokens, companies };
}

export default function (data) {
    const token = data.tokens[(exec.vu.idInTest - 1) % data.tokens.length];
    const date = lisbonDate(1 + Math.floor(Math.random() * DAYS));
    const company = data.companies[Math.floor(Math.random() * data.companies.length)];

    const response = searchTrips(token, date, company);
    check(response, { 'search answered': (r) => r.status === 200 });

    sleep(0.5 + Math.random());
}
