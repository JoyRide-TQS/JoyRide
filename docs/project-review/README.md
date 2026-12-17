# Project review spec

| | |
|---|---|
| **Status** | **Open / Ready for Review** |
| Story | SCRUM-441 |
| Reviewed on | 2026-12-17, `dev` at `33c7473` |
| Reference reports | Product Specification report, the team's current copy, committed to `docs/` with this review ([REV-13](reports.md#rev-13-the-documents-follow-the-old-product-specification)); Quality Manual v2026-12-08, with its edits of 17 December |
| Approved by | *(a teammate who is not the author)* |

What works, what is missing and what needs a fix, compared with the two reports. This page is the index: to fix one finding, read only its entry.

| File | What it has |
|---|---|
| [coverage.md](coverage.md) | Every rule, SLO, requirement, constraint and practice of the reports, with its result |
| [product.md](product.md) | Findings in the product: bugs and differences from the rules (REV-01 to REV-08) |
| [delivery.md](delivery.md) | Findings in deployment, security and tests (REV-09 to REV-12) |
| [reports.md](reports.md) | Corrections to the reports and the documentation (REV-13 to REV-17) |

## Conclusion

The core works: accounts, fleet, trips, bookings, itineraries, online payments, refunds, maintenance and dashboards follow the specification, and CI is green. Four findings should be settled before the final delivery:

- the last deployment of `main` failed (REV-09);
- on the deployed platform, electric and hybrid vehicles can never be assigned to a trip (REV-01);
- a payment already started keeps its old amount when seats are added (REV-02);
- the specification still promises kart rentals and payment in person, which do not exist (REV-04).

## Findings

Severity: **High** breaks a main flow or a promise of the reports; **Medium** is wrong in some cases, or leaves a risk open; **Low** is wording, convention or an unlikely case.

Kind: **Bug** (the code is wrong), **Difference** (code and report disagree: the Product Owner decides), **Gap** (missing), **Report** (the text is wrong).

| ID | Finding | Kind | Severity | Evidence |
|---|---|---|---|---|
| [REV-01](product.md#rev-01-electric-vehicles-cannot-be-assigned-on-the-deployed-platform) | Electric vehicles cannot be assigned on the deployed platform | Bug | High | Code and configuration |
| [REV-02](product.md#rev-02-a-started-payment-keeps-its-old-amount-when-seats-are-added) | A started payment keeps its old amount when seats are added | Bug | High | Reproduced in a test |
| [REV-03](product.md#rev-03-trips-of-a-deactivated-company-can-still-be-booked) | Trips of a deactivated company can still be booked | Gap | Medium | Code |
| [REV-04](product.md#rev-04-kart-rentals-and-payment-in-person-do-not-exist) | Kart rentals and payment in person do not exist | Gap | High | Code |
| [REV-05](product.md#rev-05-the-default-minimum-energy-level-is-30-not-20) | The default minimum energy level is 30%, not 20% | Difference | Medium | Code |
| [REV-06](product.md#rev-06-two-companies-can-register-the-same-licence-number) | Two companies can register the same licence number | Difference | Medium | Code and database |
| [REV-07](product.md#rev-07-texts-always-say-15-minutes-to-pay) | Texts always say 15 minutes to pay | Bug | Low | Code |
| [REV-08](product.md#rev-08-a-payment-confirmed-while-the-trip-starts-may-be-lost) | A payment confirmed while the trip starts may be lost | Bug | Medium | Suspected, not reproduced |
| [REV-09](delivery.md#rev-09-the-last-deployment-failed) | The last deployment failed | Bug | High | CD run |
| [REV-10](delivery.md#rev-10-web-ui-and-keycloak-images-are-not-checked) | Web UI and Keycloak images are not checked | Gap | Medium | CI and `npm audit` |
| [REV-11](delivery.md#rev-11-planned-tests-do-not-exist) | Accessibility, pairwise, SLO2 and SLO6 checks do not exist | Gap | Medium | Code and CI |
| [REV-12](delivery.md#rev-12-nine-operator-controllers-have-no-role-check) | Nine operator controllers have no role check on the endpoint | Difference | Low | Code |
| [REV-13](reports.md#rev-13-the-documents-follow-the-old-product-specification) | The documents follow the old Product Specification | Report | Medium | Both versions |
| [REV-14](reports.md#rev-14-the-specifications-rules-were-renumbered) | The specification's rules were renumbered | Report | High | Both versions |
| [REV-15](reports.md#rev-15-the-specifications-architecture-and-deployment-are-outdated) | The specification's architecture and deployment are outdated | Report | Medium | Code |
| [REV-16](reports.md#rev-16-quality-manual-statements-to-correct) | Quality Manual statements to correct | Report | Medium | Code and CI |
| [REV-17](reports.md#rev-17-small-corrections) | Small corrections to the reports and documents | Report | Low | Both files |

## Follow-up tickets

One ticket for each finding, with the title and the recommendation of its entry. Proposed order:

1. **Before the delivery:** REV-09, REV-01, REV-02 and REV-14, then REV-13.
2. **Product Owner decisions:** REV-03, REV-04, REV-05 and REV-06. No code changes until they are decided.
3. **Next:** REV-08, REV-10, REV-11, REV-15 and REV-16.
4. **When there is time:** REV-07, REV-12 and REV-17.

Write the ticket's key in the finding's entry once it exists.

## How the review was done

- Both reports were read in full, with the lifecycle, data model, architecture and flow diagrams, and compared with the code, the migrations, the Compose files and the workflows.
- Run during the review: the web UI's lint, type check and 94 unit tests (all pass), `npm audit`, and one temporary test for REV-02, not kept.
- Taken from CI, not run again: backend and simulator tests, coverage, Trivy, Dependency-Check and the five end-to-end journeys (pull request #71, green).
- **Not checked:** the k6 load tests were not run again, the web UI was not explored by hand, and the mock-ups, the API screenshots and Jira were not reviewed. The deployed platform was only checked to answer.
