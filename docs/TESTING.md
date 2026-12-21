# Testing and CI

Rules here must stay consistent with the QA Manual. Items marked *(planned)* do not exist yet.

**On this page:** [Test levels](#test-levels) · [Writing tests](#writing-and-designing-tests) · [Quality and exploratory](#quality-gate-failures-and-exploratory-testing) · [Commands](#commands) · [Accessibility](#accessibility-checks) · [Test doubles](#test-doubles) · [Coverage](#coverage-and-quality-gate) · [Flaky tests](#flaky-tests) · [SLOs](#service-level-objectives-and-telemetry) · [Load tests](#load-tests) · [Rule coverage](#test-coverage-of-business-rules) · [CI](#ci) · [Cucumber and Xray](#cucumber-and-xray)

The rules that always apply to tests are in [AGENTS.md](../AGENTS.md#tests). Fix failing tests and quality gate issues until the whole suite is green.

## Test levels

Paths are relative to `projI/backend/` unless they start with `projI/`.

| Level | Tools | Location and name |
|---|---|---|
| Unit | JUnit 5, Mockito, AssertJ | `src/test/java`, `*Test.java` |
| Integration | Spring Boot Test, Testcontainers (PostgreSQL), REST Assured | `src/test/java`, `*IT.java` (like `BookingRepositoryIT`) |
| BDD | Cucumber 8 (`cucumber-java`, `cucumber-spring`, `cucumber-junit-platform-engine`) | Features in `src/test/resources/features`, steps in `ua.tqs.joyride.bdd`, runner `CucumberIT` |
| End-to-end | Playwright for Java (`e2e` profile) | `src/e2e/java/ua/tqs/joyride/e2e`, `*E2EIT.java` |
| Load | k6 (`grafana/k6` image, Docker Compose profile `loadtest`) | `src/test/k6`, `slo<N>-<name>.js`; shared code in `lib/` |
| Web UI | Vitest, Testing Library, jsdom | `projI/frontend/src/**/*.test.ts(x)`, set up in `vitest.config.ts` and `src/test/` |

Any test that starts a Spring context or Testcontainers is an integration test and must be named `*IT.java`. Surefire runs `*Test.java` without Docker.

## Writing and designing tests

How to choose cases, avoid redundant tests and write unit, mock, Spring, browser and Cucumber tests is in [TEST-GUIDELINES.md](TEST-GUIDELINES.md). Read it before adding or changing tests.

## Quality gate, failures and exploratory testing

- Static analysis finds patterns; tests find behaviour. Neither replaces review (TP06).
- Fix a new SonarQube issue. If it is a false positive or accepted, record the reason (TP06).
- SonarQube's default gate ignores coverage on very small changes (under 20 new lines in the lecture's description). A small fix still needs its test (TP06).
- Fix a broken `dev` or `main` before adding changes on top. If the fix is not quick, revert through a pull request (TP07).
- Exploratory testing complements automation and looks for unknown risks (TP08). Plan a session with a charter: *explore `<area>` with `<resources>` to discover `<information>`*. A person decides which findings become bugs.

## Commands

Run Maven from `projI/backend/`. Integration tests need Docker.

| Command | What it does |
|---|---|
| `./mvnw test` | Unit tests only (fast, no Docker) |
| `./mvnw verify` | Unit and integration tests, JaCoCo report and coverage check |
| `./mvnw test -Dtest=<TestClass>#<testMethod>` | A single unit test |
| `./mvnw verify -Pe2e` | End-to-end tests, after `docker compose up -d` in `projI/` |
| `./mvnw verify` in `projI/simulator/` | The fleet simulator's unit tests, integration tests against RabbitMQ (Testcontainers) and coverage check (80% of lines) |

- `./mvnw verify` without `clean` can pick up stale files left in `target/` by another branch (for example, a feature file that no longer exists, which fails with undefined steps). Use `./mvnw clean verify` after switching branches.
- End-to-end tests use `http://localhost` by default (override with `-De2e.baseUrl=...`, or `-De2e.headless=false` to watch the browser) and read `JOYRIDE_ADMIN_EMAIL`, `JOYRIDE_ADMIN_PASSWORD` and `STRIPE_WEBHOOK_SECRET` from the environment or `projI/.env` (with `JOYRIDE_BACKEND_CLIENT_SECRET` set for Compose). Failing runs save Playwright traces to `target/playwright-traces/`. They do not count towards coverage. Install the browser once:
  `./mvnw -Pe2e test-compile exec:java -Dexec.classpathScope=test -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"`
- Web UI, from `projI/frontend/`: `npm run lint`, `npm run typecheck` and `npm test`. CI runs them in the `web-ui` job. On a clean checkout, run `npm run build` once first: it generates `src/routeTree.gen.ts` (not in Git), which the type check needs.
- Load tests: `docker compose --profile loadtest run --rm k6 run <script>.js` in `projI/`; see [Load tests](#load-tests).

## Accessibility checks

`AccessibilityE2EIT` opens the main pages, with data in them, and checks them with axe-core (NFR9, SCRUM-451). It runs with the other end-to-end tests, also in CI.

| Who | Pages |
|---|---|
| Tourist (NFR9) | Home, login, sign-up, trip search, trip details, itinerary, cart, payment (before and after it is confirmed), My bookings |
| Operator | Dashboard, trips, the form to create a trip, vehicles, maintenance, hubs, drivers |
| Admin | Companies, accounts, system health |

- A problem of `serious` or `critical` impact fails the test. `moderate` and `minor` ones are only logged.
- A rule that crashed also fails the test, as it checked nothing. The drawing of the maps (Leaflet's tiles and markers) is left out for that reason.
- Never disable a rule to make the test pass: fix the page.
- axe-core finds only part of the problems. It does not judge, for example, whether using the keyboard makes sense.

## Test doubles

| Replaces | Test double | Notes |
|---|---|---|
| Token validation | `IssuedTokens` + `JwtDecoder` with Keycloak-shaped tokens | Shared via `@ApiIntegrationTest` (`support/ApiTestConfiguration` + `support/ApiFixtures`); only `KeycloakIT` and `KeycloakAccountDirectoryIT` start Keycloak, sharing `support/KeycloakTestServer` |
| Clock | `MutableClock` | Shared via `@ApiIntegrationTest` (and Cucumber context), reset after each test |
| Keycloak accounts | `InMemoryAccountDirectory` | Shared via `@ApiIntegrationTest` (and Cucumber context), reset after each test |
| Component probes | `ScriptedProbes` | Cucumber context; the health monitor is off in tests |
| Payment gateway | Fake gateway, or `RecordingPaymentGateway` to check refunds and scripted failures | Shared via `@ApiIntegrationTest` (and Cucumber context); no request leaves the backend |
| Receipt email | Fake gateway, or `RecordingReceiptEmail` to check sent receipts and scripted failures | Shared via `@ApiIntegrationTest` (`EmailJsReceiptAdapterIT` uses WireMock); no request leaves the backend |
| Company rules | `companyId -> RulesOfUse.defaults()` | Unit tests |

`ProdProfileIT` checks the `prod` profile, and `DemoDataIT`, `DevDataIT` and `LoadTestDataIT` check the demonstration, development and load test data.

## Coverage and quality gate

- JaCoCo (`jacoco-maven-plugin`) merges unit and integration coverage: `target/site/jacoco-merged/index.html`, and `jacoco.xml` for SonarQube. `JoyrideApplication` is excluded.
- `./mvnw verify` fails below these limits (`coverage.*` properties in `pom.xml`; never lower them):

| Scope | Lines | Branches |
|---|---|---|
| Overall | 80% | |
| `service` package | 90% | 80% |

- SonarQube analysis: `./mvnw verify org.sonarsource.scanner.maven:sonar-maven-plugin:sonar -Dsonar.qualitygate.wait=true`. It needs `SONAR_TOKEN` (never commit it) and the server URL in `-Dsonar.host.url` or `SONAR_HOST_URL`.
- The quality gate on new code (coverage, reliability, security, hotspots reviewed) must pass. CI never skips it: the job fails if its secrets are missing.

## Flaky tests

CI runs a failing test up to 2 more times (`-Dsurefire.rerunFailingTestsCount=2`, `-Dfailsafe.rerunFailingTestsCount=2`).

- A test that then passes does not fail the build.
- The XML reports record it as flaky (`flakyFailure`, `flakyError`).
- A green build can therefore hide a flaky test: fix it, do not ignore it.
- A flaky test is a defect in the test or the product. Never just run it again until it passes (TP04, TP07). The automatic rerun is for detecting it, not for solving it.
- Usual causes: timing, shared state, data collisions, differences between machines, third parties and ambiguous locators.
- One lecture also allows quarantining or deleting a flaky test (TP07). **This project does not**: see [the rules for tests](../AGENTS.md#tests).

**Known issue (open):** a rerun may overwrite `target/cucumber-reports/cucumber.json` with only the rerun feature.

- Xray could then receive incomplete results while the build is green.
- It was seen in a local run, with a failure caused by a stale file. It is not yet confirmed with a really flaky scenario.

## Service level objectives and telemetry

The SLOs, how each is verified and the rules for testing telemetry are in [OBSERVABILITY.md](OBSERVABILITY.md#service-level-objectives).

## Load tests

The k6 scripts in `projI/backend/src/test/k6` check the SLOs that the specification gives to k6. Each script's thresholds encode its SLO: k6 exits with an error when one is not met. They run in GitHub Actions ([Load tests in CI](#load-tests-in-ci)) and by hand against the local Docker Compose stack.

| Script | SLO | Load | Thresholds |
|---|---|---|---|
| `slo1-booking.js` | SLO1 | 50 tourists book 1 seat after another, 3 minutes after 30 s of ramp-up | p95 of `POST /api/v1/bookings` under 500 ms; over 99% of the bookings accepted |
| `slo3-trip-search.js` | SLO3 | 100 tourists search a random day and company, 3 minutes after 30 s of ramp-up | p95 of `GET /api/v1/trips?date=…&companyId=…` under 300 ms; over 99% answered |
| `slo4-booking-flow.js` | SLO4 | 50 tourists search, book 1 seat and start paying by card, for 5 minutes | `http_req_failed` (5xx and network errors only) of the flow, not of `setup()`, under 1%; over 99% of each step succeeds |
| `slo5-overbooking.js` | SLO5 | 100 tourists ask at once for 1 of the last 10 seats of a trip | At most 10 bookings accepted (SLO5), no 5xx and every request answered 201 or 422; afterwards the trip has 0 seats left (checked in `teardown()`) |
| `slo8-operator-dashboard.js` | SLO8 | 20 operators load `GET /api/v1/company/dashboard` (a fleet with trains in maintenance and retired, 12 trips today, 3 open tickets), 3 minutes after 30 s of ramp-up | p95 under 800 ms; over 99% loaded |

SLO2 is not a k6 script: `TelemetrySloIT` publishes 10 readings per second for 20 s through RabbitMQ and checks that at least 95% reach the vehicle in under 5 s. The other SLOs are checked by integration tests, Prometheus or CI ([OBSERVABILITY.md](OBSERVABILITY.md#service-level-objectives)).

### Running them

1. In `projI/.env`, set `SPRING_PROFILES_ACTIVE=loadtest`, `K6_USER_PASSWORD` (at least 12 characters), `KEYCLOAK_ADMIN_USER` and `KEYCLOAK_ADMIN_PASSWORD` (the k6 service has no defaults for them) and, for SLO8, the platform admin (`JOYRIDE_ADMIN_EMAIL`, `JOYRIDE_ADMIN_PASSWORD`) and `JOYRIDE_BACKEND_CLIENT_SECRET`.
2. In `projI/`, run `docker compose up -d` (recreate the backend if it was running with another profile).
3. Run one script at a time: `docker compose --profile loadtest run --rm k6 run slo1-booking.js`. For a quick try, `--vus 5 --duration 20s` replaces the script's load (the thresholds then say nothing about the SLO).

- The `loadtest` profile loads the [load test data](DEVELOPMENT.md#load-test-data). Never use it with `dev` or `demo`, in production, or in a CI job other than `load-tests.yml`, whose stack is thrown away.
- The scripts reach the backend (`http://backend:8080`) and Keycloak (`http://keycloak:8080/auth`) inside the Docker network, not through the proxy. Outside Docker, set `JOYRIDE_API_URL` and `JOYRIDE_KEYCLOAK_URL` with `-e`. The scripts refuse any address that is not `http` on `localhost`, `127.0.0.1`, `backend` or `keycloak`, so they never run against the deployed platform.
- k6 cannot log in through Keycloak's login page. As Keycloak's administrator, `setup()` adds the client `joyride-loadtest` (password login) and the synthetic users `k6-tourist-NNN@example.test` and `k6-operator-NN@example.test`, when they are missing ([SECURITY.md](SECURITY.md#keycloak-administration)). For SLO8, the platform admin gives the operators the company "Load Test Tours" through `PUT /api/v1/accounts/{id}/roles`.
- The bookings are never paid: the fake payment gateway waits for a webhook that k6 does not send. "Load Test Tours" gives 1 minute to pay (BR15), so their seats come back a minute later and the scripts can run again. Wait that minute between SLO1 and SLO4: a tourist cannot book a trip on which they still hold an unpaid booking. Each run of SLO5 takes one of the 20 "last seats" trips that still has its 10 seats; a minute later it has them again.
- k6 starts after `keycloak-init` has finished, which creates the platform admin and sets the backend's client secret.
- To go back to `dev` afterwards, just change `SPRING_PROFILES_ACTIVE` and recreate the backend: the load test data stays, next to the development data. With no profile, the backend refuses to start (the data migrations of `loadtest`, and of `dev` if used, are missing) until you remove their records: `docker compose exec db psql -U joyride -d joyride -c "DELETE FROM flyway_schema_history WHERE version IS NULL"` (the repeatable migrations only); their data stays. To use `demo`, which loads only on an empty database, or to remove every trace, run `docker compose down -v`, which also deletes the other local data, Keycloak's included.
- The run also shows in Grafana's *JoyRide overview* (`/grafana`): the backend's p95 and 5xx panels and the SLO alerts.
- The database check of SLO5 (`docker compose exec db psql -U joyride -d joyride`), which lists no trip:

  ```sql
  SELECT t.title, t.capacity, sum(b.seats) AS taken
  FROM trip t JOIN booking b ON b.trip_id = t.id JOIN booking_status s ON s.id = b.status_id
  WHERE t.title LIKE 'Load test last seats%'
    AND (s.status IN ('CONFIRMED', 'COMPLETED') OR (s.status = 'PENDING_PAYMENT' AND b.expires_at > now()))
  GROUP BY t.id HAVING sum(b.seats) > t.capacity;
  ```

  Run it within a minute of the race, while its bookings still hold their seats. BR11 is also covered by integration tests.

### Load tests in CI

`load-tests.yml` (workflow `Load tests`) runs each script with its full load in its own job, at the same time, each against its own Docker Compose stack on GitHub's runner. The results of each script are on the run's page.

- It runs on pushes to `dev` and `main`, by hand (Actions tab, once the workflow is on `main`) and on pull requests that change the load tests or their data.
- It is not part of `CI`, so a failure does not stop the images from being published or deployed: the tests take minutes, and the speed of GitHub's shared runners varies.
- When it fails, read the results first. A failed check, a 5xx or an overbooking (SLO5) is a bug. A p95 just over its limit may be a slow runner: run the script locally before concluding, and do not raise the limit to make it pass, as it is the SLO.
- The backend, its database, Keycloak and k6 share one small machine, so the latencies are not those of the deployed platform. Compare them with other runs of the workflow.
- Fleet telemetry is off in these runs.

## Test coverage of business rules

The specification asks for a kind of test for each rule (see its "Covered by" column). Tag Cucumber scenarios with the rules they check (`@BR11`) and the Jira story. See [BUSINESS-RULES.md](BUSINESS-RULES.md#rule-catalogue).

- The specification asks for Gherkin tags `@BR6`, `@BR9`, `@BR10` and `@BR17`. Scenarios that check these rules have the tag.
- Put rule tags on the scenario, not on the feature. A scenario that covers the same acceptance criterion for a second story also has that story's tag. When removing such a duplicate, link the surviving Test to the second story in Jira.
- Only tags were checked. This is not an audit of the other kinds of test the specification asks for.

## CI

### `ci.yml` (workflow `CI`)

Do not rename the workflow: `ai-triage.yml` depends on its name.

The jobs run at the same time, except `e2e`, which waits only for `lint` (seconds, and its own box in the run's graph), `xray-import`, which waits for `build`, and `publish-images`, which waits for all the quality and security jobs. So `e2e` also runs when `build` fails, but not when `lint` does.

| Job | What it does | When |
|---|---|---|
| `lint` | `editorconfig-checker` | PRs and pushes to `dev` or `main` |
| `build` | Tests, coverage check, SonarQube quality gate; publishes the `test-reports` artifact even when it fails | PRs and pushes to `dev` or `main` (Sonar only on PRs and `main`) |
| `web-ui` | Web UI lint (ESLint), build and typecheck (`npm run build`: `vite build`, then `tsc -b`) and unit tests (Vitest), with Node.js 26 | PRs and pushes to `dev` or `main` |
| `simulator` | The fleet simulator's tests and coverage check (`projI/simulator`, `./mvnw verify`); publishes `simulator-test-reports` | PRs and pushes to `dev` or `main` |
| `dependency-check` | OWASP Dependency-Check (`dependency-check-maven`) | PRs and pushes to `dev` or `main` |
| `container-scan` | Builds the backend, simulator, web UI and Keycloak images and scans them with Trivy | PRs and pushes to `dev` or `main` |
| `xray-script-test` | Tests of the Xray import script | PRs and pushes to `dev` or `main` |
| `xray-import` | Cucumber results into Xray; fails when they do not reach Xray (no other job waits for it) | Pushes to `dev` or `main` (a manual run is a dry run) |
| `e2e` | Playwright against Docker Compose, with the broker and the fleet simulator; publishes `e2e-reports` (Failsafe reports and failure traces) | PRs and pushes to `dev` or `main`, and manual runs |
| `publish-images` | Builds and pushes `backend`, `frontend`, `keycloak` and `simulator` images to GHCR (`sha-<commit>`, plus `staging` on `dev` and `latest` on `main`) | Pushes to `dev` or `main` after all quality and security checks pass |

### Delivery and runner workflows

| Workflow | What it does | When |
|---|---|---|
| `cd.yml` | Checks `<head_sha>` matches `origin/<branch>`, syncs `~/joyride-staging` (`dev`) or `~/joyride` (`main`), backs up PostgreSQL (`~/backups/`), pulls the `sha-<commit>` images from GHCR, updates `IMAGE_TAG` in `.env`, deploys and recreates `proxy`, checks `keycloak-init` and service health on `HTTPS_PORT`, and removes old `sha-*` tags (keeping rollback tags for both environments) | After `CI` succeeds on a push to `dev` (staging) or `main` (production) (self-hosted runner `joyride-vm`) |
| `runner-test.yml` | Prints `whoami`, Docker/Compose versions and checks that `~/joyride/projI/deploy/.env` exists | Manual (`workflow_dispatch`, self-hosted runner `joyride-vm`) |

Neither checked-in workflow triggers on `pull_request`, though GitHub does not prevent a branch pushed by a collaborator with write access from targeting `joyride-vm`; see [SECURITY.md](SECURITY.md#self-hosted-runner-and-continuous-deployment) and [`projI/deploy/README.md`](../projI/deploy/README.md#continuous-deployment) for setup and rollback.

The k6 load tests run in their own workflow, `load-tests.yml`: see [Load tests in CI](#load-tests-in-ci).

CodeQL runs in its own workflow too, `codeql.yml` (workflow `CodeQL`), on PRs and pushes to `dev` or `main` and every Monday. It analyses the Java and TypeScript code without building it, and its alerts are in the Security tab: see [SECURITY.md](SECURITY.md#code-scanning).

Sonar runs only on pull requests and `main` because the SonarCloud plan analyses no other branch. CI needs the `SONAR_TOKEN` and `SONAR_HOST_URL` secrets, and the `SONAR_ORGANIZATION` variable on SonarCloud.

`xray-import` can be green even when the import failed. Read its log or job summary to confirm.

### AI workflows

| Workflow | What it does | When |
|---|---|---|
| `ai-pr.yml` | Posts an "AI summary" comment and "AI finding:" inline comments | Non-draft PRs from this repository, not from bots, on open and on each push |
| `ai-triage.yml` | Posts an "AI triage" comment that classifies failures and lists flaky tests | After `CI` on a PR fails, or passes with flaky tests |

- `ai-triage.yml` only runs once it is on the default branch (`main`).
- Comments appear as `github-actions[bot]`, because the workflows publish with `GITHUB_TOKEN`.
- AI checks are advisory: they do not replace the human review. See [SECURITY.md](SECURITY.md#ai-agents-in-ci).

## Cucumber and Xray

- Acceptance criteria of core stories are Gherkin scenarios. Keep their text aligned with the Jira story; a human provides the story and its criteria to AI agents, which cannot see Jira.
- Cucumber writes `target/cucumber-reports/cucumber.json` (set in `src/test/resources/junit-platform.properties`).
- On pushes to `dev` or `main`, CI imports it with `projI/import-to-xray.ps1` (secrets `XRAY_CLIENT_ID`, `XRAY_CLIENT_SECRET`, `JIRA_EMAIL`, `JIRA_API_TOKEN`).
- The script finds each scenario's Test by name and linked story, tags the results (`@TEST_SCRUM-123`), creates a Test Execution `CI #<run number> - <active sprint>` and moves it to the active sprint of Jira board 1.
- After the import, it reads the Test Execution back from Xray (GraphQL) and checks that it has one result per Test sent, trying again for about 30 seconds while Xray indexes it.
- The `xray-import` job fails when the results do not reach Xray: missing secrets or `cucumber.json` (after a build that passed), Xray down, the import refused, no scenario with a Test, or a Test Execution with fewer Tests than sent. So a green job means the results are in Xray. It never fails the tests, and no other job waits for it.
- What only warns: Tests that could not be created, scenarios left out without exactly one Test, and the move to the sprint. Read the job summary.

### Creating missing Tests (`-CreateMissingTests`)

- It imports a temporary copy of each `.feature` with only the scenarios that have no Test, keeping story tags and the Background, which points to the existing Pre-Condition (`#@PRECOND_<key>`).
- A scenario with a Test is never sent, and a Scenario Outline is one Test.
- A feature with a Background whose Tests do not have exactly one Pre-Condition is left alone, with a warning.
- At most 50 Tests per run (`-MaxNewTests`); above that, none are created.
- After creating them, the script reads the Tests again. A failure to create Tests only warns.
- A scenario without exactly one Test is left out of the Test Execution with a warning; the rest is imported.
- The job summary lists the Tests created, the scenarios linked and left out, and the Test Execution and its sprint.
- Renamed or deleted scenarios are only listed. Renaming a scenario creates a new Test: archive or rename the old one in Jira.

### Using the script

- Preview what a run would create (read only): `-OnlyResults -CreateMissingTests -DryRun`.
- Never run `-OnlyFeatures` on the whole folder: it duplicates existing Tests.
- `projI/xray-import-test/run-tests.ps1` runs the script against an imitation of Xray and Jira (`mock_xray.py`, synthetic features). Update it when you change the script.

## Definition of done

See [AGENTS.md](../AGENTS.md#definition-of-done).
