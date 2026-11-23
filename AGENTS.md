# AGENTS.md

JoyRide is a light-mobility fleet-as-a-service platform.
Rules here must stay consistent with the QA Manual in `docs/`.

The project is at an early stage. Items marked *(planned)* do not exist yet: do not assume they are there, say so instead of inventing them, and update this file in the same pull request that creates them.

## Repository structure
```
.
├── AGENTS.md            # this file: instructions for AI agents
├── CONTRIBUTING.md      # contributor guidelines (commit convention, review)
├── README.md            # abstract, team, project bookmarks
├── .editorconfig        # shared formatting rules
├── .gitattributes       # LF line endings in Git
├── .trivyignore         # accepted Trivy false positives, with a reason
├── .github/             # PULL_REQUEST_TEMPLATE.md; workflows/ci.yml (CI pipeline)
├── docs/                # reports (QA Manual, Product Specification) and AI policy
└── projI/
    ├── backend/         # Spring Boot API (Java 21, Maven wrapper)
    │   ├── mvnw
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/          # application code
    │       ├── main/resources/     # application.properties, application-dev.properties; db/migration (Flyway), db/dev (development data)
    │       ├── e2e/java/           # end-to-end tests (*E2EIT.java, Playwright, `e2e` profile) (planned)
    │       └── test/
    │           ├── java/           # unit (*Test.java) and integration (*IT.java) tests; bdd/ holds the Cucumber runner (CucumberIT) and steps
    │           ├── resources/features/  # Gherkin scenarios (Cucumber)
    │           └── k6/             # load test scripts (planned)
    ├── keycloak/        # joyride-realm.json (realm imported by Docker Compose); create-users.sh (secret and roles of the backend's service account, first platform admin, optional development operator)
    ├── keycloak-theme/  # JoyRide look for Keycloak's login and sign-up pages (Keycloakify, React, Tailwind); its Dockerfile builds the Keycloak image
    ├── proxy/           # nginx.conf: reverse proxy, the browser's entry point (/ to the frontend, /api to the backend)
    └── frontend/        # web UI (stack to be defined)
```
- Run every Maven command from `projI/backend/`, where the wrapper lives; there is no Maven project at the repo root.
- The fleet telemetry simulator will live in `projI/simulator/`, in its own container *(planned)*.

## Tech stack and tools
- Backend: Spring Boot 4.1.x, Java 21, Maven (wrapper), Spring Data JPA, PostgreSQL, Bean Validation.
- Authentication: Keycloak (OIDC), realm `joyride`. Sign-up and login happen on Keycloak's pages (authorization code flow with PKCE, public client `joyride-frontend`); the backend is an OAuth 2 resource server (Spring Security) that validates the bearer access token, and accepts it only if its audience (`aud`) is the `joyride-backend` client, and never handles passwords, with one exception: the temporary password an admin gives a new operator or admin (SCRUM-48), passed once to Keycloak (which makes them change it at their first login) and never stored or logged (request DTOs mask it in `toString`). Roles are realm roles `TOURIST`, `OPERATOR`, `ADMIN` (in `realm_access.roles`, mapped to `ROLE_*`); everyone who signs up gets `TOURIST` (realm default role). Check roles on endpoints with `@PreAuthorize("hasRole('...')")`. Keycloak is the only source of identity data (email, names, birth date) and roles: read them from the token, never copy them into PostgreSQL. The local `User` keeps only the link to Keycloak (`external_id`, the `sub` claim) and is created on the first call to `GET /api/v1/users/me`, together with one profile per role in the token (`tourist`, `operator`, `admin` tables, which the domain's foreign keys point to; the operator's company is set later by an admin); `KeycloakIT` runs the real Keycloak (Testcontainers) with the realm file.
- API docs: springdoc-openapi (OpenAPI 3 + Swagger UI) *(planned: not in `pom.xml` yet)*.
- Unit tests: JUnit 5, Mockito, AssertJ.
- Integration tests: Spring Boot Test, Testcontainers (PostgreSQL), REST Assured.
- BDD: Cucumber 8 (`cucumber-java`, `cucumber-spring`, `cucumber-junit-platform-engine`).
- End-to-end tests: Playwright for Java, in the `e2e` Maven profile. The tests live in `projI/backend/src/e2e/java` and are named `*E2EIT.java`; there are none yet *(planned: they need the web UI)*.
- Load tests: k6 (scripts in `projI/backend/src/test/k6/`) *(planned)*.
- Coverage: JaCoCo (`jacoco-maven-plugin`); its XML report feeds SonarQube.
- Static analysis and quality gate: SonarQube (`sonar-maven-plugin`).
- Dependency scanning: OWASP Dependency-Check (`dependency-check-maven`) on every build; it fails the build on vulnerabilities with CVSS ≥ 7. Run it with `./mvnw dependency-check:check` (the CI `dependency-check` job does); it needs `NVD_API_KEY` in the environment; never commit it. Accepted false positives go in `projI/backend/dependency-check-suppressions.xml`, with a reason.
- Container image scanning: Trivy in the CI pipeline; it fails on high and critical vulnerabilities. The CI `container-scan` job builds `projI/backend/Dockerfile` and scans it. Accepted false positives go in `.trivyignore`, with a reason.
- Formatting: `.editorconfig` (4 spaces for Java, 2 for XML/YAML/JSON/Markdown, LF, UTF-8). Keep every file LF. It is enforced by `editorconfig-checker` in CI (`lint` job; it skips the generated `mvnw` scripts) and a `.gitattributes` with `* text=auto eol=lf`.

## Dev environment tips
- Use the Maven wrapper (`./mvnw`), never a globally installed Maven; JDK 21 is required. CI pins Java 21 (`setup-java`); do not rely on whichever JDK is first on the `PATH`.
- Run `docker compose up -d` inside `projI/` to start the database, Keycloak (`http://localhost:8180`, admin console at `/admin`), backend, frontend, the reverse proxy and a local SonarQube (`projI/docker-compose.yaml`); copy `projI/.env.example` to `projI/.env` first and never commit `.env`. The broker and simulator are not in it yet *(planned)*.
- The browser uses the app at `http://localhost` (`JOYRIDE_PROXY_PORT`, default 80): the `proxy` service (nginx, `projI/proxy/nginx.conf`) sends `/api/` to the backend and everything else to the frontend; `/grafana` will go to Grafana *(planned)*. The frontend is not published on its own; the backend's port 8080 stays published only for development tools (`npm run dev`, Swagger UI, curl). Keycloak is not behind the proxy: the browser opens its login pages at `http://localhost:8180`, and the backend fetches its keys at `keycloak:8080` inside the Docker network. The backend trusts the proxy's `X-Forwarded-*` headers (`SERVER_FORWARD_HEADERS_STRATEGY=native`). The realm's `joyride-frontend` client accepts `http://localhost` and `http://localhost:3000` (`npm run dev`); if you change the proxy's port or host, add it there too.
- Keycloak's login and sign-up pages use the `joyride` theme (`projI/keycloak-theme`): Keycloak's default pages with their CSS classes mapped to Tailwind, so only the look changes. After changing it, run `docker compose build keycloak`; to preview a page without Keycloak, uncomment the mock in `src/main.tsx` and run `npm run dev` there.
- Keycloak imports `projI/keycloak/joyride-realm.json` only when the realm does not exist; Keycloak keeps its data (users, roles, sessions) in its own `keycloak` database on the PostgreSQL server, created on the first start of `db` by `projI/db/init`. After changing the realm file, re-import it by dropping that database (`DROP DATABASE keycloak` and running `projI/db/init/01-keycloak-database.sh` again), or with `docker compose down -v` (which also deletes the application data). Never put users or passwords in the realm file. The first platform admin is created by the one-shot `keycloak-init` service (`projI/keycloak/create-users.sh`, run on every `docker compose up`, skipping users that already exist) from `JOYRIDE_ADMIN_EMAIL` and `JOYRIDE_ADMIN_PASSWORD` in `projI/.env`; for local development it can also create an operator from `JOYRIDE_OPERATOR_EMAIL` and `JOYRIDE_OPERATOR_PASSWORD` (role `OPERATOR`, no company until an admin sets it; leave them empty for none). That admin registers companies with their first operator and manages every account and its roles in the web UI (`/admin/companies`, `/admin/accounts`; see "Admin" below). Only tourists need a birth date: it is required on the sign-up page, and the realm's "verify profile" action is disabled so operators and admins are never asked for it. Most tests replace the `JwtDecoder` with Keycloak-shaped tokens (see `SecurityIT`); only `KeycloakIT` and `KeycloakAccountDirectoryIT` start Keycloak, sharing one container (`support/KeycloakTestServer`, configured by running `create-users.sh` in it, as in Docker Compose).
- Admin (SCRUM-48): the backend manages Keycloak accounts only through the `AccountDirectory` port (`identity` package); `KeycloakAccountDirectory` implements it with Keycloak's admin REST API, logged in as the service account of the `joyride-backend` client (client credentials; realm-management roles `manage-users`, `view-users`, `query-users`, `view-realm`). Its secret comes only from `JOYRIDE_BACKEND_CLIENT_SECRET` in `projI/.env`, which `keycloak-init` sets in Keycloak; without it the admin endpoints answer 502. The backend reaches Keycloak at `joyride.keycloak.admin.base-url` (`http://keycloak:8080` in Docker Compose, `JOYRIDE_KEYCLOAK_ADMIN_BASEURL`). Endpoints (role `ADMIN`): `/api/v1/companies` (list, register a company with its first operator, `/{id}` edit, `/{id}/status`) and `/api/v1/accounts` (paged list with `search`, create an operator or admin, `/{id}` edit email and names, `/{id}/roles`, `/{id}/status`); `{id}` of an account is its Keycloak id. Rules: company names are unique ignoring case and NIFs (9 digits) are unique (also unique indexes, `V8`); a company and its first operator are created together or not at all (Keycloak changes are undone when the transaction rolls back, `RollbackActions`); deactivating a company disables its operators' accounts in Keycloak (and ends their sessions), reactivating it enables them; an operator always has an active company; TOURIST is only given to accounts whose birth date shows 18 or older (BR1); tourists sign up themselves; an admin cannot remove their own ADMIN role nor deactivate themselves. Removing TOURIST also removes `default-roles-joyride`, which carries it. The Cucumber context replaces the port with `InMemoryAccountDirectory`.
- Bookings: an unpaid booking (`PENDING_PAYMENT`) holds its seats for 15 minutes (BR15); the seat counts (booking and trip search) check that time, and the `BookingExpiryJob` (`@Scheduled`, interval `joyride.bookings.expiry-interval` in `application.properties`) marks overdue ones `EXPIRED`. `BookingService` locks the trip (`SELECT ... FOR UPDATE`) while it counts seats, so tourists cannot both get the last one (BR11).
- Itineraries (SCRUM-60): a tourist builds one draft itinerary at a time (`itinerary.status` `DRAFT`, enforced by a unique partial index) and can start another while a `BOOKED` one waits for payment; its trips (`itinerary_trip`, from one or several companies) all get the group's `seats`. `ItineraryRules` holds the pure BR13 rules (no overlap, at least 15 minutes between trips, at most 10 trips within 5 days in Lisbon time); `ItineraryService` reuses the checks of `BookingService` (BR11, BR12, BR33) and books all trips or none (BR14), locking the trips in id order so two itineraries cannot deadlock. A trip that changes after it was added is sent with its `availability` and `unavailableReason` (the web UI hardcodes neither) and blocks the booking until it is substituted or removed. Endpoints: `/api/v1/itineraries` (start), `/draft`, `/draft/trips`, `/draft/trips/{tripId}` (PUT substitutes), `/draft/bookings` and `/{id}`.
- Drivers (SCRUM-53): an operator registers their company's drivers at `/api/v1/drivers` (list, details, register); drivers get no account or credentials. `DriverService` stores the licence number trimmed in upper case and refuses one the company already has (BR34; another company may reuse it, and a unique index on `(company_id, licence_number)` backs it), and a licence that expired before today in Lisbon (BR34; expiring today is fine). Responses carry `licenceExpired` for licences that expired since registration. A JSON value of the wrong type or outside an enum (e.g. a licence category the platform does not have) is a 400 with `errors.<field>`, like a Bean Validation error (`GlobalExceptionHandler`).
- Pre-planned trips (SCRUM-54): an operator creates and lists their company's trips at `/api/v1/company/trips` (tourists search at `/api/v1/trips`). `CompanyTripService` checks the departure hub is the company's (BR3), the end is after the start and the start is not in the past; a new trip is `SCHEDULED`, without vehicle or driver. The route is stored in `trip.route` (JSONB) as `{"stops": [{"name", "lat", "lon"}]}` (`TripRoute`), at least a departure and an arrival point. Tourists only see trips with a vehicle and a driver (`TripSearchService.isOfferedToTourists`): the search leaves the others out, and opening, booking or adding one to an itinerary answers 404; so every development trip has a driver whose licence matches its vehicle.
- Run `./mvnw spring-boot:run` inside `projI/backend/` to start the API; Swagger UI is at `http://localhost:8080/swagger-ui.html` *(planned: needs springdoc)*.
- Integration tests use Testcontainers, so Docker must be running before you run them.
- Pin container image versions (for example the PostgreSQL image used by Testcontainers); never use `latest`, so builds are reproducible.
- Configuration goes in `application.properties`, with one file per Spring profile (today `application-dev.properties`); never hardcode URLs, ports or credentials. Pass environment-specific values, such as the SonarQube URL, as properties or environment variables.
- The web UI's production image (`projI/frontend/Dockerfile`) serves it with nginx from `nginx.conf.template`, which sends a Content Security Policy (only the app's own scripts, no inline scripts or `eval`) and other security headers. Never add inline scripts, `eval` or `dangerouslySetInnerHTML`; render user data as text (`{value}`). The hub form's map (Leaflet, in `HubLocationMap`) loads OpenStreetMap tiles, so `img-src` also allows `https://tile.openstreetmap.org`; keep its attribution. A pick on that map asks Nominatim for the address and fills it in unless the operator typed one, and a typed address moves the marker once the operator leaves the field, never while typing (`services/geocoding.ts`, `useGeocoding`; at most one request per second and no search-as-you-type, as Nominatim's usage policy requires; addresses are searched in Portugal); `connect-src` allows it from `JOYRIDE_GEOCODING_URL`, which must equal `VITE_GEOCODING_URL`. The policy allows the API and Keycloak from `JOYRIDE_API_URL` and `JOYRIDE_KEYCLOAK_URL` (defaults in the Dockerfile); keep them equal to `VITE_API_URL` and `VITE_KEYCLOAK_URL`. The image is built with `VITE_API_URL=/` (the API on the app's own origin, through the proxy), so `JOYRIDE_API_URL` is empty and `'self'` covers it. `npm run dev` sends no policy.
- Development data: the `dev` profile also runs `db/dev/R__dev_data.sql` (synthetic companies, hubs, vehicles, drivers, trips and bookings, with fixed ids). Enable it locally with `SPRING_PROFILES_ACTIVE=dev` in `projI/.env` (Docker Compose) or `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`; never in CI or production. It is re-applied on every start (its `${flyway:timestamp}` placeholder changes its checksum) and keeps trip times relative to today, so keep it idempotent (`ON CONFLICT (id) DO UPDATE`). Never put development data in `db/migration`, which runs everywhere. `DevDataIT` checks that it loads. Only paid bookings have a `code` (created when the payment confirms them), and an unpaid one holds its seats for 15 minutes, so the data keeps its unpaid booking old (expired). It also has an itinerary day (4 trips of 3 companies, 4 days from now) to try the itinerary page; `DevDataIT` checks that the trips fit `ItineraryRules`.-Dspring-boot.run.profiles=dev`; never in CI or production. It is re-applied on every start (its `${flyway:timestamp}` placeholder changes its checksum) and keeps trip times relative to today, so keep it idempotent (`ON CONFLICT (id) DO UPDATE`). Never put development data in `db/migration`, which runs everywhere. `DevDataIT` checks that it loads. Only paid bookings have a `code` (created when the payment confirms them), and an unpaid one holds its seats for 15 minutes, so the data keeps its unpaid booking old (expired).
- Services get the logged-in user (id and company) only through the `CurrentUserProvider` port (`security` package); never read JWT claims in services or controllers. `KeycloakCurrentUserProvider` implements it from the access token; tests that do not exercise the token chain can import `TestCurrentUserConfiguration`, which replaces it with `TestCurrentUserProvider` and accepts its fixed bearer token.
- The platform reads telemetry only through the telemetry port/adapter. Never call the simulator directly from business logic; it must be replaceable by another simulator without changing the domain code.

## Code style
- Layering: `controller` → `service` → `repository`. Controllers hold no business logic; business rules live in `service`.
- Use DTOs at the API boundary; never expose JPA entities in REST responses.
- Constructor injection only; no field `@Autowired`.
- REST endpoints are resource-oriented and versioned: `/api/v1/vehicles`, `/api/v1/hubs/{id}/vehicles`. No verbs in paths.
- Return proper HTTP status codes and handle errors in a single `@RestControllerAdvice`.
- Prefer small, intention-revealing methods; follow the SonarQube rules and fix issues on new code.

## Testing instructions
- The CI pipeline is `.github/workflows/ci.yml`: `lint` (editorconfig-checker), `build` (unit and integration tests, coverage check, SonarQube quality gate, Xray import on push to `main`), `dependency-check` (OWASP Dependency-Check) and `container-scan` (Docker image build and Trivy scan) on every pull request to `dev` or `main` and every push to `main`; `e2e` (Playwright against the Docker Compose stack) on push to `main` or manual run, and it skips with a notice while there are no end-to-end tests. Load tests are not in CI yet *(planned)*.
- Run `./mvnw test` for unit tests only (Surefire, `*Test.java`, fast, no Docker).
- Run `./mvnw verify` for unit plus integration tests (Failsafe, `*IT.java`, e.g. `BookingRepositoryIT`), the JaCoCo report and the JaCoCo coverage check.
- Any test that starts a Spring context or Testcontainers is an integration test and must be named `*IT.java`, never `*Test.java`, which Surefire runs without Docker.
- To run a single test: `./mvnw test -Dtest=<TestClass>#<testMethod>`.
- Run end-to-end tests with `docker compose up -d` in `projI/`, then `./mvnw verify -Pe2e` in `projI/backend/` (the UI URL defaults to `http://localhost`, the reverse proxy; override it with `-De2e.baseUrl=...`). The first time, install the browser with `./mvnw -Pe2e test-compile exec:java -Dexec.classpathScope=test -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"`. They are not part of the default build and do not count towards coverage.
- Run a load test with `k6 run projI/backend/src/test/k6/<script>.js` against a running instance; thresholds encode the SLOs *(planned)*.
- Business rules get unit tests. Persistence, REST API, simulator and payment adapters get integration tests.
- Acceptance criteria of core stories are Gherkin scenarios in `projI/backend/src/test/resources/features/`, automated with Cucumber. Keep the scenario text aligned with the Jira story. You cannot see Jira: a human gives you the story and its acceptance criteria. Cucumber writes `target/cucumber-reports/cucumber.json` (configured in `src/test/resources/junit-platform.properties`), and CI imports it into Xray on every push to `main`. Tag scenarios with the Jira story key (e.g. `@SCRUM-12`) so Xray links them to the story, and with the business rules they check (e.g. `@BR3`). `CucumberIT` runs every feature; step definitions live in `ua.tqs.joyride.bdd`.
- Fix any failing test or quality gate issue until the whole suite is green.
- Add or update tests for the code you change, even if nobody asked.
- Never delete, skip (`@Disabled`) or weaken an existing test, and never lower coverage limits, to make the build pass.
- Use synthetic test data only; no real names, emails or personal data.

## Coverage and quality gate
- JaCoCo merges unit and integration coverage into one report: `projI/backend/target/site/jacoco-merged/index.html` (HTML) and `jacoco.xml` (read by SonarQube).
- `./mvnw verify` must fail when coverage drops below these limits, set in the JaCoCo `check` goal in `pom.xml`: 80% line coverage overall; 90% line and 80% branch coverage in the `service` package The limits are properties in `pom.xml` (`coverage.*`); never lower them. `JoyrideApplication` (the entry point) is excluded.
- SonarQube analysis: `./mvnw verify org.sonarsource.scanner.maven:sonar-maven-plugin:sonar -Dsonar.qualitygate.wait=true` (needs `SONAR_TOKEN` in the environment; never commit the token). The SonarQube server URL is passed with `-Dsonar.host.url` or `SONAR_HOST_URL`, not hardcoded in `pom.xml`, and must be reachable from CI.
- The quality gate on new code (coverage, reliability, security, hotspots reviewed) must pass; CI blocks the merge otherwise. CI needs the `SONAR_TOKEN` and `SONAR_HOST_URL` secrets (and the `SONAR_ORGANIZATION` variable on SonarCloud); the job fails if they are missing, it never skips the gate.

## Definition of done
- Acceptance criteria of the story are met and covered by the tests listed above.
- CI is green: tests, JaCoCo coverage check and SonarQube quality gate pass.
- API changes are reflected in the OpenAPI documentation.
- The pull request is reviewed and approved by a human teammate who is not the author.

## PR instructions
- One branch per Jira story: `<JIRA-KEY>-<short-description>` (e.g. `SCRUM-12-book-vehicle`). The Jira project key is `SCRUM`; it must match the Jira board so that Jira links branches and commits to stories.
- Commit messages and PR titles follow the commit convention in [`CONTRIBUTING.md`](CONTRIBUTING.md): `<type>(<JIRA-KEY>): <short summary>`, e.g. `feat(SCRUM-12): add booking endpoint`.
- Always run `./mvnw verify` before committing.
- Story branches start from `dev` and are merged into `dev` by pull request; `dev` reaches `main` through a pull request too. Never push directly to `dev` or `main`. Both are protected in GitHub: a pull request and passing CI and quality gate checks are required *(planned: to be confirmed with the DevOps Master)*.
- Fill in the pull request template (`.github/PULL_REQUEST_TEMPLATE.md`), including whether the change was produced by an AI agent.

## Rules for AI agents
- A pull request may have an AI-assisted review (AI3), requested on demand by the reviewer (for example, Claude Code `/code-review` on the pull request branch), as a complement to the human review. It is never automatic. The reviewing agent comments on correctness, edge cases, missing tests, style and security; it never approves or merges. When there is one, the human reviewer marks each finding as accepted or rejected, with a reason, in the pull request.
- Agents never merge and never approve pull requests; a human approval decides the merge.
- Never put secrets, credentials, tokens or personal data in code, prompts, logs or test fixtures.
- Do not invent business rules. If a requirement is unclear, ask instead of guessing.
- Keep changes scoped to the story; do not refactor unrelated code in the same pull request.
