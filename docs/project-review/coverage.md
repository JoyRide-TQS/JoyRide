# Coverage of the reports

Result of each item of the reports. Index and severities: [README.md](README.md).

**OK**: works as the report says. **Partial**: works, with the finding noted. **Missing**: not there.

## Business rules

The specification's current numbers, with the number the repository uses (code, tests, tags and [BUSINESS-RULES.md](../BUSINESS-RULES.md)). They differ from BR18 on: see [REV-14](reports.md#rev-14-the-specifications-rules-were-renumbered).

| Specification | Repository | Rule | Result |
|---|---|---|---|
| BR1 | BR1 | Minimum age of 18 | OK |
| BR2 | BR2 | Unique email | OK, kept by Keycloak |
| BR3 | BR3 | Only the operator's own company | OK; role check in [REV-12](delivery.md#rev-12-nine-operator-controllers-have-no-role-check) |
| BR4 | BR4 | Hub capacity | OK |
| BR5 | BR5 | Vehicle states | Partial: a trip also starts from available, and a vehicle with other trips goes back to reserved ([open difference](../BUSINESS-RULES.md#open-differences)) |
| BR6 | BR6 | Trip capacity within the vehicle's seats | OK |
| BR7 | BR7 | Available vehicle with enough energy | Partial: [REV-01](product.md#rev-01-electric-vehicles-cannot-be-assigned-on-the-deployed-platform), [REV-05](product.md#rev-05-the-default-minimum-energy-level-is-30-not-20) |
| BR8 | BR8 | No overlapping assignments | OK |
| BR9 | BR9 | Valid licence of the right category | OK; pairwise tests added by SCRUM-450 ([REV-11](delivery.md#rev-11-planned-tests-do-not-exist)) |
| BR10 | BR10 | Capacity not below the seats booked | OK |
| BR11 | BR11 | Never oversold | OK |
| BR12 | BR12 | Booking cutoff | OK |
| BR13 | BR13 | Itinerary gap, 10 trips, 5 days | OK: the specification now has the 5 days, so this is no longer an open difference |
| BR14 | BR14 | Itinerary booked all at once | OK |
| BR15 | BR15 | Time to pay | OK; texts in [REV-07](product.md#rev-07-texts-always-say-15-minutes-to-pay) |
| BR16 | BR16 | Refund by time before the trip | OK; pairwise tests added by SCRUM-450 ([REV-11](delivery.md#rev-11-planned-tests-do-not-exist)) |
| BR17 | BR17 | Full refund when the operator cancels | OK |
| BR18 | BR23 | Damage withheld from a deposit | Missing: [REV-04](product.md#rev-04-kart-rentals-and-payment-in-person-do-not-exist) |
| BR19 | BR24 | Confirmed only after Stripe reports success | Partial: [REV-02](product.md#rev-02-a-started-payment-keeps-its-old-amount-when-seats-are-added), [REV-08](product.md#rev-08-a-payment-confirmed-while-the-trip-starts-may-be-lost) |
| BR20 | BR25 | Payment split by company | OK |
| BR21 | BR27 | Refund within the amount paid | OK |
| BR22 | BR28 | Who reports a problem | OK: the specification now says completed bookings only. Opening a ticket puts the vehicle under maintenance; the report alone opens none |
| BR23 | BR29 | SLA by priority | OK: the specification no longer asks for a technician of the company |
| BR24 | BR30 | SLA met, vehicle released | OK |
| BR25 | BR31 | Valid rules of use, new bookings only | OK |
| BR26 | BR32 | Revenue by day in Lisbon time | OK |
| BR27 | BR33 | Seats per person | OK |
| BR28 | BR34 | Unique licence number | Partial: [REV-06](product.md#rev-06-two-companies-can-register-the-same-licence-number) |
| Removed | BR18 to BR22, BR26 | Kart rentals and cash payments | Missing in the code, and no longer in the rules: [REV-04](product.md#rev-04-kart-rentals-and-payment-in-person-do-not-exist) |

## Lifecycles

| Diagram | Result |
|---|---|
| Trip | Partial: the diagram says trips start and end "manual or auto"; the code only does it by hand |
| Booking | Partial: same states; two labels of the diagram are wrong ([REV-17](reports.md#rev-17-small-corrections)) |
| Vehicle | Partial: see BR5. "Immediate rental" does not exist ([REV-04](product.md#rev-04-kart-rentals-and-payment-in-person-do-not-exist)) |
| Maintenance ticket | Partial: no reassignment, as there are no technicians (a known limitation of the specification). The code also allows assigned back to open and closing as not repairable |

## Scenarios

| Scenario | Result |
|---|---|
| 1. Planning the day | OK |
| 2. Change of plans | OK |
| 3. Setting up the week | OK locally; not with electric vehicles on the deployed platform ([REV-01](product.md#rev-01-electric-vehicles-cannot-be-assigned-on-the-deployed-platform)) |
| 4. Vehicle breakdown | OK, with "assigned" as a state only |
| 5. Adding a new company | OK |
| 6. Managing access | OK |

## SLOs

| SLO | Objective | Result |
|---|---|---|
| SLO1 | Booking under 500 ms | OK: k6 script and alert (*) |
| SLO2 | Telemetry lag under 5 s at 10 readings/s | Partial: metric and alert, but no run at that rate, and no telemetry when deployed ([REV-11](delivery.md#rev-11-planned-tests-do-not-exist), [REV-01](product.md#rev-01-electric-vehicles-cannot-be-assigned-on-the-deployed-platform)) |
| SLO3 | Search under 300 ms | OK: k6 script and alert (*) |
| SLO4 | Booking flow errors under 1% | OK: k6 script and alert (*) |
| SLO5 | No overbooking | OK: k6 script and integration tests (*) |
| SLO6 | Paid within 3 s of the webhook, 95% | Missing: no metric and no timed test ([REV-11](delivery.md#rev-11-planned-tests-do-not-exist)) |
| SLO7 | 99% weekly uptime | Partial: the alert measures Prometheus' scrape, not `/actuator/health` ([OBSERVABILITY.md](../OBSERVABILITY.md)) |
| SLO8 | Operator dashboard under 800 ms | OK: k6 script and alert (*) |
| SLO9 | Unauthorized access refused | OK: integration tests |
| SLO10 | New code coverage of 80% | OK: quality gate in CI |
| SLO11 | No high or critical CVEs | Partial: [REV-10](delivery.md#rev-10-web-ui-and-keycloak-images-are-not-checked) |

(*) The Quality Manual reports that every k6 threshold passed (pull request #63). Not run again in this review.

## Non-functional requirements

| ID | Result |
|---|---|
| NFR1, NFR3, NFR5, NFR6 | OK |
| NFR2 (telemetry) | Partial: works locally, not on the deployed platform ([REV-01](product.md#rev-01-electric-vehicles-cannot-be-assigned-on-the-deployed-platform)) |
| NFR4 (availability, health page) | Partial: the page works and the platform answers, but the last deployment failed ([REV-09](delivery.md#rev-09-the-last-deployment-failed)) |
| NFR7 (the gate blocks merges) | Partial: CI fails, but GitHub does not block the merge (no branch protection on the current plan) |
| NFR8 (dependencies) | Partial: [REV-10](delivery.md#rev-10-web-ui-and-keycloak-images-are-not-checked) |
| NFR9 (accessibility) | Missing as a check: [REV-11](delivery.md#rev-11-planned-tests-do-not-exist) |
| NFR10 (deploys with representative data) | Partial: deploys with no data, and the last deployment failed ([REV-09](delivery.md#rev-09-the-last-deployment-failed)) |

## Constraints

| ID | Result |
|---|---|
| C1, C2, C3, C4, C6, C8 | OK |
| C5 (tests from containers; E2E not on every build) | Partial: the end-to-end tests run on every pull request. Agree on one and correct the text ([REV-15](reports.md#rev-15-the-specifications-architecture-and-deployment-are-outdated)) |
| C7 (rules of use as data) | OK; it cites UC27, which is not in the report ([REV-17](reports.md#rev-17-small-corrections)) |

## Practices of the Quality Manual

| Practices | Status in the manual | Result |
|---|---|---|
| PM1 to PM5 | Done | Not checked: they live in Jira and Xray |
| T1, T2, T3, T5, T10 | Done | OK |
| T4 (end-to-end) | Done | OK: five journeys, not three ([REV-16](reports.md#rev-16-quality-manual-statements-to-correct)) |
| T6 (TDD) | Planned | Partial: the order shows in SCRUM-56 and SCRUM-70, not in SCRUM-60 ([REV-16](reports.md#rev-16-quality-manual-statements-to-correct)) |
| T7 (pairwise) | Done | Wrong when reviewed; added by SCRUM-450 ([REV-11](delivery.md#rev-11-planned-tests-do-not-exist)) |
| T8 (accessibility) | Planned | Missing ([REV-11](delivery.md#rev-11-planned-tests-do-not-exist)) |
| T9, D5 | Not adopted / "-------" | D5 needs a status ([REV-16](reports.md#rev-16-quality-manual-statements-to-correct)) |
| Q1, Q3, Q5 | Done | OK |
| Q2, D1 | Partial | OK: `main` and `dev` are still not protected |
| Q4 (code review) | Partial | OK: now 48 of 64 merged pull requests have an approval |
| Q6 (image scanning) | Done | Partial: [REV-10](delivery.md#rev-10-web-ui-and-keycloak-images-are-not-checked) |
| D2, D3 | Done | OK |
| D4 (continuous delivery) | Partial | Partial: [REV-09](delivery.md#rev-09-the-last-deployment-failed) |
| D6 (observability) | Partial | OK as described |
| AI1 to AI4 | Done | AI1 to AI3 OK. AI4: the manual's two examples were not checked again |
| AI5 (critical analysis) | Planned | Still to write (section 6.6) |
| AI6 (several agents) | Partial | OK as described |
| AI7 (agents in CI) | Partial | OK: `ai-triage.yml` now runs ([REV-16](reports.md#rev-16-quality-manual-statements-to-correct)) |
