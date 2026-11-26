# Testing and CI

Rules here must stay consistent with the QA Manual. Items marked *(planned)* do not exist yet.

**On this page:** [Test levels](#test-levels) · [Redundant tests](#avoiding-redundant-tests) · [Few tests, broad coverage](#few-tests-broad-coverage) · [Writing tests](#writing-tests) · [Quality and exploratory](#quality-gate-failures-and-exploratory-testing) · [Commands](#commands) · [Test doubles](#test-doubles) · [Coverage](#coverage-and-quality-gate) · [Flaky tests](#flaky-tests) · [SLOs](#service-level-objectives) · [Telemetry](#telemetry-tp10-planned) · [Rule coverage](#test-coverage-of-business-rules) · [CI](#ci) · [Cucumber and Xray](#cucumber-and-xray)

The rules that always apply to tests are in [AGENTS.md](../AGENTS.md#tests). Fix failing tests and quality gate issues until the whole suite is green.

## Test levels

Paths are relative to `projI/backend/` unless they start with `projI/`.

| Level | Tools | Location and name |
|---|---|---|
| Unit | JUnit 5, Mockito, AssertJ | `src/test/java`, `*Test.java` |
| Integration | Spring Boot Test, Testcontainers (PostgreSQL), REST Assured | `src/test/java`, `*IT.java` (like `BookingRepositoryIT`) |
| BDD | Cucumber 8 (`cucumber-java`, `cucumber-spring`, `cucumber-junit-platform-engine`) | Features in `src/test/resources/features`, steps in `ua.tqs.joyride.bdd`, runner `CucumberIT` |
| End-to-end | Playwright for Java (`e2e` profile) | `src/e2e/java`, `*E2EIT.java`; none yet *(planned)* |
| Load | k6 | `src/test/k6` *(planned)* |
| Web UI | Vitest, Testing Library, jsdom | `projI/frontend/src/**/*.test.ts(x)`, set up in `vitest.config.ts` and `src/test/` |

Any test that starts a Spring context or Testcontainers is an integration test and must be named `*IT.java`. Surefire runs `*Test.java` without Docker.

## Avoiding redundant tests

- When several cases run the same steps and differ only in data, write one `@ParameterizedTest` instead of copied test methods. Give it a `name` that makes a failing case readable (`"notice {0} -> fee {1} cents"`). Pick the simplest source:

| Source | Use for |
|---|---|
| `@ValueSource` | One simple argument per case |
| `@EnumSource` | States, types or roles from an enum |
| `@CsvSource` | A few related values per case, such as inputs and the expected result |
| `@MethodSource` | Objects or data too complex for the others |

- For a rule with a limit, cover the boundaries in the same parameterized test (for example, 29%, 30% and 31%).
- Keep separate tests when the setup, the action or the assertions differ. Do not add `if` or `switch` to a test to fit different behaviours into it.
- In Cucumber, use a `Scenario Outline` with `Examples` for scenarios that differ only in data, and reuse step definitions.
- Before turning existing scenarios into an outline, check the effect on Xray: an outline is one Test, and a new scenario name [creates a new Test](#creating-missing-tests--createmissingtests).
- Do not repeat the same check at another test level unless it verifies something new, such as persistence, security or the API contract.
- Before adding a test, look for one that already covers the case and extend it.
- Merging tests must keep every case and assertion. Never remove coverage to reduce duplication.

## Few tests, broad coverage

The aim is the **smallest set of tests that would catch every relevant fault**, not the lowest number of tests. Each test or case must have its own reason to fail.

### Choosing the cases

| Technique | Use it when | Cases to write |
|---|---|---|
| Equivalence partitioning | Many inputs behave the same way | One from each valid and invalid group, not several from the same group |
| Boundary values | A rule has a limit | Just below, at and just above it, using the boundaries in [BUSINESS-RULES.md](BUSINESS-RULES.md#rule-catalogue) |
| Decision table | The result depends on a combination of conditions | One per combination that changes the result |
| State transitions | Something has a lifecycle | Every allowed transition, and the refused ones the rules name |
| Pairwise | Several variables make all combinations too many | Every pair of values. The QA Manual plans it for BR9 and BR16, with PICT and parameterized tests *(planned)* |

For each behaviour, cover the success case, every distinct reason to refuse it, and who may not do it (no token, wrong role, another company's data).

### Choosing the level

- Follow the test pyramid: many unit tests, fewer integration tests, and few end-to-end tests.
- Test each case at the lowest level that can catch the fault. Cover the combinations of a business rule in unit tests.
- At higher levels, test what only they can show: persistence, transactions, concurrency, security, the API contract and user journeys. One or a few cases are usually enough to show a rule is wired in.
- Gherkin scenarios cover the acceptance criteria, not every combination of values.
- These choices never replace the [integration tests](#test-levels) that persistence, the REST API and adapters need.

### What not to test

- Trivial getters and setters, generated code, the framework or the JDK.
- Private methods directly: test them through the public API.
- A collaborator's behaviour inside a unit test: that is an integration test.

### Checking the coverage

- Start from the specification (black box); then use coverage to find what it missed (white box).
- Use the JaCoCo report to find untested branches, then decide which behaviour is missing. Add a case for the behaviour, not just for the line.
- Check branches, not only lines: every line can run while a condition is never true.
- The [limits](#coverage-and-quality-gate) are a minimum, not the goal. High coverage does not prove that the assertions or the boundaries are right.
- Before opening a pull request, check that every acceptance criterion and rule you changed has a test that would fail without the change.

## Writing tests

The `TP` references are the TQS lectures these rules come from.

### Every test (TP01)

- **Expected values come from the specification**, not from the code. Write them as literals, never as production constants. A test copied from the code only confirms the code, bugs included.
- Arrange, act, assert: one behaviour and one act per test. The method name or `@DisplayName` states the rule.
- Assert precisely: the exact value or state, and the specific exception type, never `Exception`. Add a message, or AssertJ's `as(...)`, where the failure would not explain itself.
- Check observable behaviour (results, state, errors and calls to external systems), not implementation details.
- F.I.R.S.T.: fast, independent (any order), repeatable, self-validating, and written with or before the code.
- Time, randomness and generated ids are injected: a fixed `Clock`, a seeded `Random`. Never the system time in a time-dependent rule.
- Every bug fix starts with a failing test.
- For BR5, BR8, BR13, BR19 and BR22, use TDD: commit the failing test before the code that makes it pass.

| Test smell | Example |
|---|---|
| Tautology | Comparing the code with itself |
| Cannot fail | `assertNotNull` on a primitive; no assertion about the rule |
| Oracle from production | The expected value is a constant of the class under test |
| Hidden dependency | `now()`, `new Random()`, `Thread.sleep`, shared static state, order of tests |
| Logic in the test | An `if` or loop that can skip every assertion |
| Assertion roulette | Many assertions without messages, mixed with state changes |

### Test doubles and Mockito (TP02)

- Double what gets in the way: time, network, database, money, messages, randomness, or states you cannot produce on demand (a timeout, a 500). Keep value objects, entities and fast, deterministic code real.
- **Stub queries, verify commands.** For a query, assert the outcome. For a command (a refund, a notification), verify the call.
- Verify with literal arguments and the exact count. Loose matchers (`any()`) and `atLeastOnce()` hide a wrong amount or a double charge. Use them only when a value cannot be predicted, and an `ArgumentCaptor` to check a value built inside the code.
- Verify order only when a rule promises it.
- Keep Mockito's strict stubs: remove an unused stub instead of using `lenient()`.
- A stub answers only what the real collaborator could answer. Avoid mocks that return mocks, and tests that only exercise the mock.
- Don't mock what you don't own: double our port, and test its adapter in an integration test.
- A double is an assumption: an integration test must check it.
- When a verification fails, check the expectation against the rule before changing either. Never loosen it just to pass.

### Spring Boot tests (TP03)

Use the narrowest context that can answer the question.

| Question | Test |
|---|---|
| Logic of one class | Plain JUnit and Mockito, no Spring |
| Queries and constraints | `@DataJpaTest`, on the real PostgreSQL (Testcontainers) |
| Routes, JSON, status codes, error mapping | `@WebMvcTest`, with `@MockitoBean` for services |
| Wiring and a whole scenario (few of these) | `@SpringBootTest`, with MockMvc, or REST Assured on a random port |

- All the Spring tests above are named `*IT`, by this project's rule, including slices (the lecture's examples name some `*Test`).
- Do not use an embedded database: H2 is not PostgreSQL.
- In `@DataJpaTest`, call `flush()` so the SQL runs before the rollback.
- With a real server (random port), `@Transactional` on the test does not undo what the server committed: clean the data explicitly.
- Every different set of mocks, properties or profiles starts another context. Use `@DirtiesContext` rarely.
- Use the Spring Boot 4 test API (`@MockitoBean`, not `@MockBean`). Check that examples and AI answers are for Boot 4.

### Browser tests with Playwright (TP04)

There are no end-to-end tests yet *(planned)*.

- One test per user journey or acceptance criterion. If no defect would be caught only by it, move it down the pyramid.
- Arrange the data through the API or a repository; act and assert through the UI. Each test arranges its own data, in a new browser context.
- Locators, in order of preference: role, label or visible text; then test id; CSS or XPath last. Do not pick by position (`first()`, `nth()`) to silence an ambiguous locator.
- Use Playwright's retrying assertions (`assertThat(locator)`), with exact claims. Never `Thread.sleep` or `waitForTimeout`; a longer timeout is local and explained.
- Page objects hold locators and user actions, not assertions.
- Review recorded or generated tests like any other.

### Gherkin and Cucumber (TP05)

- Agree on the scenarios from the acceptance criteria before the code. Use TDD underneath.
- One rule per `Rule` block where it helps, and one example per scenario.
- Declarative, in the words of the domain: what happens, not clicks and fields.
- Set up its own context, have one `When`, and check a specific, observable `Then` that a wrong implementation cannot pass.
- Keep an open question as a comment: what is not specified is not tested yet.
- Step definitions are thin and reused; avoid near-identical steps. Never keep scenario state in static fields.
- Use one language for all feature files.
- **Never change a feature or step just to make the build pass.** Specifications change only after human review.

### Tests written with AI (TP01, TP05)

The person owns the expected results. List the rules, cases and expected values first; AI may draft the code. Audit each test before keeping it:

- Which rule does it check, and does its name say so?
- Could it fail? Where does the expected value come from?
- Does it contradict the rules, or miss a boundary or error path?
- Is it deterministic and independent, and does a failure say why?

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

## Telemetry (TP10) *(planned)*

Custom metrics and traces do not exist yet. When they are added:

- **Telemetry is behaviour: test it.** Check that the expected counter, timer or observation is recorded with its tags (for example with `SimpleMeterRegistry` and `TestObservationRegistry`), so that a refactoring cannot silently break a dashboard or alert.
- Metric names and tags are a contract with dashboards and alerts: change them together.
- Metric tags take only a few possible values. Ids of users, bookings or requests go in logs and spans, never in metric tags.
- Judge latency by percentiles, not averages, and do not average percentiles across instances.
- Define each SLO as a ratio of good events over a time window, and agree it with the Product Owner. k6 thresholds encode the SLOs.
- Liveness checks never depend on other services; readiness says whether the application can serve traffic.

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
| `dependency-check` | OWASP Dependency-Check (`dependency-check-maven`) | PRs and pushes to `dev` or `main` |
| `container-scan` | Builds `projI/backend/Dockerfile` and scans the image with Trivy | PRs and pushes to `dev` or `main` |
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
