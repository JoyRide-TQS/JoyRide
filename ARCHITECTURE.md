# JoyRide architecture

JoyRide is a light-mobility fleet-as-a-service platform: tourists search, book and pay for trips (alone or combined
into itineraries across companies), operators run their fleet (hubs, vehicles, drivers, trips, maintenance) and
administrators onboard companies and manage accounts.

This document describes how the system is put together. For the documents that hold the business rules, the
conventions and how to run and test, see [`AGENTS.md`](AGENTS.md#what-to-read); keep them consistent. Components marked
*(planned)* are in the diagram but do not exist in the code yet.

![JoyRide architecture diagram](docs/architecture-diagram.png)

## Overview

Every component runs in its own container, started together by Docker Compose: `projI/docker-compose.yaml` locally and
`projI/deploy/docker-compose.yml` on the deployed platform (see [Deployment](#deployment)).

| Component | Technology | Role | Status |
| :--- | :--- | :--- | :--- |
| Reverse proxy | nginx (`projI/proxy/nginx.conf`; `projI/deploy/nginx` with HTTPS) | The browser's single entry point: `/` to the frontend, `/api/` and `/v3/api-docs` to the backend, `/swagger/` to Swagger UI, `/auth/` to Keycloak and `/grafana/` to Grafana | In place |
| Frontend | React 19, TypeScript, Vite, TanStack Router and Query, Tailwind (`projI/frontend`) | Web UI for tourists, operators and admins, served by its own nginx with a Content Security Policy | In place |
| Backend | Spring Boot 4.1, Java 21 (`projI/backend`) | REST API (`/api/v1/...`), business rules, scheduled jobs | In place |
| Identity provider | Keycloak 26 (`projI/keycloak`, `projI/keycloak-theme`) | Sign-up, login (OIDC), users and roles; served under `/auth` behind the proxy | In place |
| Database | PostgreSQL 17 | Application data (`joyride` database, Flyway migrations) and Keycloak's own `keycloak` database | In place |
| Payment gateway | Stripe (test mode) | Card payments and refunds; reports results by webhook | In place (`fake` gateway by default) |
| Message broker | RabbitMQ 4 with the MQTT plugin (`projI/rabbitmq`) | Carries telemetry, events and command replies from the fleet simulator to the backend, and the backend's lock and unlock commands to the simulator | In place (local and deployed, internal network only) |
| Fleet simulator | JoyRide's own (`projI/simulator`, Spring Boot and Paho, SCRUM-432) | Publishes battery/energy levels, positions, lock state and fault events; carries out the backend's lock and unlock commands, riding a vehicle along its trip's route and back to its hub; simulates the vehicles the backend gives it, without restarting | In place (local and deployed) |
| Metrics | Prometheus (`projI/monitoring/prometheus`) | Scrapes the backend's `/actuator/prometheus`, stores the time series and evaluates the SLO alert rules | In place |
| Health probe | Prometheus' blackbox exporter | Calls the backend's `/actuator/health` when Prometheus asks, for SLO7 | In place |
| Alert notifications | Alertmanager (`projI/monitoring/alertmanager`) | Posts the alerts that Prometheus fires to a Discord channel, and sends a heartbeat to healthchecks.io, which warns when the VM is down | In place |
| Dashboards | Grafana (`projI/monitoring/grafana`, behind the proxy at `/grafana`) | Dashboards and SLO alerts on Prometheus data | In place |
| Logs | Grafana Alloy and Loki (`projI/monitoring/alloy`, `projI/monitoring/loki`) | Alloy reads the backend's JSON log file from a shared volume; Loki stores it for Grafana | In place |
| Code quality | SonarQube (local container, SonarCloud in CI) | Static analysis and quality gate | In place (development tooling) |

## Request flow

1. The **actor** (tourist, operator or admin) opens the platform: `https://deti-tqs-11.ua.pt` when deployed, `http://localhost` locally. nginx routes `/` to the frontend container, which serves the single-page app.
2. To log in or sign up, the frontend's **Keycloak JS adapter** redirects the browser to Keycloak's pages, also through nginx (`/auth/`, on the app's own origin), using the authorization code flow with PKCE and the public client `joyride-frontend`. The adapter only works in a secure context (HTTPS or localhost), which is why the deployed platform is served over HTTPS.
3. The frontend calls the API with the access token as a bearer token. The calls go through nginx (`/api/`) to the backend.
4. The backend is an **OAuth 2 resource server**: it validates the JWT against Keycloak's keys, fetched inside the Docker network at `keycloak:8080/auth` without going through the proxy (the diagram's "Validate JWT"). It accepts the token only if its issuer is `<public URL>/auth/realms/joyride` and its audience is `joyride-backend`, and maps the realm roles `TOURIST`, `OPERATOR` and `ADMIN` to Spring authorities. Controllers check them with `@PreAuthorize`.
5. **REST controllers** call **services**, which hold the business rules and call **repositories** (Spring Data JPA) that read and write PostgreSQL over JDBC.

## Backend

Package `ua.tqs.joyride`, layered `controller` → `service` → `repository`, with ports and adapters at the edges.

| Package | Content |
| :--- | :--- |
| `controller` | REST endpoints, grouped by role: `tourist`, `operator`, `admin`, `payment` (Stripe webhook). No business logic. |
| `dto` | Request and response bodies; JPA entities never leave the backend. |
| `service` | Business rules, grouped like the controllers (see below). Pure rules sit in `*Rules` classes with unit tests. |
| `repository` | Spring Data JPA repositories and read-model queries (`tripsearch`, dashboard rows), grouped by domain area. |
| `entity` | JPA entities, grouped by domain area (`health`, `operator`, `payment`, `tourist`). |
| `adapter` | Implementations of the ports that talk to the outside: `payment` (Stripe, fake), `email` (EmailJS, fake), `telemetry` (MQTT) and `health` (probes). |
| `identity` | `AccountDirectory` port and its Keycloak admin API adapter (`identity.keycloak`). |
| `security` | Token to user: `CurrentUserProvider` port, `KeycloakCurrentUserProvider`, role converter. |
| `config` | Spring configuration: security, CORS, clock (Lisbon time), scheduling, payments, OpenAPI. |
| `exception` | Domain exceptions and the single `GlobalExceptionHandler` (`@RestControllerAdvice`). |

### Service areas

The diagram's service boxes map to these packages:

| Diagram box | Code |
| :--- | :--- |
| Accounts | `service.admin` (`AccountAdminService`, `CompanyAdminService`), `UserService` |
| Fleet & Hubs | `service.operator`: `HubService`, `VehicleService`, `VehicleRegistrationService`, `VehicleReservations` |
| Staff | `service.operator`: `DriverService` (drivers have no account) |
| Trips | `service.operator`: `CompanyTripService`, `TripChangeService`, `TripCancellationService`, `TripAssignmentService`, `TripProgressService`, `TripTimesService`; `service.tourist.TripSearchService` |
| Booking & Itineraries | `service.tourist`: `BookingService`, `ItineraryService`, `CancellationService`, `BookingExpiryJob` |
| Payments | `service.payment`: `PaymentService`, `BookingRefunds`, `RefundSender`, `RefundRetryJob` |
| Maintenance | `service.operator`: `MaintenanceTicketService`, `MaintenanceTicketLifecycle`, `MaintenanceSla`; `service.tourist.ProblemReportService` |
| Telemetry | `service.telemetry`: `TelemetryService` (the telemetry port), `TelemetryRules` |
| Dashboards | `service.tourist.DashboardService`, `service.operator.OperatorDashboardService`, `RevenueService`, `service.health` (platform health) |

Cross-cutting: `NotificationService` (in-app notifications), `CompanyRulesService` and `RulesOfUseLookup` (each
company's rules of use), `OperatorAccess` (operator and BR3 ownership checks).

### Ports and adapters

The domain never depends on an external system directly:

| Port | Adapters | External system |
| :--- | :--- | :--- |
| `PaymentGatewayPort` (`service.payment`) | `StripePaymentAdapter`, `FakePaymentGatewayAdapter` (`adapter.payment`), chosen by `joyride.payments.gateway` | Stripe HTTP API |
| `ReceiptEmailPort` (`service.payment`) | `EmailJsReceiptAdapter`, `FakeReceiptEmailAdapter` (`adapter.email`), chosen by `joyride.email.gateway` | EmailJS REST API |
| `AccountDirectory` (`identity`) | `KeycloakAccountDirectory` | Keycloak admin REST API, as the `joyride-backend` service account |
| `CurrentUserProvider` (`security`) | `KeycloakCurrentUserProvider` | The validated access token |
| `ComponentProbe` (`service.health`) | `DatabaseProbe`, `KeycloakProbe`, `PaymentGatewayProbe`, `FleetSimulatorProbe` (`adapter.health`), `BackendProbe` | Each monitored component |
| `TelemetryPort` (`service.telemetry`), implemented by `TelemetryService` | `MqttTelemetryAdapter` (`adapter.telemetry`), on when `joyride.telemetry.enabled` is true; only `SimulatorMessages` knows the simulator's format | RabbitMQ (MQTT), fed by the fleet simulator |
| `VehicleCommandPort` (`service.telemetry`), used through `VehicleCommands` | `MqttTelemetryAdapter` (`adapter.telemetry`), the same bean; with the telemetry off there is none and commands are only logged | RabbitMQ (MQTT), read by the fleet simulator |
| `FleetSyncPort` (`service.telemetry`), used by `FleetSyncService` | `MqttTelemetryAdapter` (`adapter.telemetry`), the same bean | RabbitMQ (MQTT), read by the fleet simulator |

### Scheduled jobs

| Job | What it does | Interval |
| :--- | :--- | :--- |
| `BookingExpiryJob` | Marks unpaid bookings past their `expires_at` as `EXPIRED` | `joyride.bookings.expiry-interval` (1 min) |
| `RefundRetryJob` | Sends again the refunds the provider did not take | `joyride.refunds.retry-interval` (1 min) |
| `SystemHealthMonitor` | Probes every component, records outages, notifies admins | `joyride.health.check-interval` (30 s) |

## Frontend

React single-page app (`projI/frontend/src`) with file-based routes (`routes/`), one layout per role and pages in
`pages/tourist`, `pages/operator` and `pages/admin`. API calls are in `services/` (one module per resource, sharing
`apiClient.ts`); TanStack Query caches them.

Components are grouped by area (`components/tourist`, `components/operator`, `components/admin`); what more than one
area uses is in `components/shared` (buttons, dialogs, form parts, icons). Hooks follow the same idea:

- `hooks/` holds the general hooks (`useAuth`, `useNow`, `useToast`, `useGeocoding`) and those that fetch data several
  screens share (`useCart`, `useNotifications`, `useItineraryDraft`).
- A hook that drives the flow of one feature (a dialog, a form, a page's actions) lives next to that feature's
  components, e.g. `components/tourist/cart/useCartRemoval.ts` or `components/operator/useHubLocation.ts`.

| Area | Pages |
| :--- | :--- |
| Tourist | Trip search, trip booking, itinerary, cart, checkout (Stripe Payment Element), my bookings (dashboard), notifications |
| Operator | Dashboard, hubs (with a Leaflet map and Nominatim geocoding), vehicles, drivers, trips, maintenance tickets, rules of use, revenue, notifications |
| Admin | Companies, accounts, platform health, notifications |

The production image's nginx sends a strict Content Security Policy: only the app's own scripts, plus Stripe,
OpenStreetMap tiles, Nominatim, the API and Keycloak origins.

## External integrations

### Keycloak

- Served under `/auth` behind the proxy (`KC_HTTP_RELATIVE_PATH=/auth`, `KC_HOSTNAME=<public URL>/auth`), locally and
  deployed alike. The browser reaches it through nginx; the backend reaches it inside the Docker network.
- Realm `joyride`, imported from `projI/keycloak/joyride-realm.json` on first start.
- Clients: `joyride-frontend` (public, login) and `joyride-backend` (token audience, and confidential service account
  for the admin API).
- Keycloak is the only source of identity data (email, names, birth date) and roles. The backend's `users` table keeps
  only the link (`external_id`, the token's `sub`) and one profile per role.
- `keycloak-init` (`create-users.sh`) sets the service account's secret and roles, sets the `joyride-frontend`
  client's address from `JOYRIDE_PUBLIC_URL` on the deployed platform, and creates the first admin and the optional
  demonstration operator and tourist.
- The backend also calls Keycloak's admin REST API (through the `AccountDirectory` port) to manage accounts.

### Stripe

- `PaymentService` creates a PaymentIntent through `PaymentGatewayPort`; the browser pays with Stripe's card form.
- Stripe reports the result to `POST /api/v1/payments/webhook` (`StripeWebhookController`), verified by its
  `Stripe-Signature`. A success confirms the bookings and records each company's share (`payment_alloc`).
- Refunds go back through the same port, after the cancellation commits, with idempotency keys.
- Stripe cannot reach a local machine nor the VM (University network only), so the `stripe-cli` service (Compose
  profile `stripe`) forwards test-mode webhooks to the backend, locally and deployed.

### EmailJS

After a payment is committed, the backend sends its receipt through `ReceiptEmailPort` to EmailJS's REST API, which emails
the tourist from the mailbox connected in EmailJS (SCRUM-279). Off by default (`joyride.email.gateway=fake`).

### Telemetry

The fleet simulator (JoyRide's own, `projI/simulator`, SCRUM-432; its contract is in its README.md) publishes
telemetry (battery/energy level, position, lock state, current fault) and events (faults raised and cleared) over MQTT
to RabbitMQ, on `fleet/{fleetId}/vehicles/{vehicleId}/telemetry` and `.../events` (contract 1.2.0, QoS 1). `MqttTelemetryAdapter` subscribes, with a persistent session, and `SimulatorMessages` turns each
message into a `VehicleReading` or `VehicleFaultEvent` for the `TelemetryPort`. `TelemetryService` updates the vehicle
whose code is the `vehicleId`.

The backend also publishes commands (SCRUM-429), so the telemetry follows the trips: when a trip starts and its
transaction commits, `TripProgressService` has `VehicleCommands` send `unlock` to the vehicle, and `lock` when it ends.
They go through the `VehicleCommandPort`, which `MqttTelemetryAdapter` implements, to
`fleet/{fleetId}/vehicles/{vehicleId}/commands/{lock|unlock}`; an `unlock` carries the trip's route, which the vehicle
rides stop by stop before going back to its hub (SCRUM-432). The simulator answers on `.../responses`, which the
adapter reads, logs and counts. `TelemetryService` sends `lock` again when a vehicle on no trip in progress reports
itself unlocked at a hub. The backend gives the simulator its vehicles (SCRUM-432): `FleetSyncService` publishes them,
each with its last state and hub, through the `FleetSyncPort` (`MqttTelemetryAdapter`) on
`fleet/{fleetId}/simulator/fleet`, every 30 s, right after a vehicle is registered or edited, and when the simulator
says `hello` on `fleet/{fleetId}/simulator/hello`; the simulator adds the vehicles it does not have and removes those
no longer given (retired), without restarting. The simulator stays replaceable: only `adapter.telemetry` knows its format. Details are in
[`docs/FEATURES.md`](docs/FEATURES.md#fleet-telemetry-scrum-264).

### Observability

Prometheus scrapes the backend's `/actuator/prometheus` inside the Docker network every 15 s and evaluates the SLO
alert rules; Alertmanager posts those that fire to Discord. Grafana, behind the proxy at `/grafana`, shows the dashboards provisioned from `projI/monitoring/grafana`.
The backend writes JSON logs to a volume that Grafana Alloy reads (not through the Docker socket) and sends to Loki,
which Grafana queries. Admins also follow component health in the app (`/admin/health`, `GET /api/v1/system-health`). Details are in
[`docs/OBSERVABILITY.md`](docs/OBSERVABILITY.md).

## Data

- PostgreSQL holds two databases: `joyride` (the application) and `keycloak` (Keycloak's users, roles and sessions),
  created by `projI/db/init` on the first start.
- The application schema is versioned with Flyway (`projI/backend/src/main/resources/db/migration`, `V1` to `V24`).
- Development fixtures (`db/dev/R__dev_data.sql`) are loaded only with the `dev` profile, never in CI or production.
- The deployed platform starts with no data, only the platform admin. The curated demonstration dataset
  (`db/demo/R__demo_data.sql`, `demo` profile) is not loaded there.
- All dates follow the platform's time zone, Europe/Lisbon (`ClockConfig.PLATFORM_ZONE`).

## Ports and addresses (local)

| Address | Service |
| :--- | :--- |
| `http://localhost` (`JOYRIDE_PROXY_PORT`) | Reverse proxy: the web UI, `/api` and `/auth` |
| `http://localhost/auth` | Keycloak (login pages; admin console at `/auth/admin`) |
| `http://localhost:8080` | Backend, for development tools (OpenAPI at `/v3/api-docs`, curl, `npm run dev`) |
| `http://localhost/swagger/` | Swagger UI (its own container, through the proxy) |
| `localhost:5432` | PostgreSQL |
| `localhost:1883` (`RABBITMQ_MQTT_PORT`) | RabbitMQ's MQTT listener (fleet telemetry) |
| `http://localhost:15672` (`RABBITMQ_MANAGEMENT_PORT`) | RabbitMQ's management UI |
| `http://localhost/grafana` | Grafana (through the proxy) |
| `http://localhost:9090` (`PROMETHEUS_PORT`) | Prometheus |
| `http://localhost:9000` | SonarQube |

## Deployment

The platform is deployed on the DETI VM `deti-tqs-11.ua.pt` (University network or VPN only) with
`projI/deploy/docker-compose.yml`, one Compose project per environment (today one, `joyride`), configured only by its
`.env`. See [`projI/deploy/README.md`](projI/deploy/README.md) for the manual deploy.

- **Entry point:** only nginx publishes ports. HTTP (80) redirects to HTTPS (443), whose certificate is created on the
  VM by `scripts/create-certificate.sh`.
- **Routes:** `/` to the frontend, `/api/` and `/v3/api-docs` to the backend, `/swagger/` to Swagger UI, `/auth/` to Keycloak and `/grafana/` to Grafana. The
  backend's `/actuator`, Prometheus, Alertmanager and Loki are never forwarded.
- **Networks:** `edge` holds nginx and the services it routes to. `internal` holds the database, RabbitMQ, the fleet
  simulator, Prometheus, Loki, Alloy and keycloak-init and has no Internet access. MQTT and RabbitMQ's management UI are
  never published. Alertmanager is on both, to reach Discord and healthchecks.io.
- **Fleet telemetry:** RabbitMQ (MQTT) and the fleet simulator run on the deployed platform too (SCRUM-453); the
  simulator rides the vehicles the companies register there.
- **Backend profile:** `prod`, which reads every address from the environment (`JOYRIDE_PUBLIC_URL`,
  `JOYRIDE_KEYCLOAK_INTERNAL_URL`), never localhost. No demonstration or development data is loaded.
- **Images and continuous deployment:** `backend`, `frontend`, `keycloak` and `simulator` are built by CI on pushes to `main` and
  pushed to GHCR as `ghcr.io/joyride-tqs/joyride-<service>:sha-<commit>` (and `:latest`). `.github/workflows/cd.yml`
  then pulls and deploys them on the VM via a self-hosted runner (`joyride-vm`) and runs a health check; manual builds
  (`up -d --build`) remain supported. See [`projI/deploy/README.md`](projI/deploy/README.md#continuous-deployment).

The diagram still marks the fleet simulator and RabbitMQ as planned for the deployment; they are deployed since SCRUM-453.

## Quality and delivery

The CI pipeline (`.github/workflows/ci.yml`) lints, builds and tests the backend (unit, integration with
Testcontainers, Cucumber), checks JaCoCo coverage, runs the SonarQube quality gate, OWASP Dependency-Check and a Trivy
scan of the four images it builds, imports Cucumber results into Xray, and — on pushes to `main` after all quality and security
checks pass — publishes the container images to GHCR (`publish-images`). When CI succeeds on `main`,
`.github/workflows/cd.yml` deploys those images to the DETI VM through the `joyride-vm` self-hosted runner. See
[`docs/TESTING.md`](docs/TESTING.md) for the details, including the k6 load tests (`load-tests.yml`) and the CodeQL analysis (`codeql.yml`), and [`docs/TEST-GUIDELINES.md`](docs/TEST-GUIDELINES.md) for the
test conventions.
