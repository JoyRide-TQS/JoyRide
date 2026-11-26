# Observability

How to know whether JoyRide works while it runs. Items marked *(planned)* do not exist yet.

**On this page:** [What exists today](#what-exists-today) · [SLOs](#service-level-objectives) · [Logs](#logs) · [Metrics, traces and probes](#metrics-traces-and-probes-planned) · [Monitoring and alerts](#monitoring-and-alerts-planned)

## What exists today

| What | Description |
|---|---|
| `/actuator/health` (public) | Only says `UP` or `DOWN`, with no components or details |
| System health page (`/admin/health`) | Admins see each component's status, response time and outages |
| Outage notifications | Every admin is notified in the app when a component goes down |

There are no custom metrics, traces, Prometheus or Grafana.

### System health

- Components: backend, database, Keycloak and payment gateway. The simulator joins when it exists.
- Statuses: `UP`, `DEGRADED` (slower than 2 s; exactly 2 s is up), `UNKNOWN` (could not be checked) and `DOWN` (failed, or no answer within 5 s). The overall status is the worst one.
- Checks run every 30 s. The times are the `joyride.health.*` settings in `application.properties`.
- A component that goes down gets one open outage, which ends when it answers again. Admins who have opened JoyRide at least once are notified.
- The check history covers 7 days, is kept in memory and is lost on restart.
- The API (`GET /api/v1/system-health`, with `/history` and `/outages`) is for the `ADMIN` role.
- The failure reason is a fixed text, an HTTP status or an SQL state, never an exception message.

Implementation details are in the previous version of `AGENTS.md` (`git show a11f688:AGENTS.md`, "System health"). The components and the scheduled job are in [ARCHITECTURE.md](../ARCHITECTURE.md).

## Service level objectives

Targets from the Product Specification report (version 2026-11-03, section 4.2). The k6 tests and monitoring are *(planned)*, so the performance and availability targets are not verified yet.

| ID | Objective | Target | Verified by |
|---|---|---|---|
| SLO1 | Fast booking | p95 of `POST /bookings` under 500 ms with 50 concurrent users | k6 |
| SLO2 | Prompt telemetry | Under 5 s from reading to vehicle state at 10 readings/s | k6 or simulator run |
| SLO3 | Responsive trip search | p95 of `GET /trips?date=…&company=…` under 300 ms with 100 concurrent users | k6 |
| SLO4 | Reliable booking flow | Under 1% of 5xx errors in search, book and pay with 50 virtual users for 5 minutes | k6 (`http_req_failed`) |
| SLO5 | No overbooking | No booking above capacity when 100 users book the last 10 seats at once | k6 plus database check, or integration test |
| SLO6 | Timely payment confirmation | Paid within 3 s of the Stripe webhook in 95% of cases (the code's paid state is `CONFIRMED`) | Integration test with Stripe CLI or a mocked webhook |
| SLO7 | Available platform | At least 99% weekly uptime of `/actuator/health` | Prometheus and Grafana alert |
| SLO8 | Quick operator dashboard | p95 under 800 ms with 20 concurrent operators | k6 |
| SLO9 | Unauthorized access rejected | 100% of requests without a valid token or with the wrong role get 401 or 403, with no other company's data | Integration and security tests |
| SLO10 | Code quality kept | At least 80% coverage on new code and no blocker or critical issues | SonarQube quality gate |
| SLO11 | Safe dependencies | No high or critical CVEs in dependencies and images | The specification says Dependabot and Trivy. CI uses OWASP Dependency-Check and Trivy; there is no Dependabot configuration |

## Logs

What must never be logged or exposed is a security rule: see [SECURITY.md](SECURITY.md#logs-and-diagnostics).

- Log an error once, with its context. Do not log it and then rethrow it to be logged again.
- Give each level a meaning: `ERROR` means someone must act.
- Write one event per line, with the ids that link it to what happened (for example booking or vehicle).
- Count things with metrics, not with logs.
- Structured logs (JSON) are *(planned)*.

## Metrics, traces and probes *(planned)*

Custom metrics and traces do not exist yet. When they are added:

- **Telemetry is behaviour: test it.** Check that the expected counter, timer or observation is recorded with its tags (for example with `SimpleMeterRegistry` and `TestObservationRegistry`), so that a refactoring cannot silently break a dashboard or alert.
- Metric names and tags are a contract with dashboards and alerts: change them together.
- Metric tags take only a few possible values. Ids of users, bookings or requests go in logs and spans, never in metric tags.
- Judge latency by percentiles, not averages, and do not average percentiles across instances.
- Define each SLO as a ratio of good events over a time window, and agree it with the Product Owner. k6 thresholds encode the SLOs.
- Liveness checks never depend on other services; readiness says whether the application can serve traffic.

## Monitoring and alerts *(planned)*

From the TQS observability lecture (TP10) and the Product Specification.

- Start from the questions and the SLOs, then choose the signals and tools.
- A first dashboard shows, for the API, the request rate, errors and duration; for critical resources, use, saturation and errors; and a few business numbers, such as bookings.
- Alert on the SLOs. SLO7 asks for a Prometheus and Grafana alert.
- The specification plans Prometheus scraping the backend and Grafana dashboards: see [DEVELOPMENT.md](DEVELOPMENT.md#target-deployment-planned).
- The lecture also presents sending metrics, traces and logs over OpenTelemetry (OTLP) to a single Grafana stack. **The team has not recorded a choice** between the two approaches here.
