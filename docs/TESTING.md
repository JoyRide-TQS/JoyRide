# Testing and CI

Rules here must stay consistent with the QA Manual. Items marked *(planned)* do not exist yet.

## Always

- Add or update tests for the code you change.
- Never delete, skip (`@Disabled`) or weaken an existing test, and never lower coverage limits, to make the build pass.
- Fix failing tests and quality gate issues until the whole suite is green.
- Use synthetic test data only: no real names, emails or personal data.
- Run `./mvnw verify` before committing.

## Test levels

Business rules get unit tests. Persistence, REST API, simulator and payment adapters get integration tests.

| Level | Tools | Location and name |
|---|---|---|
| Unit | JUnit 5, Mockito, AssertJ | `src/test/java`, `*Test.java` |
| Integration | Spring Boot Test, Testcontainers (PostgreSQL), REST Assured | `src/test/java`, `*IT.java` |
| BDD | Cucumber 8 | Features in `src/test/resources/features`, steps in `ua.tqs.joyride.bdd`, runner `CucumberIT` |
| End-to-end | Playwright for Java (`e2e` profile) | `src/e2e/java`, `*E2EIT.java`; none yet *(planned)* |
| Load | k6 | `src/test/k6` *(planned)* |
| Web UI | Vitest, Testing Library, jsdom | `projI/frontend/src/**/*.test.ts(x)` |

Paths are relative to `projI/backend/` unless stated otherwise. Cucumber uses `cucumber-java`, `cucumber-spring` and `cucumber-junit-platform-engine`. Integration tests are named like `BookingRepositoryIT`. The web UI tests are set up in `vitest.config.ts` and `src/test/`. Coverage comes from `jacoco-maven-plugin`, and the dependency scan from `dependency-check-maven`; the container scan builds `projI/backend/Dockerfile`.

Any test that starts a Spring context or Testcontainers is an integration test and must be named `*IT.java`. Surefire runs `*Test.java` without Docker.

## Commands

Run Maven from `projI/backend/`. Integration tests need Docker.

| Command | What it does |
|---|---|
| `./mvnw test` | Unit tests only (fast, no Docker) |
| `./mvnw verify` | Unit and integration tests, JaCoCo report and coverage check |
| `./mvnw test -Dtest=<TestClass>#<testMethod>` | A single unit test |
| `./mvnw verify -Pe2e` | End-to-end tests, after `docker compose up -d` in `projI/` |

- `./mvnw verify` without `clean` can pick up stale files left in `target/` by another branch (for example, a feature file that no longer exists, which fails with undefined steps). Use `./mvnw clean verify` after switching branches.
- End-to-end tests use `http://localhost` by default (override with `-De2e.baseUrl=...`). They do not count towards coverage. Install the browser once:
  `./mvnw -Pe2e test-compile exec:java -Dexec.classpathScope=test -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"`
- Web UI, from `projI/frontend/`: `npm run lint`, `npm run typecheck` and `npm test`. CI does not run them yet *(planned)*.
- Load tests: `k6 run projI/backend/src/test/k6/<script>.js` against a running instance; thresholds encode the SLOs *(planned)*.

## Test doubles

| Replaces | Test double | Notes |
|---|---|---|
| Token validation | A `JwtDecoder` with Keycloak-shaped tokens | See `SecurityIT`; only `KeycloakIT` and `KeycloakAccountDirectoryIT` start Keycloak, sharing `support/KeycloakTestServer` |
| Logged-in user | `TestCurrentUserProvider` | Import `TestCurrentUserConfiguration` when the token chain is not under test |
| Keycloak accounts | `InMemoryAccountDirectory` | Cucumber context |
| Component probes | `ScriptedProbes` | Cucumber context; the health monitor is off in tests |
| Payment gateway | Fake gateway, or `RecordingPaymentGateway` to check refunds | No request leaves the backend |
| Company rules | `companyId -> RulesOfUse.defaults()` | Unit tests |

## Coverage and quality gate

- JaCoCo merges unit and integration coverage: `target/site/jacoco-merged/index.html`, and `jacoco.xml` for SonarQube. `JoyrideApplication` is excluded.
- `./mvnw verify` fails below these limits (`coverage.*` properties in `pom.xml`; never lower them):

| Scope | Lines | Branches |
|---|---|---|
| Overall | 80% | |
| `service` package | 90% | 80% |

- SonarQube analysis: `./mvnw verify org.sonarsource.scanner.maven:sonar-maven-plugin:sonar -Dsonar.qualitygate.wait=true`. It needs `SONAR_TOKEN` (never commit it) and the server URL in `-Dsonar.host.url` or `SONAR_HOST_URL`.
- The quality gate on new code (coverage, reliability, security, hotspots reviewed) must pass. CI never skips it: the job fails if its secrets are missing.

## Flaky tests

CI runs the tests with `-Dsurefire.rerunFailingTestsCount=2` and `-Dfailsafe.rerunFailingTestsCount=2`. A test that fails and then passes does not fail the build: the XML reports record it as flaky (`flakyFailure`, `flakyError`). A green build can therefore hide a flaky test; fix it, do not ignore it.

> **Known issue (open):** a rerun may overwrite `target/cucumber-reports/cucumber.json` with only the rerun feature. If a Cucumber scenario is rerun, Xray could receive incomplete results while the build is green. This was seen in a local run caused by a stale file; it is not yet confirmed with a really flaky scenario.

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

## Test coverage of business rules

The specification asks for a kind of test for each rule (see its "Covered by" column). Tag Cucumber scenarios with the rules they check (`@BR11`) and the Jira story. See [BUSINESS-RULES.md](BUSINESS-RULES.md#rule-catalogue).

- The specification asks for Gherkin tags `@BR6`, `@BR9`, `@BR10` and `@BR17`. These rules are implemented, but no scenario has the tag. Their behaviour may be covered by untagged scenarios: check before adding any.
- BR18 to BR23 and BR26 are not implemented, so they have no scenarios.
- Only tags were checked. This is not an audit of the other kinds of test the specification asks for.

## CI

### `ci.yml` (workflow `CI`)

Do not rename the workflow: `ai-triage.yml` depends on its name.

| Job | What it does | When |
|---|---|---|
| `lint` | `editorconfig-checker` | PRs and pushes to `dev` or `main` |
| `build` | Tests, coverage check, SonarQube quality gate; publishes the `test-reports` artifact even when it fails | PRs and pushes to `dev` or `main` (Sonar only on PRs and `main`) |
| `dependency-check` | OWASP Dependency-Check | PRs and pushes to `dev` or `main` |
| `container-scan` | Builds the backend image and scans it with Trivy | PRs and pushes to `dev` or `main` |
| `xray-script-test` | Tests of the Xray import script | PRs and pushes to `dev` or `main` |
| `xray-import` | Cucumber results into Xray; only warns when Xray or Jira are down | Pushes to `dev` or `main` (a manual run is a dry run) |
| `e2e` | Playwright against Docker Compose; skips while there are no tests | Pushes to `main` and manual runs |

Load tests are not in CI *(planned)*.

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
