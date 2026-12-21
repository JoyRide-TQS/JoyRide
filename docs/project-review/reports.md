# Corrections to the reports

Text to correct in the Product Specification, the Quality Manual and the documentation. Index: [README.md](README.md).

## REV-13 The documents follow the old Product Specification

**Report, Medium.**

The repository had an old Product Specification, with empty limitations and references and the old rules. The current one replaced it in `docs/` with this review. Still open:

- Both versions say "v2026-11-03", so the version does not tell them apart.
- [BUSINESS-RULES.md](../BUSINESS-RULES.md) and [OBSERVABILITY.md](../OBSERVABILITY.md) cite that version and were written from the old text, so people and agents still follow it.
- The Quality Manual's edits of 17 December to T7 and D5 were not committed when this review was made.

- **Recommendation:** give the specification a new version date. After [REV-14](#rev-14-the-specifications-rules-were-renumbered) is settled, update both documents from it. Commit the Quality Manual with the corrections of [REV-16](#rev-16-quality-manual-statements-to-correct).
- **Follow-up ticket:** "Update the repository's documents from the current Product Specification" (SCRUM-469)

## REV-14 The specification's rules were renumbered

**Report, High.**

The new specification removed six rules and gave their numbers to others. From BR18 on, the same number means another rule in the code, the tests, the Gherkin tags, Xray and the Quality Manual (which says "BR1–BR34"). For example, BR28 is now the unique licence number, and `@BR28` tags the problem reports.

| Specification | BR18 | BR19 | BR20 | BR21 | BR22 | BR23 | BR24 | BR25 | BR26 | BR27 | BR28 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Repository | BR23 | BR24 | BR25 | BR27 | BR28 | BR29 | BR30 | BR31 | BR32 | BR33 | BR34 |

The specification's "Covered by" column still has the old tags: its BR22, for example, says "Gherkin @BR28".

- **Recommendation:** put the old numbers back in the specification and mark the removed rules as "out of scope". It changes one table, instead of the code, the tests and the history in Xray. Never use a rule's number again.
- **Follow-up ticket:** "Restore the rule numbers in the Product Specification" (SCRUM-469)

Then update [Open differences](../BUSINESS-RULES.md#open-differences): BR13, BR28 and BR29 now agree with the code, and BR7 has a new one ([REV-05](product.md#rev-05-the-default-minimum-energy-level-is-30-not-20)).

## REV-15 The specification's architecture and deployment are outdated

**Report, Medium.** Sections 3.1, 4.1, 4.3 and 4.4.

| The specification says | What exists |
|---|---|
| Staging on port 8081, promotion to production | One environment. "Known limitations" says there is no staging |
| RabbitMQ and the simulator are deployed; CI publishes the simulator's image | Only in the local stack ([REV-01](product.md#rev-01-electric-vehicles-cannot-be-assigned-on-the-deployed-platform)) |
| Production on `http://localhost` | `https://deti-tqs-11.ua.pt` |
| Only nginx publishes a port | True when deployed. The local stack also publishes the database, the backend, RabbitMQ and Prometheus, among others |
| Spring Boot 3, PostgreSQL 16, RabbitMQ 3, nginx 1.27 | Spring Boot 4.1, PostgreSQL 17, RabbitMQ 4.4, nginx 1.30 |
| Loki, Alloy and Swagger UI are not listed | They are deployed |
| Webhook at `/api/payments/webhook` | `/api/v1/payments/webhook` |
| `TelemetryIngestionPort` with `updateVehicle` and `reportFault` | `TelemetryPort` with `record` |
| Topics `joyride/vehicles/{vehicleId}/...` | `fleet/{fleetId}/vehicles/{vehicleId}/...` |
| `joyride.telemetry.adapter=shared` chooses the simulator | No such property |
| A shared JSON schema checked on both sides | None; the contract is in `projI/simulator/README.md` |
| Stripe charges deposits and overtime | Only payments and refunds |
| Grafana alerts notify the team | They notify no one, as "Known limitations" says |
| "Check-in" and "End of use" flows, with `/rentals` endpoints | They do not exist ([REV-04](product.md#rev-04-kart-rentals-and-payment-in-person-do-not-exist)) |
| End-to-end tests do not run on every build (C5) | They run on every pull request |
| The data model has `password_hash` in User | Keycloak keeps the passwords; the database has none |
| The data model links a trip to one itinerary | `itinerary_trip`: a trip can be in many |
| Not in the data model | `refund`, `notification`, `problem_report`, `company_rules`, `component_outage`, `driver_licence_category` |

- **Recommendation:** correct the sections from [ARCHITECTURE.md](../../ARCHITECTURE.md) and [DEVELOPMENT.md](../DEVELOPMENT.md). Replace the two rental diagrams with flows that exist, such as booking and paying, and starting a trip.
- **Follow-up ticket:** "Update the architecture and deployment of the Product Specification" (SCRUM-469)

## REV-16 Quality Manual statements to correct

**Report, Medium.**

| Section | The manual says | What exists |
|---|---|---|
| 1, T7 and 5.5 | Pairwise "Done" in the table, "Planned" in 5.5 | When reviewed, no pairwise tests. Tests added and manual corrected by SCRUM-450 ([REV-11](delivery.md#rev-11-planned-tests-do-not-exist)) |
| 1, D5 | "-------" | The legend has no such status: use "Not adopted" |
| 1, T4 and 5.3 | Three end-to-end journeys | Five, with two of the vehicles' telemetry |
| 1, T6 and 5.1 | TDD "Planned", but required for five rules; missed once | For BR13 (SCRUM-60), the rules and their tests are in the same commit (`2f72ba8`), so the history does not show the cycle. BR19 and BR22 were never implemented |
| 1, Q6, 3.4 and 4.2 | Only the backend image is scanned | The simulator's too |
| 4.1 and 4.2 | List of CI jobs | `simulator` is missing. `e2e` now waits only for `lint` |
| 4.2 | The deployed platform has no Swagger UI | It has |
| 4.2 | Deployed automatically since 1 December | The last deployment failed ([REV-09](delivery.md#rev-09-the-last-deployment-failed)) |
| 5.4 | SLO6 is verified by integration tests | They do not measure the time ([REV-11](delivery.md#rev-11-planned-tests-do-not-exist)) |
| 1, AI7 and 6.5 | `ai-triage.yml` only runs once it is on `main` | It is on `main` and runs |
| 5.2 | BR1–BR34 of the specification | The current one has 28 ([REV-14](#rev-14-the-specifications-rules-were-renumbered)) |
| 6.6 | Analysis at the end of the project | Still to write |

Figures of 8 December to update: 24 feature files (it says 23), and 48 of 64 merged pull requests approved (it says 43 of 58).

- **Recommendation:** correct the table and the sections together, with the date of the new check.
- **Follow-up ticket:** "Correct the Quality Manual for the final delivery"

## REV-17 Small corrections

**Report, Low.**

Product Specification:

- "He is currently visiting…" and "Luca goes to the city…" have no city.
- The admin is Armindo, but the text also calls him Ricardo, in the persona and in scenario 6.
- "(Mudar este diagrama)" was left in the "Check-In flow" title, and "(already in your diagram)" in C1.
- C7 cites UC27, which the report does not have. The roadmap ends in an empty "Jira:".
- Booking lifecycle: both arrows to `CONFIRMED` say "pay in person chosen" (one should be the online payment), and the arrow to `EXPIRED` says "Text".
- SLO6 says the booking moves to `PAID`; the state is `CONFIRMED`.
- The Swagger link points to `localhost`, which the reader cannot open.

Repository documents:

- [FEATURES.md](../FEATURES.md), system health: the simulator "joins them when it exists". It exists.
- [TESTING.md](../TESTING.md), load tests: SLO2 needs the simulator "(planned)". It exists; the run does not.
- [SECURITY.md](../SECURITY.md): "only the backend image is scanned". The simulator's is too.

- **Recommendation:** fix them together with [REV-15](#rev-15-the-specifications-architecture-and-deployment-are-outdated) and [REV-16](#rev-16-quality-manual-statements-to-correct).
- **Follow-up ticket:** "Small corrections to the reports and documents" (SCRUM-469)
