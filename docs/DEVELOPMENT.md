# Development

How to run and configure JoyRide locally. Tests and CI are in [TESTING.md](TESTING.md); secrets and security rules in [SECURITY.md](SECURITY.md).

How the deployed platform runs is in [Deployed platform](#deployed-platform). Everything here works today, except the last section, [Target deployment *(planned)*](#target-deployment-planned).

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
| `backend` | `http://localhost:8080` | Published only for development tools (`npm run dev`, curl) |
| `swagger-ui` | `http://localhost/swagger/` | Swagger UI, through the proxy, on the backend's `/v3/api-docs` |
| `keycloak` | `http://localhost/auth` | Through the proxy; admin console at `/auth/admin` |
| `db` (PostgreSQL) | `localhost:5432` | Also holds the `keycloak` database |
| `rabbitmq` | MQTT on `localhost:1883`; management UI at `http://localhost:15672` | Message broker of the fleet telemetry; ports set by `RABBITMQ_MQTT_PORT` and `RABBITMQ_MANAGEMENT_PORT`, published on localhost only (not reachable from the network). See [Fleet telemetry](#fleet-telemetry) |
| `simulator` | Inside Docker only | The fleet simulator; publishes to `rabbitmq` and takes the backend's lock and unlock commands from it |
| `grafana` | `http://localhost/grafana` | Through the proxy; `GRAFANA_ADMIN_USER` and `GRAFANA_ADMIN_PASSWORD` (required in `.env`, read on the first start) |
| `prometheus` | `http://localhost:9090` | Port set by `PROMETHEUS_PORT`; scrapes the backend inside Docker |
| `loki` | Inside Docker only | Stores the logs; query them in Grafana |
| `alloy` | Inside Docker only | Sends the backend's log file to Loki |
| `sonarqube` | `http://localhost:9000` | Local SonarQube, with its own database |
| `frontend` | Through the proxy | Not published on its own |
| `keycloak-init` | | Runs once on each `up` to create the first users |
| `stripe-cli` | | Only with `--profile stripe` |
| `k6` | | Only with `--profile loadtest`: runs a load test and stops ([TESTING.md](TESTING.md#load-tests)) |

### Reverse proxy

- `projI/proxy/nginx.conf` sends `/api/` and `/v3/api-docs` to the backend, `/auth/` to Keycloak, `/grafana/` to Grafana, `/swagger/` to Swagger UI and everything else to the frontend.
- The backend trusts the proxy's `X-Forwarded-*` headers (`SERVER_FORWARD_HEADERS_STRATEGY=native`), and so does Keycloak (`KC_PROXY_HEADERS=xforwarded`).
- Keycloak is served under `/auth` behind the proxy (`KC_HTTP_RELATIVE_PATH=/auth`, `KC_HOSTNAME=<public URL>/auth`), locally and deployed alike. The tokens' issuer is `<public URL>/auth/realms/joyride`; the backend fetches the keys and calls the admin API at `keycloak:8080/auth` inside Docker.
- The web UI finds Keycloak on its own origin (`services/keycloak.ts`: `/auth`, or `http://localhost/auth` under `npm run dev`).
- The `joyride-frontend` client accepts `http://localhost` and `http://localhost:3000`. If you change the proxy's host or port, set `JOYRIDE_PUBLIC_URL` in `projI/.env` (for example `http://localhost:8081`): `keycloak-init` then makes it the client's only address.

## Running parts on their own

| Part | Command | Where |
|---|---|---|
| Backend | `./mvnw spring-boot:run` | `projI/backend/` |
| Backend with development data | `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` | `projI/backend/` |
| Web UI | `npm run dev` (port 3000) | `projI/frontend/` |

The API documentation is at `http://localhost/swagger/` (the `swagger-ui` container of Docker Compose; OpenAPI at `/v3/api-docs`). Swagger UI is not part of the backend, so its JavaScript never ships with the production image. With `./mvnw spring-boot:run`, only `http://localhost:8080/v3/api-docs` is there.

## Configuration

- Backend settings go in `application.properties`, with one file per Spring profile (`application-dev.properties`, `application-demo.properties`, `application-loadtest.properties` and `application-prod.properties`).
- Never hardcode URLs, ports or credentials. Pass environment-specific values as properties or environment variables.
- Pin container image versions, never `latest`, so that builds are reproducible.

### Variables of `projI/.env`

`projI/.env.example` explains each one.

| Group | Variable | What it is | Empty means |
|---|---|---|---|
| App | `JOYRIDE_PROXY_PORT` | Port of the reverse proxy, the browser's entry point | `80` |
| | `JOYRIDE_PUBLIC_URL` | The app's address as the browser sees it. Set it when the proxy's port or host changes (e.g. `http://localhost:8081`): Keycloak, the tokens' issuer and the web UI's client use it | `http://localhost` |
| | `SPRING_PROFILES_ACTIVE` | `dev` loads the development data; never `dev` in CI or production | No data |
| Database | `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | The application's database | `joyride` for all three |
| Keycloak | `KEYCLOAK_DB_USER`, `KEYCLOAK_DB_PASSWORD` | Keycloak's own database on the same server. Only read on the first start of `db` | `keycloak` / `keycloak` |
| | `KEYCLOAK_ADMIN_USER`, `KEYCLOAK_ADMIN_PASSWORD` | Keycloak's admin console (`/auth/admin`). Only read on Keycloak's first start; `keycloak-init` logs in with them | `admin` / `admin` |
| | `JOYRIDE_BACKEND_CLIENT_SECRET` | Secret of the `joyride-backend` client, for the admin pages. A long random value (e.g. `openssl rand -hex 32`); `keycloak-init` sets it in Keycloak | Admin pages answer 502 |
| JoyRide accounts | `JOYRIDE_ADMIN_EMAIL`, `JOYRIDE_ADMIN_PASSWORD` | The first platform admin, created by `keycloak-init` | No admin |
| | `JOYRIDE_OPERATOR_EMAIL`, `JOYRIDE_OPERATOR_PASSWORD` | Optional development operator, with no company until an admin sets one | None |
| | `JOYRIDE_TOURIST_EMAIL`, `JOYRIDE_TOURIST_PASSWORD` | Optional development tourist (an adult); tourists can also sign up | None |
| Fleet telemetry | `RABBITMQ_USER`, `RABBITMQ_PASSWORD` | The broker's user, shared by the simulator and the backend. Only read on RabbitMQ's first start ([Fleet telemetry](#fleet-telemetry)) | Required: set both |
| | `RABBITMQ_MQTT_PORT`, `RABBITMQ_MANAGEMENT_PORT` | Ports of MQTT and of RabbitMQ's management UI | `1883` / `15672` |
| | `JOYRIDE_TELEMETRY_ENABLED` | `false` runs the backend without telemetry | `true` |
| Payments | `JOYRIDE_PAYMENTS_GATEWAY` | `fake` (no Stripe) or `stripe` (test mode) ([Payments](#payments)) | `fake` |
| | `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_PUBLIC_KEY` | Stripe test-mode keys (`sk_test_...`, `whsec_...`, `pk_test_...`); live keys are refused | No card payments |
| Receipt emails | `JOYRIDE_EMAIL_GATEWAY` | `fake` (nothing is sent) or `emailjs` ([Receipt emails](#receipt-emails)) | `fake` |
| | `EMAILJS_SERVICE_ID`, `EMAILJS_TEMPLATE_ID`, `EMAILJS_PUBLIC_KEY`, `EMAILJS_PRIVATE_KEY` | The EmailJS account's ids and keys | No emails |
| Monitoring | `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD` | Grafana's admin (`/grafana`). Only read on Grafana's first start | Required: set both |
| | `PROMETHEUS_PORT` | Port of Prometheus' UI | Required: `9090` |
| SonarQube and scans | `SONAR_JDBC_URL`, `SONAR_JDBC_USERNAME`, `SONAR_JDBC_PASSWORD` | Local SonarQube's database | `sonar` |
| | `SONAR_HOST_URL`, `SONAR_TOKEN`, `NVD_API_KEY` | SonarQube server and token; NVD key for Dependency-Check | No analysis |
| Web UI | `VITE_API_URL` | The API for `npm run dev` (the Docker image calls `/api` on its own origin) | `http://localhost:8080` |
| | `VITE_KEYCLOAK_URL`, `VITE_KEYCLOAK_REALM`, `VITE_KEYCLOAK_CLIENT_ID` | Keycloak for the login | `/auth` on the app's origin, `joyride`, `joyride-frontend` |
| | `VITE_GEOCODING_URL` | Nominatim, which suggests a hub's address. The Docker image allows it through `JOYRIDE_GEOCODING_URL`; keep them equal | `https://nominatim.openstreetmap.org` |
| | `VITE_CONTACT_EMAIL` | Where the contact page sends companies that want to join | `contact@joyride.com` (an example) |

## Keycloak

- Realm `joyride`, defined in `projI/keycloak/joyride-realm.json`. It is imported only when the realm does not exist. Never put users or passwords in it.
- Keycloak keeps its data in its own `keycloak` database, created on the first start of `db` by `projI/db/init`.
- To import a changed realm file, drop that database (`DROP DATABASE keycloak`, then run `projI/db/init/01-keycloak-database.sh` again), or run `docker compose down -v`, **which also deletes the application data**.
- `keycloak-init` (`projI/keycloak/create-users.sh`) sets the backend client's secret and roles, and creates the first platform admin. It skips users that already exist.
- It can also create a development operator from `JOYRIDE_OPERATOR_EMAIL` and `JOYRIDE_OPERATOR_PASSWORD` (leave them empty for none). It has no company until an admin sets one.
- It can also create a development tourist (an adult) from `JOYRIDE_TOURIST_EMAIL` and `JOYRIDE_TOURIST_PASSWORD` (leave them empty for none).
- The backend reaches the admin API at `joyride.keycloak.admin.base-url` (`http://keycloak:8080/auth` in Docker Compose, `JOYRIDE_KEYCLOAK_ADMIN_BASEURL`; `JOYRIDE_KEYCLOAK_INTERNAL_URL` in the `prod` profile).
- The admin registers companies and manages accounts at `/admin/companies` and `/admin/accounts`.
- Without `JOYRIDE_BACKEND_CLIENT_SECRET`, the admin endpoints answer 502.
- The tourist sign-up page requires a birth date. The realm's "verify profile" action is disabled, so operators and admins are never asked for one.

### Login theme

`projI/keycloak-theme` (Keycloakify, React, Tailwind) restyles Keycloak's default pages; only the look changes. After a change, run `docker compose build keycloak`. To preview a page without Keycloak, run `npm run dev` there and open `http://localhost:5173/?page=register.ftl` (`login.ftl` by default).

## Payments

- `JOYRIDE_PAYMENTS_GATEWAY` is `fake` (default: no request leaves the backend) or `stripe`. Any other value is refused.
- With `stripe` (test mode only), set the test keys, get the webhook secret with `docker compose run --rm stripe-cli listen --print-secret`, and start the forwarder with `docker compose --profile stripe up -d`.

## Receipt emails

`JOYRIDE_EMAIL_GATEWAY` is `fake` (default: nothing is sent) or `emailjs`; any other value is refused. The backend also needs `JOYRIDE_BACKEND_CLIENT_SECRET`, to read the tourist's address from Keycloak.

To set up EmailJS (a person does this; the keys go only in `projI/.env`, or `projI/deploy/.env` on the VM):

1. In the EmailJS dashboard, add an email service connected to the JoyRide sender mailbox, and note its service id.
2. Create a template, and note its template id:
    - **To Email:** `{{to_email}}`
    - **Subject:** for example `JoyRide: your payment receipt`
    - **Content:** the variables `{{to_name}}`, `{{payment_id}}`, `{{payment_date}}`, `{{payment_method}}`, `{{total_paid}}` and `{{reservations}}`. `reservations` is plain text over several lines: put it in `<div style="white-space: pre-line">{{reservations}}</div>`.
    - Always use two braces. Three (`{{{...}}}`) do not escape HTML, and names and trip titles are typed by people.
3. In the account's security settings, allow API requests from non-browser applications, and use the private key.
4. Set `EMAILJS_SERVICE_ID`, `EMAILJS_TEMPLATE_ID`, `EMAILJS_PUBLIC_KEY`, `EMAILJS_PRIVATE_KEY` and `JOYRIDE_EMAIL_GATEWAY=emailjs`, then recreate the backend (`docker compose up -d --build backend`).

With `emailjs`, real emails are sent to the account's address: use only addresses of your own with development data. A failure is logged as "The receipt of payment ... was not sent".

## Fleet telemetry

The fleet simulator is the image the course's Group 11 publishes (`ghcr.io/o-reis/tqs-telemetry-simulator`, [documentation](https://github.com/o-reis/tqs-telemetry-simulator), message contract 1.0.0). JoyRide does not change it. Only its scenario, `projI/simulator/scenario.yml`, and its start script, `projI/simulator/run.sh`, adapt it to JoyRide. How the backend uses the messages is in [FEATURES.md](FEATURES.md#fleet-telemetry-scrum-264).

- `docker compose up -d` also starts `rabbitmq` (RabbitMQ with the MQTT plugin, configured by `projI/rabbitmq/`) and `simulator`. The simulator and the backend log in to the broker as `RABBITMQ_USER` with `RABBITMQ_PASSWORD` (both required in `.env`). RabbitMQ creates that user on its first start only. To change the user later, run `docker compose down` and remove the `rabbitmq-data` volume.
- The scenario's vehicle ids are the vehicle codes of the development and demonstration data. The backend ignores the readings of codes it does not have, so with no data nothing changes. Its `fleetId` (`joyride`) must equal the backend's `joyride.telemetry.fleet-id` (`JOYRIDE_TELEMETRY_FLEETID`).
- A vehicle added on the platform gets telemetry by itself, within about a minute (SCRUM-429). The simulator reads its scenario only at start-up, so the backend checks every 30 s for vehicles the scenario lacks. Once no vehicle is on a trip or unlocked, it writes a new scenario to the `simulator-scenario` volume: the committed one, with every vehicle at its last energy level, hub and fault. `run.sh` restarts the simulator on it, and its log says so (`docker compose logs simulator`). A vehicle never seen starts at 100 % at its hub. A vehicle needs a code of letters, digits, `-` or `_`, and a position or a hub with one.
- Editing `scenario.yml` takes effect at once: `run.sh` runs the newer of the two files, and the backend writes a new one if a vehicle is then missing. A generated scenario the simulator refuses is logged by `run.sh` and set aside; the committed one runs until the backend writes another.
- Every 10 s each vehicle reports its level, position and lock state. A vehicle only moves on a JoyRide trip: when the operator starts the trip, the backend unlocks it and the simulator rides it to another hub (15 km/h, 1 % of battery a minute), where it waits until the trip ends and the backend locks it. The scripted faults appear 1 to 3 minutes after the simulator starts: `RT-TUK-01` (flat tyre, cleared after 5 minutes), `DK-KRT-01` (brake wear, stays) and `CN-TUK-01` (battery overheat, critical, cleared after 2 minutes). The operator sees them on the Vehicles page.
- To watch the messages, use any MQTT client on `localhost:1883` with that user, subscribed to `fleet/joyride/#`. You can also use the management UI.
- `JOYRIDE_TELEMETRY_ENABLED=false` runs the backend without it. `./mvnw spring-boot:run` leaves it off (`joyride.telemetry.enabled=false`). To read the Compose broker from there, set it to `true` and pass `RABBITMQ_USER` and `RABBITMQ_PASSWORD`.
- The backend starts even when the broker is down, and keeps trying to connect every 5 s. The admin's system health shows the fleet simulator as down while it is unreachable, or when no valid message arrived for a minute (reconnecting to the broker does not count).

## Development data

The `dev` profile also runs `db/dev/R__dev_data.sql`: synthetic companies, hubs, vehicles, drivers, trips and bookings with fixed ids.

- Enable it with `SPRING_PROFILES_ACTIVE=dev` in `projI/.env`, or with the Maven option above. Never in CI or production.
- It is applied again on every start (its `${flyway:timestamp}` placeholder changes its checksum) and keeps trip times relative to today. Keep it idempotent (`ON CONFLICT (id) DO UPDATE`).
- Never put development data in `db/migration`, which runs everywhere. `DevDataIT` checks that the data loads.
- A database used before with `loadtest` or `demo` starts too: the profile ignores only their repeatable data migrations left in the database (`spring.flyway.ignore-migration-patterns=*:future,repeatable:missing`). Their data stays, next to the development data.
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

## Demonstration data

The `demo` profile runs `db/demo/R__demo_data.sql`: synthetic companies, hubs, vehicles, drivers and trips for the 4 weeks after the first load, with no users or bookings.

- It loads only on an empty database (it skips itself when any company exists). Keep it valid against new migrations.
- `DemoDataIT` checks that it loads, fits the assignment and itinerary rules, and never loads again.
- Never use `dev` and `demo` together. The deployed platform does not use `demo`.
- Development and test data never run in CI or production.

## Load test data

The `loadtest` profile runs `db/loadtest/R__loadtest_data.sql`, the data of the k6 load tests ([TESTING.md](TESTING.md#load-tests)): the company "Load Test Tours" with one hub, 10 tourist trains of 100 seats and their drivers, 2 trains in maintenance and 1 retired.

- 280 trips for booking: each train at 10:00 and 15:00 on each of the next 14 days, with 100 free seats.
- 20 trips "Load test last seats" in 15 and 16 days, with 30 seats of which 20 are paid by bookings without a tourist, for the overbooking race (SLO5).
- For the operator dashboard (SLO8): 12 trips today (10 hourly from 08:00, `COMPLETED` once over, each with a paid booking, and 2 this evening without a driver) and 3 open tickets on the trains in maintenance (`OPEN` and overdue, `ASSIGNED`, `IN_PROGRESS`). The booking tests never see them: they search from tomorrow on.
- The company gives tourists 1 minute to pay (its rules of use, BR15), so the unpaid k6 bookings give their seats back quickly.
- Enable it with `SPRING_PROFILES_ACTIVE=loadtest` in `projI/.env`. Never in CI or in production. `LoadTestProfileConfig` refuses to start the backend when `prod`, `dev` or `demo` is active too, before Flyway writes anything.
- It ignores only the repeatable migrations of `dev` or `demo` left in the database (`spring.flyway.ignore-migration-patterns=*:future,repeatable:missing`), so a database used with them starts too. A missing versioned migration still stops the start.
- Like the development data, it is applied again on every start with fixed ids, and keeps trip times relative to today. `LoadTestDataIT` checks that it loads on PostgreSQL with these trips, seats and dashboard data, and loads again without duplicating anything.
- It has no users: the k6 scripts create theirs in Keycloak.

## Deployed platform

`projI/deploy` holds the platform on the DETI VM `deti-tqs-11.ua.pt` (University network or VPN only), at `https://deti-tqs-11.ua.pt`. Pushes to `main` deploy automatically via GHCR and a self-hosted runner (`.github/workflows/cd.yml`); manual deploys (`up -d --build`) remain supported. Follow [the deploy guide](../projI/deploy/README.md).

- `docker-compose.yml` is configured only by its `.env` (see `.env.example`; never commit `.env`), so another environment is another `.env` and Compose project. There is one environment today, project `joyride`.
- It runs the `prod` profile and starts with no data: only the platform admin. `application-prod.properties` reads every address from `JOYRIDE_PUBLIC_URL` and `JOYRIDE_KEYCLOAK_INTERNAL_URL`, and the backend does not start without them. `ProdProfileIT` checks it.
- Only the proxy publishes ports. HTTP redirects to HTTPS, which is required for the login. The certificate comes from `scripts/create-certificate.sh`.
- The `internal` network (database, Prometheus, Loki, Alloy and `keycloak-init`) has no Internet access.
- Grafana is at `<public URL>/grafana`, with `GRAFANA_ADMIN_PASSWORD` from `.env`; Prometheus and Loki are not published nor forwarded. See [OBSERVABILITY.md](OBSERVABILITY.md#prometheus-and-grafana).
- Images are published to GHCR as `ghcr.io/joyride-tqs/joyride-<service>:${IMAGE_TAG}` (`sha-<commit>` and `latest`) by `ci.yml` on pushes to `main` and deployed by `cd.yml`.

## Formatting

- `.editorconfig`: UTF-8, LF line endings, 4 spaces for Java, and 2 for XML, YAML, JSON, Markdown and web UI code.
- `.gitattributes` (`* text=auto eol=lf`) keeps LF in Git.
- CI checks the format (`lint` job, which skips the generated `mvnw` scripts).

To run the same check locally, from the repository root:

```sh
docker run --rm -v "$PWD:/check" -w /check mstruebing/editorconfig-checker:4.0.2 editorconfig-checker -exclude '(^|/)mvnw(\.cmd)?$'
```

## Branches, commits and pull requests

See [CONTRIBUTING.md](../CONTRIBUTING.md).

## Target deployment *(planned)*

The Product Specification report (version 2026-11-03, section 4) describes more than exists today. For what is already deployed, see [Deployed platform](#deployed-platform).

| Topic | Still planned |
|---|---|
| Telemetry | The fleet simulator and RabbitMQ on the deployed platform (`projI/deploy`); today they run only with the local Compose file |
| Monitoring | Alert notifications (Alertmanager or Grafana contact points) and a probe of `/actuator/health` |
| Delivery | CI pushes images to GHCR and a self-hosted runner deploys them automatically |
| Environments | A staging environment, with the verified image promoted to production |

The specification's deployment table also lists older versions than the repository uses. The repository's files are the reference for versions.
