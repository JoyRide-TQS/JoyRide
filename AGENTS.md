# AGENTS.md

JoyRide is a light-mobility fleet-as-a-service platform.
Rules here must stay consistent with the QA Manual in `docs/`.

## Repository structure
```
.
├── AGENTS.md            # this file: instructions for AI agents
├── CONTRIBUTING.md      # contributor guidelines (commit convention, review)
├── README.md            # abstract, team, project bookmarks
├── .editorconfig        # shared formatting rules
├── docs/                # reports (QA Manual, Product Specification) and AI policy
└── projI/
    ├── backend/         # Spring Boot API (Java 21, Maven wrapper)
    │   ├── mvnw
    │   ├── pom.xml
    │   └── src/
    │       ├── main/java/          # application code
    │       ├── main/resources/     # application.yml, Flyway migrations
    │       └── test/
    │           ├── java/           # unit (*Test.java) and integration (*IT.java) tests
    │           ├── resources/features/  # Gherkin scenarios (Cucumber)
    │           └── k6/             # load test scripts
    └── frontend/        # web UI (stack to be defined)
```
- Run every Maven command from `projI/backend/`, where the wrapper lives; there is no Maven project at the repo root.
- The fleet telemetry simulator will live in `projI/simulator/`, in its own container.

## Tech stack and tools
- Backend: Spring Boot 4.1.x, Java 21, Maven (wrapper), Spring Data JPA, PostgreSQL, Bean Validation.
- API docs: springdoc-openapi (OpenAPI 3 + Swagger UI).
- Unit tests: JUnit 5, Mockito, AssertJ.
- Integration tests: Spring Boot Test, Testcontainers (PostgreSQL), REST Assured.
- BDD: Cucumber 8 (`cucumber-java`, `cucumber-spring`, `cucumber-junit-platform-engine`).
- End-to-end tests: Playwright for Java.
- Load tests: k6 (scripts in `projI/backend/src/test/k6/`).
- Coverage: JaCoCo (`jacoco-maven-plugin`); its XML report feeds SonarQube.
- Static analysis and quality gate: SonarQube (`sonar-maven-plugin`).
- Dependency scanning: Dependabot.
- Formatting: `.editorconfig` (4 spaces for Java, 2 for XML/YAML/JSON/Markdown, LF, UTF-8).

## Dev environment tips
- Use the Maven wrapper (`./mvnw`), never a globally installed Maven; JDK 21 is required.
- Run `docker compose up -d` from the repo root to start the database, broker and simulator locally.
- Run `./mvnw spring-boot:run` inside `projI/backend/` to start the API; Swagger UI is at `http://localhost:8080/swagger-ui.html`.
- Integration tests use Testcontainers, so Docker must be running before you run them.
- Configuration goes in `application.yml` profiles (`dev`, `test`, `prod`); never hardcode URLs, ports or credentials.
- The platform reads telemetry only through the telemetry port/adapter. Never call the simulator directly from business logic; it must be replaceable by another simulator without changing the domain code.

## Code style
- Layering: `controller` → `service` → `repository`. Controllers hold no business logic; business rules live in `service`.
- Use DTOs at the API boundary; never expose JPA entities in REST responses.
- Constructor injection only; no field `@Autowired`.
- REST endpoints are resource-oriented and versioned: `/api/v1/vehicles`, `/api/v1/hubs/{id}/vehicles`. No verbs in paths.
- Return proper HTTP status codes and handle errors in a single `@RestControllerAdvice`.
- Prefer small, intention-revealing methods; follow the SonarQube rules and fix issues on new code.

## Testing instructions
- Find the CI plan in `.github/workflows/`.
- Run `./mvnw test` for unit tests only (Surefire, `*Test.java`, fast, no Docker).
- Run `./mvnw verify` for unit plus integration tests (Failsafe, `*IT.java`, e.g. `BookingRepositoryIT`), the JaCoCo report and the JaCoCo coverage check.
- To run a single test: `./mvnw test -Dtest=BookingServiceTest#shouldRejectBookingWhenBatteryLow`.
- Run end-to-end tests with `./mvnw verify -Pe2e`. They are not part of the default build.
- Run a load test with `k6 run projI/backend/src/test/k6/<script>.js` against a running instance; thresholds encode the SLOs.
- Business rules get unit tests. Persistence, REST API, simulator and payment adapters get integration tests.
- Acceptance criteria of core stories are Gherkin scenarios in `projI/backend/src/test/resources/features/`, automated with Cucumber. Keep the scenario text aligned with the Jira story.
- Fix any failing test or quality gate issue until the whole suite is green.
- Add or update tests for the code you change, even if nobody asked.
- Never delete, skip (`@Disabled`) or weaken an existing test, and never lower coverage limits, to make the build pass.
- Use synthetic test data only; no real names, emails or personal data.

## Coverage and quality gate
- JaCoCo merges unit and integration coverage into one report: `projI/backend/target/site/jacoco-merged/index.html` (HTML) and `jacoco.xml` (read by SonarQube).
- `./mvnw verify` fails when coverage drops below the limits in `pom.xml`: 80% line coverage overall; 90% line and 80% branch coverage in the `service` package.
- SonarQube analysis: `./mvnw verify org.sonarsource.scanner.maven:sonar-maven-plugin:sonar -Dsonar.qualitygate.wait=true` (needs `SONAR_TOKEN` in the environment; never commit the token).
- The quality gate on new code (coverage, reliability, security, hotspots reviewed) must pass; CI blocks the merge otherwise.

## Definition of done
- Acceptance criteria of the story are met and covered by the tests listed above.
- CI is green: tests, JaCoCo coverage check and SonarQube quality gate pass.
- API changes are reflected in the OpenAPI documentation.
- The pull request is reviewed and approved by a human teammate.

## PR instructions
- One branch per Jira story: `<JIRA-KEY>-<short-description>` (e.g. `JR-12-book-vehicle`).
- Commit messages and PR titles follow the commit convention in [`CONTRIBUTING.md`](CONTRIBUTING.md): `<type>(<JIRA-KEY>): <short summary>`, e.g. `feat(JR-12): add booking endpoint`.
- Always run `./mvnw verify` before committing.
- Never push to `main`; every change goes through a pull request.
- Fill in the pull request template, including whether the change was produced by an AI agent.

## Rules for AI agents
- Agents never merge and never approve pull requests; a human approval decides the merge.
- Never put secrets, credentials, tokens or personal data in code, prompts, logs or test fixtures.
- Do not invent business rules. If a requirement is unclear, ask instead of guessing.
- Keep changes scoped to the story; do not refactor unrelated code in the same pull request.
