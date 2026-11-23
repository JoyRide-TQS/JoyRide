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
    ├── keycloak/        # joyride-realm.json (realm imported by Docker Compose); create-users.sh (first platform admin, optional development operator)
    ├── keycloak-theme/  # JoyRide look for Keycloak's login and sign-up pages (Keycloakify, React, Tailwind); its Dockerfile builds the Keycloak image
    ├── proxy/           # nginx.conf: reverse proxy, the browser's entry point (/ to the frontend, /api to the backend)
    └── frontend/        # web UI (stack to be defined)
```
- Run every Maven command from `projI/backend/`, where the wrapper lives; there is no Maven project at the repo root.
- The fleet telemetry simulator will live in `projI/simulator/`, in its own container *(planned)*.

## Tech stack and tools
- Backend: Spring Boot 4.1.x, Java 21, Maven (wrapper), Spring Data JPA, PostgreSQL, Bean Validation.
- Authentication: Keycloak (OIDC), realm `joyride`. Sign-up and login happen on Keycloak's pages (authorization code flow with PKCE, public client `joyride-frontend`); the backend is an OAuth 2 resource server (Spring Security) that validates the bearer access token, and accepts it only if its audience (`aud`) is the `joyride-backend` client, and never handles passwords. Roles are realm roles `TOURIST`, `OPERATOR`, `ADMIN` (in `realm_access.roles`, mapped to `ROLE_*`); everyone who signs up gets `TOURIST` (realm default role). Check roles on endpoints with `@PreAuthorize("hasRole('...')")`. Keycloak is the only source of identity data (email, names, birth date) and roles: read them from the token, never copy them into PostgreSQL. The local `User` keeps only the link to Keycloak (`external_id`, the `sub` claim) and is created on the first call to `GET /api/v1/users/me`, together with one profile per role in the token (`tourist`, `operator`, `admin` tables, which the domain's foreign keys point to; the operator's company is set later by an admin); `KeycloakIT` runs the real Keycloak (Testcontainers) with the realm file.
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
- Keycloak imports `projI/keycloak/joyride-realm.json` only when the realm does not exist; Keycloak keeps its data (users, roles, sessions) in its own `keycloak` database on the PostgreSQL server, created on the first start of `db` by `projI/db/init`. After changing the realm file, re-import it by dropping that database (`DROP DATABASE keycloak` and running `projI/db/init/01-keycloak-database.sh` again), or with `docker compose down -v` (which also deletes the application data). Never put users or passwords in the realm file. The first platform admin is created by the one-shot `keycloak-init` service (`projI/keycloak/create-users.sh`, run on every `docker compose up`, skipping users that already exist) from `JOYRIDE_ADMIN_EMAIL` and `JOYRIDE_ADMIN_PASSWORD` in `projI/.env`; for local development it can also create an operator from `JOYRIDE_OPERATOR_EMAIL` and `JOYRIDE_OPERATOR_PASSWORD` (role `OPERATOR`, no company until an admin sets it; leave them empty for none). That admin adds operators (today in the Keycloak admin console: give them `OPERATOR` and remove `default-roles-joyride`, which carries `TOURIST`). Only tourists need a birth date: it is required on the sign-up page, and the realm's "verify profile" action is disabled so operators and admins are never asked for it. Most tests replace the `JwtDecoder` with Keycloak-shaped tokens (see `SecurityIT`); only `KeycloakIT` starts Keycloak.
- Bookings: an unpaid booking (`PENDING_PAYMENT`) holds its seats for 15 minutes (BR15); the seat counts (booking and trip search) check that time, and the `BookingExpiryJob` (`@Scheduled`, interval `joyride.bookings.expiry-interval` in `application.properties`) marks overdue ones `EXPIRED`. `BookingService` locks the trip (`SELECT ... FOR UPDATE`) while it counts seats, so tourists cannot both get the last one (BR11).
- Itineraries (SCRUM-60): a tourist builds one draft itinerary at a time (`itinerary.status` `DRAFT`, enforced by a unique partial index) and can start another while a `BOOKED` one waits for payment; its trips (`itinerary_trip`, from one or several companies) all get the group's `seats`. `ItineraryRules` holds the pure BR13 rules (no overlap, at least 15 minutes between trips, at most 10 trips within 5 days in Lisbon time); `ItineraryService` reuses the checks of `BookingService` (BR11, BR12, BR33) and books all trips or none (BR14), locking the trips in id order so two itineraries cannot deadlock. A trip that changes after it was added is sent with its `availability` and `unavailableReason` (the web UI hardcodes neither) and blocks the booking until it is substituted or removed. Endpoints: `/api/v1/itineraries` (start), `/draft`, `/draft/trips`, `/draft/trips/{tripId}` (PUT substitutes), `/draft/bookings` and `/{id}`.
- Online payments (SCRUM-62): `PaymentService` (`service.payment`) starts a payment of a booking (`POST /api/v1/bookings/{id}/payments`) or of a whole booked itinerary in one step (`POST /api/v1/itineraries/{id}/payments`, BR25), or of the tourist's cart in one payment (`POST /api/v1/payments` with `bookingIds`: single trips and whole itineraries, never part of one), only within the 15 minutes to pay (BR15). The cart is `GET /api/v1/bookings?status=PENDING_PAYMENT` (unpaid bookings still in time, with their trip and `itineraryId`); the web UI shows it at `/tourist/cart`, with an itinerary as one item. Checkout opens `/tourist/checkout/{paymentId}`: Stripe's card form (Payment Element, `@stripe/react-stripe-js`) with the payment's `clientSecret`, then it asks `GET /api/v1/payments/{id}` until Stripe's report has confirmed the bookings and shows their codes. The web UI gets Stripe's publishable key from `STRIPE_PUBLIC_KEY` (`projI/.env`, read by `vite.config.ts`, which refuses anything but a `pk_` key, and the frontend image's build argument). It reaches Stripe only through `PaymentGatewayPort`; `PaymentConfig` creates the one adapter (`adapter.payment`) that `joyride.payments.gateway` names, and refuses any other value: `fake` (default: local runs, tests, E2E; no request leaves the backend) or `stripe` (`StripePaymentAdapter`, test mode only: it refuses live keys; idempotency key on every request). Stripe reports results to `POST /api/v1/payments/webhook` (`StripeWebhookController`, open without a token, verified by `Stripe-Signature`; the PaymentIntent carries our payment's id in `metadata.paymentId`): a success confirms the bookings with a `code` and records each company's part (`payment_alloc`, `PaymentSplit`), a repeated event has no effect (BR24), and a success that arrives after the hold expired (or for a booking already paid) is refunded automatically. Keys go in `projI/.env` (`STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`), never in Git; locally, `docker compose --profile stripe up -d` starts `stripe-cli`, which forwards Stripe's test-mode webhooks to the backend.
- Cancellations (SCRUM-61): `CancellationService` (`service.tourist`) cancels the tourist's booking of a single trip or one trip of an itinerary (`POST /api/v1/bookings/{id}/cancellation`) or a whole booked itinerary (`POST /api/v1/itineraries/{id}/cancellation`, refused once it is under way); the booking is kept as `CANCELLED` and its seats are released. An unpaid booking gets no refund; a paid one is refunded to the payment that paid it by `RefundPolicy`: BR16 (100% from 24 hours before the trip, 50% from 2 hours, nothing after; no cancelling once the trip started), rounded down to the cent, and BR27 (a payment's refunds never add up to more than it). Each refund is a row of `refund` (one per booking; none for 0%), asked of the gateway with the idempotency key `cancel-<booking id>`; a payment given back whole is `REFUNDED`. A trip cancelled in the cart no longer counts when the rest of its itinerary is paid, and an itinerary whose trips are all cancelled is `CANCELLED`. The bookings (and the payment) are locked while they are cancelled, and Stripe's webhook re-reads its bookings locked, so a booking cancelled while it was being paid is refunded rather than confirmed. In the web UI, the cart (`/tourist/cart`) has × on each single trip, on each trip of an itinerary and on the whole itinerary, which cancels it after the tourist confirms; cancelling paid bookings belongs to the tourist's dashboard (US22) *(planned)*.
- Run `./mvnw spring-boot:run` inside `projI/backend/` to start the API; Swagger UI is at `http://localhost:8080/swagger-ui.html` *(planned: needs springdoc)*.
- Integration tests use Testcontainers, so Docker must be running before you run them.
- Pin container image versions (for example the PostgreSQL image used by Testcontainers); never use `latest`, so builds are reproducible.
- Configuration goes in `application.properties`, with one file per Spring profile (today `application-dev.properties`); never hardcode URLs, ports or credentials. Pass environment-specific values, such as the SonarQube URL, as properties or environment variables.
- The web UI's production image (`projI/frontend/Dockerfile`) serves it with nginx from `nginx.conf.template`, which sends a Content Security Policy (only the app's own scripts, no inline scripts or `eval`) and other security headers. Never add inline scripts, `eval` or `dangerouslySetInnerHTML`; render user data as text (`{value}`). The only other origins allowed are Stripe's, for the card form (`js.stripe.com` scripts and frames, `hooks.stripe.com` frames, `api.stripe.com` connections). The policy allows the API and Keycloak from `JOYRIDE_API_URL` and `JOYRIDE_KEYCLOAK_URL` (defaults in the Dockerfile); keep them equal to `VITE_API_URL` and `VITE_KEYCLOAK_URL`. The image is built with `VITE_API_URL=/` (the API on the app's own origin, through the proxy), so `JOYRIDE_API_URL` is empty and `'self'` covers it. `npm run dev` sends no policy.
- Development data: the `dev` profile also runs `db/dev/R__dev_data.sql` (synthetic companies, hubs, vehicles, trips and bookings, with fixed ids). Enable it locally with `SPRING_PROFILES_ACTIVE=dev` in `projI/.env` (Docker Compose) or `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`; never in CI or production. It is re-applied on every start (its `${flyway:timestamp}` placeholder changes its checksum) and keeps trip times relative to today, so keep it idempotent (`ON CONFLICT (id) DO UPDATE`). Never put development data in `db/migration`, which runs everywhere. `DevDataIT` checks that it loads. Only paid bookings have a `code` (created when the payment confirms them), and an unpaid one holds its seats for 15 minutes, so the data keeps its unpaid booking old (expired). It also has an itinerary day (4 trips of 3 companies, 4 days from now) to try the itinerary page; `DevDataIT` checks that the trips fit `ItineraryRules`.-Dspring-boot.run.profiles=dev`; never in CI or production. It is re-applied on every start (its `${flyway:timestamp}` placeholder changes its checksum) and keeps trip times relative to today, so keep it idempotent (`ON CONFLICT (id) DO UPDATE`). Never put development data in `db/migration`, which runs everywhere. `DevDataIT` checks that it loads. Only paid bookings have a `code` (created when the payment confirms them), and an unpaid one holds its seats for 15 minutes, so the data keeps its unpaid booking old (expired).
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
