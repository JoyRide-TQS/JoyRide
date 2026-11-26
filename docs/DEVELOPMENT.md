# Development

How to run and configure JoyRide locally. Tests and CI are in [TESTING.md](TESTING.md); secrets and security rules in [SECURITY.md](SECURITY.md). Items marked *(planned)* do not exist yet.

## Requirements

- JDK 21. CI pins it (`setup-java`); do not rely on whichever JDK is first on the `PATH` (check `JAVA_HOME`).
- Docker, for Docker Compose and the integration tests.
- Node.js and npm, for the web UI.
- Maven only through the wrapper (`./mvnw`), never a global installation. Run it from `projI/backend/`; there is no Maven project at the repository root.

## Running the whole application

1. Copy `projI/.env.example` to `projI/.env` and fill it in. Never commit `.env`.
2. In `projI/`, run `docker compose up -d`.

| Service | Address | Notes |
|---|---|---|
| `proxy` (nginx) | `http://localhost` | The browser's entry point; port set by `JOYRIDE_PROXY_PORT` (default 80) |
| `backend` | `http://localhost:8080` | Published only for development tools (`npm run dev`, Swagger UI, curl) |
| `keycloak` | `http://localhost:8180` | Admin console at `/admin` |
| `db` (PostgreSQL) | `localhost:5432` | Also holds the `keycloak` database |
| `sonarqube` | `http://localhost:9000` | Local SonarQube, with its own database |
| `frontend` | Through the proxy | Not published on its own |
| `keycloak-init` | | Runs once on each `up` to create the first users |
| `stripe-cli` | | Only with `--profile stripe` |

The message broker and the fleet simulator are not in Docker Compose yet *(planned)*.

### Reverse proxy

- `projI/proxy/nginx.conf` sends `/api/` to the backend and everything else to the frontend. `/grafana` will go to Grafana *(planned)*.
- The backend trusts the proxy's `X-Forwarded-*` headers (`SERVER_FORWARD_HEADERS_STRATEGY=native`).
- Keycloak is not behind the proxy: the browser opens it at `http://localhost:8180`, and the backend reaches it at `keycloak:8080` inside Docker.
- The `joyride-frontend` client accepts `http://localhost` and `http://localhost:3000`. If you change the proxy's host or port, add it to the realm too.

## Running parts on their own

| Part | Command | Where |
|---|---|---|
| Backend | `./mvnw spring-boot:run` | `projI/backend/` |
| Backend with development data | `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` | `projI/backend/` |
| Web UI | `npm run dev` (port 3000) | `projI/frontend/` |

The API documentation is at `http://localhost:8080/swagger-ui.html` (OpenAPI at `/v3/api-docs`).

## Configuration

- Backend settings go in `application.properties`, with one file per Spring profile (today `application-dev.properties`).
- Never hardcode URLs, ports or credentials. Pass environment-specific values as properties or environment variables.
- Pin container image versions, never `latest`, so that builds are reproducible.

### Variables of `projI/.env`

`projI/.env.example` explains each one.

| Group | Variables |
|---|---|
| Proxy and profile | `JOYRIDE_PROXY_PORT`, `SPRING_PROFILES_ACTIVE` |
| Database | `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` |
| Keycloak | `KEYCLOAK_DB_USER`, `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN_USER`, `KEYCLOAK_ADMIN_PASSWORD` |
| JoyRide accounts | `JOYRIDE_ADMIN_EMAIL`, `JOYRIDE_ADMIN_PASSWORD`, `JOYRIDE_OPERATOR_EMAIL`, `JOYRIDE_OPERATOR_PASSWORD`, `JOYRIDE_BACKEND_CLIENT_SECRET` |
| Payments | `JOYRIDE_PAYMENTS_GATEWAY`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_PUBLIC_KEY` |
| SonarQube and scans | `SONAR_JDBC_URL`, `SONAR_JDBC_USERNAME`, `SONAR_JDBC_PASSWORD`, `SONAR_HOST_URL`, `SONAR_TOKEN`, `NVD_API_KEY` |
| Web UI | `VITE_API_URL`, `VITE_KEYCLOAK_URL`, `VITE_KEYCLOAK_REALM`, `VITE_KEYCLOAK_CLIENT_ID`, `VITE_GEOCODING_URL`, `VITE_CONTACT_EMAIL` |

## Keycloak

- Realm `joyride`, defined in `projI/keycloak/joyride-realm.json`. It is imported only when the realm does not exist. Never put users or passwords in it.
- Keycloak keeps its data in its own `keycloak` database, created on the first start of `db` by `projI/db/init`.
- To import a changed realm file, drop that database (`DROP DATABASE keycloak`, then run `projI/db/init/01-keycloak-database.sh` again), or run `docker compose down -v`, **which also deletes the application data**.
- `keycloak-init` (`projI/keycloak/create-users.sh`) sets the backend client's secret and roles, and creates the first platform admin. It skips users that already exist.
- It can also create a development operator from `JOYRIDE_OPERATOR_EMAIL` and `JOYRIDE_OPERATOR_PASSWORD` (leave them empty for none). It has no company until an admin sets one.
- The admin registers companies and manages accounts at `/admin/companies` and `/admin/accounts`.
- Without `JOYRIDE_BACKEND_CLIENT_SECRET`, the admin endpoints answer 502.
- The tourist sign-up page requires a birth date. The realm's "verify profile" action is disabled, so operators and admins are never asked for one.

### Login theme

`projI/keycloak-theme` (Keycloakify, React, Tailwind) restyles Keycloak's default pages; only the look changes. After a change, run `docker compose build keycloak`. To preview a page without Keycloak, uncomment the mock in `src/main.tsx` and run `npm run dev` there.

## Payments

- `JOYRIDE_PAYMENTS_GATEWAY` is `fake` (default: no request leaves the backend) or `stripe`. Any other value is refused.
- With `stripe` (test mode only), set the test keys, get the webhook secret with `docker compose run --rm stripe-cli listen --print-secret`, and start the forwarder with `docker compose --profile stripe up -d`.

## Development data

The `dev` profile also runs `db/dev/R__dev_data.sql`: synthetic companies, hubs, vehicles, drivers, trips and bookings with fixed ids.

- Enable it with `SPRING_PROFILES_ACTIVE=dev` in `projI/.env`, or with the Maven option above. Never in CI or production.
- It is applied again on every start (its `${flyway:timestamp}` placeholder changes its checksum) and keeps trip times relative to today. Keep it idempotent (`ON CONFLICT (id) DO UPDATE`).
- Never put development data in `db/migration`, which runs everywhere. `DevDataIT` checks that the data loads.
- Only paid bookings have a code. The unpaid booking is kept old, so it is expired.
- Every trip that tourists should see has a driver whose licence matches its vehicle.
- The tourist dashboard's data goes to the tourist with the oldest `users.created_at`; with no tourist, that part inserts nothing. Its refunds are all `SUCCEEDED`, so `RefundRetryJob` never sends them.
- `DevDataIT` also checks that the itinerary day's trips fit `ItineraryRules`.

| To try | What the data has |
|---|---|
| Itineraries | A day, 4 days from now, with 4 trips of 3 companies that fit the itinerary rules |
| Tourist dashboard | Bookings, an itinerary, payments and refunds for the tourist who signed up first. Log in once as a tourist, then restart the backend |
| Problem reports | Two reports on that tourist's completed trip, for the operators of Ria Tours |
| Operator dashboard | Ria Tours has two hubs, a vehicle in maintenance with an overdue and an assigned ticket, and a retired vehicle. Give the development operator this company |
| Revenue | Card payments confirmed on earlier days, and one full refund |

## Target deployment *(planned)*

The Product Specification report (version 2026-11-03, section 4) describes where the setup is going. **None of this is how the local setup works today**; check `projI/docker-compose.yaml`.

| Topic | Target | Today |
|---|---|---|
| Entry point | Only nginx publishes a port; it routes `/`, `/api`, `/auth` (Keycloak) and `/grafana` | Keycloak, backend, database and SonarQube ports are also published; no `/auth` or `/grafana` |
| Networks | An `edge` network and an `internal` one that keeps the database and broker unexposed | Not set up |
| Telemetry | A fleet simulator in its own container publishes over MQTT to RabbitMQ; the backend reads it only through a replaceable adapter | No simulator or broker |
| Monitoring | Prometheus scrapes the backend every 15 s; Grafana shows dashboards and SLO alerts | Not set up |
| Delivery | On `main`, CI pushes images to GHCR tagged with the commit; a self-hosted runner deploys to staging (`http://localhost:8081`), then the verified image is promoted to production (`http://localhost`) | No delivery pipeline |
| Environments | One `.env` per environment on the deployment host and GitHub environment secrets; Spring profiles `staging` and `prod` | Local `.env` and the `dev` profile |

The specification's deployment table also lists older versions (for example, Spring Boot 3, PostgreSQL 16 and nginx 1.27) than the repository uses. The repository's files are the reference for versions.

## Formatting

`.editorconfig`: UTF-8, LF line endings, 4 spaces for Java and 2 for XML, YAML, JSON, Markdown and web UI code. `.gitattributes` (`* text=auto eol=lf`) keeps LF in Git. CI checks the format (`lint` job, which skips the generated `mvnw` scripts). To run the same check locally, from the repository root:

```sh
docker run --rm -v "$PWD:/check" -w /check mstruebing/editorconfig-checker:4.0.2 editorconfig-checker -exclude '(^|/)mvnw(\.cmd)?$'
```

## Branches, commits and pull requests

See [CONTRIBUTING.md](../CONTRIBUTING.md). In short: one branch per Jira story (`SCRUM-<n>-short-description`), created from `dev` and merged into `dev` by pull request. Never push directly to `dev` or `main`.
