# Test guidelines

How to design and write tests. Read it before adding or changing tests. Test levels, commands, coverage, CI and Xray are in [TESTING.md](TESTING.md). Items marked *(planned)* do not exist yet.

**On this page:** [Redundant tests](#avoiding-redundant-tests) · [Few tests, broad coverage](#few-tests-broad-coverage) · [Writing tests](#writing-tests): [every test](#every-test-tp01), [test doubles](#test-doubles-and-mockito-tp02), [Spring](#spring-boot-tests-tp03), [Playwright](#browser-tests-with-playwright-tp04), [Cucumber](#gherkin-and-cucumber-tp05), [AI](#tests-written-with-ai-tp01-tp05)

The [rules that always apply](../AGENTS.md#tests) win over anything here.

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
- Before turning existing scenarios into an outline, check the effect on Xray: an outline is one Test, and a new scenario name [creates a new Test](TESTING.md#creating-missing-tests--createmissingtests).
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
| Pairwise | Several variables make all combinations too many | Every pair of values, in a parameterized test, with the model in `src/test/resources/pairwise/` (PICT's format). Used for BR9 (`TripAssignmentRulesTest`) and BR16 (`CancellationServiceTest`). Check that one refusal does not hide another |

For each behaviour, cover the success case, every distinct reason to refuse it, and who may not do it (no token, wrong role, another company's data).

### Choosing the level

- Follow the test pyramid: many unit tests, fewer integration tests, and few end-to-end tests.
- Test each case at the lowest level that can catch the fault. Cover the combinations of a business rule in unit tests.
- At higher levels, test what only they can show: persistence, transactions, concurrency, security, the API contract and user journeys. One or a few cases are usually enough to show a rule is wired in.
- Gherkin scenarios cover the acceptance criteria, not every combination of values.
- These choices never replace the [integration tests](TESTING.md#test-levels) that persistence, the REST API and adapters need.

### What not to test

- Trivial getters and setters, generated code, the framework or the JDK.
- Private methods directly: test them through the public API.
- A collaborator's behaviour inside a unit test: that is an integration test.

### Checking the coverage

- Start from the specification (black box); then use coverage to find what it missed (white box).
- Use the JaCoCo report to find untested branches, then decide which behaviour is missing. Add a case for the behaviour, not just for the line.
- Check branches, not only lines: every line can run while a condition is never true.
- The [limits](TESTING.md#coverage-and-quality-gate) are a minimum, not the goal. High coverage does not prove that the assertions or the boundaries are right.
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
- Build entities and logged-in users in unit tests with `unit/support/TestEntities` and `TestUsers`, instead of local `ReflectionTestUtils` helpers. Add a missing builder there. (Integration tests use `support/ApiFixtures`.)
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

#### Integration test conventions in this repository

- **Share one API context (`@ApiIntegrationTest`):** annotate API `@SpringBootTest` classes with `@ApiIntegrationTest` (`support/ApiTestConfiguration`, `support/ApiFixtures`, `MutableClock`, `IssuedTokens`, `RecordingPaymentGateway`, reset automatically after each test by `ApiTestResetExtension`). Never add per-class `FixedClock` configurations, `@MockitoBean JwtDecoder`, `@MockitoSpyBean PaymentGatewayPort`, or ad-hoc `@TestPropertySource` overrides that spin up extra Spring contexts and PostgreSQL containers.
- **Default to MockMvc + `@Transactional` rollback:** put `@Transactional` on `*ControllerIT` classes so each test rolls back automatically without manual cleanup. Isolate tests that need real commits, `afterCommit` hooks or multi-threaded concurrency in dedicated `*ConcurrencyIT` or `*TransactionsIT` classes (still using `@ApiIntegrationTest`, cleaning up explicitly in `@AfterEach`).
- **Keep `*ControllerIT` minimal and non-redundant:** verify HTTP routing, JSON contract, `@Valid` errors (grouped in `@ParameterizedTest`), representative error mapping (`400`/`409`/`422`/`502`), ownership (`403`/`404`) and authentication/roles (`401`/`403`). Leave business-rule combinations and boundary matrices to unit tests (`*Test`). Use `@WebMvcTest` when PostgreSQL is not needed (e.g. `CorsIT`, `GlobalExceptionHandlerIT`, `StripeWebhookControllerIT`).
- **Keep `*RepositoryIT` (`@DataJpaTest`) focused on the database:** test custom queries (`@Query`, dynamic filters, ordering), PostgreSQL constraints (`UNIQUE`, `CHECK`, `NOT NULL`, FK cascades), `@MapsId` mappings and row locks (`FOR UPDATE`). Do not write trivial Spring Data `save`/`findById` CRUD tests, and keep one repository/aggregate per file.

### Browser tests with Playwright (TP04)

End-to-end journey tests live in `projI/backend/src/e2e/java/ua/tqs/joyride/e2e` (`*E2EIT.java`), sharing `support/BaseE2EIT`, `support/E2eApiFixtures` and page objects in `pages/`.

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
