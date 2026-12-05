# Testing and CI

Rules here must stay consistent with the QA Manual. Items marked *(planned)* do not exist yet.

**On this page:** [Test levels](#test-levels) · [Writing tests](#writing-and-designing-tests) · [Quality and exploratory](#quality-gate-failures-and-exploratory-testing) · [Commands](#commands) · [Test doubles](#test-doubles) · [Coverage](#coverage-and-quality-gate) · [Flaky tests](#flaky-tests) · [SLOs](#service-level-objectives-and-telemetry) · [Rule coverage](#test-coverage-of-business-rules) · [CI](#ci) · [Cucumber and Xray](#cucumber-and-xray)

The rules that always apply to tests are in [AGENTS.md](../AGENTS.md#tests). Fix failing tests and quality gate issues until the whole suite is green.

## Test levels

Paths are relative to `projI/backend/` unless they start with `projI/`.

| Level | Tools | Location and name |
|---|---|---|
| Unit | JUnit 5, Mockito, AssertJ | `src/test/java`, `*Test.java` |
| Integration | Spring Boot Test, Testcontainers (PostgreSQL), REST Assured | `src/test/java`, `*IT.java` (like `BookingRepositoryIT`) |
| BDD | Cucumber 8 (`cucumber-java`, `cucumber-spring`, `cucumber-junit-platform-engine`) | Features in `src/test/resources/features`, steps in `ua.tqs.joyride.bdd`, runner `CucumberIT` |
| End-to-end | Playwright for Java (`e2e` profile) | `src/e2e/java/ua/tqs/joyride/e2e`, `*E2EIT.java` |
| Load | k6 | `src/test/k6` *(planned)* |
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

- `./mvnw verify` without `clean` can pick up stale files left in `target/` by another branch (for example, a feature file that no longer exists, which fails with undefined steps). Use `./mvnw clean verify` after switching branches.
- End-to-end tests use `http://localhost` by default (override with `-De2e.baseUrl=...`, or `-De2e.headless=false` to watch the browser) and read `JOYRIDE_ADMIN_EMAIL`, `JOYRIDE_ADMIN_PASSWORD` and `STRIPE_WEBHOOK_SECRET` from the environment or `projI/.env` (with `JOYRIDE_BACKEND_CLIENT_SECRET` set for Compose). Failing runs save Playwright traces to `target/playwright-traces/`. They do not count towards coverage. Install the browser once:
  `./mvnw -Pe2e test-compile exec:java -Dexec.classpathScope=test -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"`
- Web UI, from `projI/frontend/`: `npm run lint`, `npm run typecheck` and `npm test`. CI does not run them yet *(planned)*.
- Load tests: `k6 run projI/backend/src/test/k6/<script>.js` against a running instance; thresholds encode the SLOs *(planned)*.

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

`ProdProfileIT` checks the `prod` profile, and `DemoDataIT` and `DevDataIT` check the demonstration and development data.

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

## Test coverage of business rules

The specification asks for a kind of test for each rule (see its "Covered by" column). Tag Cucumber scenarios with the rules they check (`@BR11`) and the Jira story. See [BUSINESS-RULES.md](BUSINESS-RULES.md#rule-catalogue).

- The specification asks for Gherkin tags `@BR6`, `@BR9`, `@BR10` and `@BR17`. Scenarios that check these rules have the tag.
- Put rule tags on the scenario, not on the feature. A scenario that covers the same acceptance criterion for a second story also has that story's tag. When removing such a duplicate, link the surviving Test to the second story in Jira.
- BR18 to BR23 and BR26 are not implemented, so they have no scenarios.
- Only tags were checked. This is not an audit of the other kinds of test the specification asks for.

## CI

### `ci.yml` (workflow `CI`)

Do not rename the workflow: `ai-triage.yml` depends on its name.

| Job | What it does | When |
|---|---|---|
| `lint` | `editorconfig-checker` | PRs and pushes to `dev` or `main` |
| `build` | Tests, coverage check, SonarQube quality gate; publishes the `test-reports` artifact even when it fails | PRs and pushes to `dev` or `main` (Sonar only on PRs and `main`) |
| `dependency-check` | OWASP Dependency-Check (`dependency-check-maven`) | PRs and pushes to `dev` or `main` |
| `container-scan` | Builds `projI/backend/Dockerfile` and scans the image with Trivy | PRs and pushes to `dev` or `main` |
| `xray-script-test` | Tests of the Xray import script | PRs and pushes to `dev` or `main` |
| `xray-import` | Cucumber results into Xray; only warns when Xray or Jira are down | Pushes to `dev` or `main` (a manual run is a dry run) |
| `e2e` | Playwright against Docker Compose; publishes `e2e-reports` (Failsafe reports and failure traces) | PRs and pushes to `dev` or `main`, and manual runs |
| `publish-images` | Builds and pushes `backend`, `frontend` and `keycloak` images to GHCR (`sha-<commit>`, `latest`) | Pushes to `main` after all quality and security checks pass |

### Delivery and runner workflows

| Workflow | What it does | When |
|---|---|---|
| `cd.yml` | Checks `<head_sha>` matches `origin/main`, syncs `~/joyride`, backs up PostgreSQL (`~/backups/`), pulls the `sha-<commit>` images from GHCR, updates `IMAGE_TAG` in `.env`, deploys and recreates `proxy`, checks `keycloak-init` and service health, and removes old `sha-*` tags (keeping the last 2 for rollback) | After `CI` succeeds on a push to `main` (self-hosted runner `joyride-vm`) |
| `runner-test.yml` | Prints `whoami`, Docker/Compose versions and checks that `~/joyride/projI/deploy/.env` exists | Manual (`workflow_dispatch`, self-hosted runner `joyride-vm`) |

Neither checked-in workflow triggers on `pull_request`, though GitHub does not prevent a branch pushed by a collaborator with write access from targeting `joyride-vm`; see [SECURITY.md](SECURITY.md#self-hosted-runner-and-continuous-deployment) and [`projI/deploy/README.md`](../projI/deploy/README.md#continuous-deployment) for setup and rollback.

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
