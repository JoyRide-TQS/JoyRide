# Observability

How to know whether JoyRide works while it runs. Items marked *(planned)* do not exist yet.

**On this page:** [What exists today](#what-exists-today) · [SLOs](#service-level-objectives) · [Logs](#logs) · [Metrics](#metrics) · [Prometheus and Grafana](#prometheus-and-grafana) · [Rules for metrics and traces](#rules-for-metrics-and-traces) · [Monitoring and alerts](#monitoring-and-alerts)

## What exists today

| What | Description |
|---|---|
| `/actuator/health` (public) | Only says `UP` or `DOWN`, with no components or details |
| System health page (`/admin/health`) | Admins see each component's status, response time and outages |
| Outage notifications | Every admin is notified in the app when a component goes down |
| `/actuator/prometheus` | The backend's metrics in Prometheus' format (Micrometer): HTTP requests, JVM, database pool |
| Prometheus | Scrapes the backend every 15 s and evaluates the SLO alert rules |
| Blackbox exporter | Calls `/actuator/health` for Prometheus, every 15 s (SLO7) |
| Alertmanager | Posts the alerts that fire to Discord ([Alert notifications](#alert-notifications)) |
| Grafana | The *JoyRide overview* dashboard, at `/grafana` |

The only custom metrics are the fleet telemetry's and the payment confirmation time ([Metrics](#metrics)). There are no traces yet *(planned)*.

### System health

- Components: backend, database, Keycloak and payment gateway, plus the fleet simulator when the telemetry is on (`joyride.telemetry.enabled`). The simulator is DOWN when the backend cannot reach the message broker, or when no valid message from it arrived for over a minute.
- Statuses: `UP`, `DEGRADED` (slower than 2 s; exactly 2 s is up), `UNKNOWN` (could not be checked) and `DOWN` (failed, or no answer within 5 s). The overall status is the worst one.
- Checks run every 30 s. The times are the `joyride.health.*` settings in `application.properties`.
- A component that goes down gets one open outage, which ends when it answers again. Admins who have opened JoyRide at least once are notified.
- The check history covers 7 days, is kept in memory and is lost on restart.
- The API (`GET /api/v1/system-health`, with `/history` and `/outages`) is for the `ADMIN` role.
- The failure reason is a fixed text, an HTTP status or an SQL state, never an exception message.

Implementation details are in [FEATURES.md](FEATURES.md#system-health-scrum-46). The components and the scheduled job are in [ARCHITECTURE.md](../ARCHITECTURE.md).

## Service level objectives

Targets from the Product Specification report (version 2026-11-03, section 4.2). The k6 load tests of SLO1, SLO3, SLO4, SLO5 and SLO8 are in [TESTING.md](TESTING.md#load-tests); SLO2 is measured at 10 readings per second by `TelemetrySloIT`, through the real broker. On the running platform, SLO1, SLO3, SLO4, SLO7 and SLO8 each have a dashboard panel and an alert, and SLO2 and SLO6 an alert ([Monitoring and alerts](#monitoring-and-alerts)); the others are verified by tests or CI.

| ID | Objective | Target | Verified by |
|---|---|---|---|
| SLO1 | Fast booking | p95 of `POST /bookings` under 500 ms with 50 concurrent users | k6; watched by the alert `BookingLatencyHigh` |
| SLO2 | Prompt telemetry | Under 5 s from reading to vehicle state at 10 readings/s | `TelemetrySloIT` (10 readings/s for 20 s through RabbitMQ); watched by the alert `TelemetryDelayHigh` (p95 of `joyride_telemetry_delay_seconds`) |
| SLO3 | Responsive trip search | p95 of `GET /trips?date=…&company=…` under 300 ms with 100 concurrent users | k6; watched by the alert `TripSearchLatencyHigh` |
| SLO4 | Reliable booking flow | Under 1% of 5xx errors in search, book and pay with 50 virtual users for 5 minutes | k6 (`http_req_failed`); watched by the alert `ServerErrorRateHigh` |
| SLO5 | No overbooking | No booking above capacity when 100 users book the last 10 seats at once | k6 plus database check, or integration test |
| SLO6 | Timely payment confirmation | Paid within 3 s of the Stripe webhook in 95% of cases (the code's paid state is `CONFIRMED`) | Integration tests of the result; the time is `joyride_payment_confirmation_seconds`, watched by the alert `PaymentConfirmationSlow` |
| SLO7 | Available platform | At least 99% weekly uptime of `/actuator/health` | Prometheus alert `WeeklyUptimeBelow99`, shown in Grafana |
| SLO8 | Quick operator dashboard | p95 under 800 ms with 20 concurrent operators | k6; watched by the alert `OperatorDashboardLatencyHigh` |
| SLO9 | Unauthorized access rejected | 100% of requests without a valid token or with the wrong role get 401 or 403, with no other company's data | Integration and security tests |
| SLO10 | Code quality kept | At least 80% coverage on new code and no blocker or critical issues | SonarQube quality gate |
| SLO11 | Safe dependencies | No high or critical CVEs in dependencies and images | The specification says Dependabot and Trivy. CI uses OWASP Dependency-Check and Trivy; there is no Dependabot configuration |

## Logs

What must never be logged or exposed is a security rule: see [SECURITY.md](SECURITY.md#logs-and-diagnostics).

- Log an error once, with its context. Do not log it and then rethrow it to be logged again.
- Give each level a meaning: `ERROR` means someone must act.
- Write one event per line, with the ids that link it to what happened (for example booking or vehicle).
- Count things with metrics, not with logs.
- Under Docker Compose, locally and deployed, the backend also writes its logs as JSON (Elastic Common Schema, `LOGGING_STRUCTURED_FORMAT_FILE=ecs`) to `/app/logs/joyride.log`, on the volume `backend-logs`. The console stays plain text, and `./mvnw spring-boot:run` writes no file. The file is rotated, and the old files are limited to 100 MB.
- Grafana Alloy reads that file and sends each event to Loki, with the labels `service` (`backend`) and `level`. Keep ids out of the labels: filter them in the query, for example `{service="backend"} |= "<booking id>"`.
- Only the backend's logs are collected. Loki keeps them for 15 days.

## Metrics

The backend publishes Micrometer's metrics at `/actuator/prometheus` (`micrometer-registry-prometheus`; settings in `application.properties`):

- Only `health` and `prometheus` are exposed (`management.endpoints.web.exposure.include`).
- `/actuator/prometheus` is open without a token, so Prometheus can scrape it inside the Docker network. The deployed proxy never forwards `/actuator` (see [SECURITY.md](SECURITY.md#endpoints-open-without-a-token)).
- Every metric has the tag `application=joyride`.
- `http_server_requests_seconds` has histogram buckets (`percentiles-histogram`), so the p95 is computed in Prometheus with `histogram_quantile`, and can be aggregated across instances.
- Fleet telemetry (SCRUM-264): `joyride_telemetry_messages_total` (tags `kind`: `reading`, `fault_event`, `command_response`, `unknown`; `outcome`: `applied`, `stale`, `unknown_vehicle`, `ignored`, `invalid`, `failed`; a `command_response` is `applied` when it answers a command the backend sent, `ignored` otherwise, or `invalid`) and `joyride_telemetry_delay_seconds` (time from a reading's timestamp to the vehicle's state, with histogram buckets and a 5 s bucket for SLO2). It includes the clock difference between the simulator and the backend. `joyride_telemetry_command_replies_total` (SCRUM-429; tags `command`: `lock`, `unlock`; `status`: `completed`, `rejected`, `failed`) counts the simulator's replies to the backend's commands; a rejected or failed one is also logged as a warning with the vehicle, the command and the reason.
- Payments (SCRUM-473): `joyride_payment_confirmation_seconds` times a successful payment from the arrival of its Stripe webhook to its confirmation, committed, with histogram buckets and a 3 s bucket for SLO6 (`StripeWebhookController`). A failed payment is not timed.
- The ones the dashboard uses: `http_server_requests_seconds_*` (tags `method`, `uri`, `status`, `outcome`), `jvm_memory_*`, `process_cpu_usage`, `system_cpu_usage`, `system_cpu_count`, `system_load_average_1m`, `hikaricp_connections_*` and the blackbox exporter's `probe_success`.

## Prometheus and Grafana

The configuration is in `projI/monitoring/` and is the same locally and deployed:

| File | What it holds |
|---|---|
| `prometheus/prometheus.yml` | Scrape job `joyride-backend`: `backend:8080/actuator/prometheus` every 15 s; `joyride-health`: `/actuator/health`, through the blackbox exporter |
| `prometheus/rules/slo.yml` | Alert rules (see [Monitoring and alerts](#monitoring-and-alerts)) |
| `prometheus/rules/watchdog.yml` | The alert that always fires, for the [heartbeat](#heartbeat) |
| `alertmanager/start.sh` | Writes Alertmanager's configuration from `.env` and starts it ([Alert notifications](#alert-notifications)) |
| `grafana/provisioning/datasources/prometheus.yml` | The Prometheus data source, uid `prometheus` (the dashboards refer to it) |
| `grafana/provisioning/datasources/loki.yml` | The Loki data source, uid `loki` |
| `loki/loki.yml` | Loki: one instance on its own volume, 15 days of retention |
| `alloy/config.alloy` | Reads the backend's log file and sends it to Loki (see [Logs](#logs)) |
| `grafana/provisioning/dashboards/dashboards.yml` | Loads every `*.json` in `grafana/dashboards/` into the folder *JoyRide* |
| `grafana/dashboards/joyride-overview.json` | The *JoyRide overview* dashboard |

- Dashboards are kept in Git. The UI cannot save them (`allowUiUpdates: false`): change the JSON (for example, export it from Grafana after editing a copy) in a pull request.
- Locally, Grafana is at `http://localhost/grafana` (through the proxy) and Prometheus at `http://localhost:9090`. Deployed, Grafana is at `<public URL>/grafana`, and Prometheus and Loki are only on the internal network: query them in Grafana (Explore). Loki is not published locally either. See [DEVELOPMENT.md](DEVELOPMENT.md#running-the-whole-application) and [the deploy guide](../projI/deploy/README.md).
- Prometheus keeps 15 days of data (`PROMETHEUS_RETENTION` when deployed), more than the 7 days of SLO7.

The *JoyRide overview* dashboard, from the TP10 lecture's first dashboard:

| Row | Panels |
|---|---|
| SLO status | One stat per runtime SLO, green or red against its target, over the selected time range: backend up, uptime over 7 days (SLO7, 99%), p95 of `POST /api/v1/bookings` (SLO1, 500 ms), p95 of `GET /api/v1/trips` (SLO3, 300 ms), 5xx ratio (SLO4, 1%) and p95 of `GET /api/v1/company/dashboard` (SLO8, 800 ms). "No requests" when the endpoint had no traffic |
| API | Requests per second by status; 5xx ratio; bookings created; 4xx per second by endpoint; 401 and 403 per second (a runtime view of SLO9); p95 of the 10 slowest endpoints; the p95 of SLO1, SLO3 and SLO8 over time, with their threshold |
| CPU and memory | CPU of the backend process and of the system; system load against the CPU cores; JVM heap; JVM non-heap memory. Not the RAM of the whole container or machine |
| Database pool | Database connections (active, waiting, max); wait for a connection (average, max, timeouts) |
| Backend logs | Log events by level; warnings and errors; all backend logs (from Loki) |

- Requests to `/actuator` are left out of the API panels.
- Requests refused by the security filters before reaching a controller are counted with their status (401) and the matched route.
- Waiting connections and a growing wait show the database pool as the bottleneck, for example when many tourists book the same trip (SLO5).

## Rules for metrics and traces

Custom metrics and traces do not exist yet. When they are added:

- **Telemetry is behaviour: test it.** Check that the expected counter, timer or observation is recorded with its tags (for example with `SimpleMeterRegistry` and `TestObservationRegistry`), so that a refactoring cannot silently break a dashboard or alert.
- Metric names and tags are a contract with dashboards and alerts: change them together.
- Metric tags take only a few possible values. Ids of users, bookings or requests go in logs and spans, never in metric tags.
- Judge latency by percentiles, not averages, and do not average percentiles across instances.
- Define each SLO as a ratio of good events over a time window, and agree it with the Product Owner. k6 thresholds encode the SLOs.
- Liveness checks never depend on other services; readiness says whether the application can serve traffic.

## Monitoring and alerts

Prometheus evaluates the rules of `projI/monitoring/prometheus/rules/slo.yml`:

| Alert | SLO | Severity | Fires when |
|---|---|---|---|
| `BackendDown` | SLO7 | critical | Prometheus could not scrape the backend for 2 minutes |
| `BackendUnhealthy` | SLO7 | critical | Prometheus can scrape the backend, but `/actuator/health` has not answered `UP` for 2 minutes |
| `HealthProbeDown` | SLO7 | warning | Prometheus could not reach the blackbox exporter for 5 minutes, so the health is not checked |
| `WeeklyUptimeBelow99` | SLO7 | critical | The share of health probes that answered `UP` over the last 7 days is under 99%, for 5 minutes |
| `BookingLatencyHigh` | SLO1 | warning | p95 of `POST /api/v1/bookings` over 5 minutes is above 500 ms, for 5 minutes |
| `TripSearchLatencyHigh` | SLO3 | warning | p95 of `GET /api/v1/trips` over 5 minutes is above 300 ms, for 5 minutes |
| `ServerErrorRateHigh` | SLO4 | critical | Over 1% of API requests answer 5xx over 5 minutes, for 5 minutes |
| `OperatorDashboardLatencyHigh` | SLO8 | warning | p95 of `GET /api/v1/company/dashboard` over 5 minutes is above 800 ms, for 5 minutes |
| `TelemetryDelayHigh` | SLO2 | warning | p95 from a vehicle's reading to its state over 5 minutes is above 5 s, for 5 minutes (needs at least 3 readings per minute); no dashboard panel yet |
| `PaymentConfirmationSlow` | SLO6 | warning | Under 95% of the payments of the last hour were confirmed within 3 s of Stripe's webhook, for 5 minutes (needs at least 10 payments in the hour); no dashboard panel yet |

- The latency and error alerts need at least 3 requests per minute on what they measure, so one slow or failed request on a quiet platform does not fire them. k6 verifies these SLOs under the load the specification names; the alerts watch the running platform.
- The rules use the same queries as the dashboard's panels: change them together.
- `WeeklyUptimeBelow99` counts every probe Prometheus kept: right after a backend restart or a short outage, with little history, it can fire until enough good probes accumulate.

- `up` says whether Prometheus could read `/actuator/prometheus`; `probe_success` says whether `/actuator/health` answered 200 (`UP`), which is what SLO7 measures. The blackbox exporter calls it every 15 s. They differ when the backend runs but cannot work, for example without its database.
- The alerts show in Grafana (Alerting, alert rules of the Prometheus data source) and in Prometheus' UI. Alertmanager posts them to Discord.

### Alert notifications

Prometheus sends the alerts that fire to Alertmanager, which posts them in a Discord channel, pings everyone who can see it, posts a reminder every 4 hours while they last and says when they are over. Grafana's contact points are not used: they only notify for rules kept in Grafana, and ours are in Prometheus.

- **Setup:** in the Discord channel's settings, open Integrations, then Webhooks, create one and put its URL in `ALERT_DISCORD_WEBHOOK_URL` of `.env`. To receive the alerts, join the channel. Empty: alerts notify no one.
- The URL is a secret: whoever has it can post in the channel. If it is exposed, delete the webhook and create another.
- After changing `.env`, run `docker compose up -d alertmanager`. After changing `prometheus.yml`, the rules or `alertmanager/start.sh`, run `docker compose restart alertmanager prometheus`, also on the VM: `up -d` and a deploy do not restart a container when only a mounted file changed.
- To test it locally, run `docker compose stop backend`: the message arrives about 3 minutes later. `docker compose start backend` sends the one that says it is over, up to 5 minutes later. If nothing arrives, see `docker compose logs alertmanager`.
- The title has the environment's address, which tells production from staging.
- Alertmanager runs on the same VM as the platform: if the whole VM is down, it sends nothing. The [heartbeat](#heartbeat) covers that.

### Heartbeat

Nothing on the VM can say that the VM is down, and services outside the University network cannot reach it to check. So the VM reports out: the `Watchdog` alert (`prometheus/rules/watchdog.yml`) always fires, and Alertmanager sends it every 4 to 5 minutes to [healthchecks.io](https://healthchecks.io), which posts to Discord when the pings stop and when they come back.

- **Setup:** create a check with a period of 5 minutes and a grace time of 5 minutes, connect its Discord integration and put its ping URL in `ALERT_HEARTBEAT_URL` of production's `.env`. Empty: no heartbeat.
- Production only: staging shares the VM, and a second sender with the same URL would hide a failure. The local stack never sends it.
- The warning comes about 10 minutes after the last ping. It means that the VM, its Internet access, Prometheus or Alertmanager is down; it cannot tell which.
- `Watchdog` always shows as firing in Grafana and Prometheus: that is normal. It is never sent to Discord.
- The ping has the alert's name, labels and summary and the containers' internal addresses, with no user data. The URL is a secret: whoever has it can fake the heartbeat.

### Sources

From the TQS observability lecture (TP10) and the Product Specification:

- Start from the questions and the SLOs, then choose the signals and tools.
- A first dashboard shows, for the API, the request rate, errors and duration; for critical resources, use, saturation and errors; and a few business numbers, such as bookings.
- Alert on the SLOs. SLO7 asks for a Prometheus and Grafana alert.
- The platform follows the specification: Prometheus scrapes (pulls) the backend's metrics, and Grafana shows them. The lecture also presents sending metrics, traces and logs over OpenTelemetry (OTLP) to a single Grafana stack; it is not used.
