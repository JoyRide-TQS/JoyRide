# Delivery, security and test findings

Index: [README.md](README.md).

## REV-09 The last deployment failed

**Bug, High.** D4, NFR4, NFR10.

The CD run of 15 December ([49544014776](https://github.com/JoyRide-TQS/JoyRide/actions/runs/49544014776)), of the third release, failed: "container joyride-keycloak-1 is unhealthy", one minute after Keycloak started. `keycloak-init` did not run, nor did the steps after it. The two deployments before it passed, and nothing was deployed since.

On 17 December the platform answered: the home page and Keycloak's public configuration gave 200, and the API asked for a token. Which version of each container is running was not checked.

Steps: open the run above, step "Pull images, persist IMAGE_TAG and deploy stack", last lines.

- **Where:** `.github/workflows/cd.yml`, `projI/deploy/docker-compose.yml`
- **Cause:** not known. The health check allows for a longer start than one minute, so a slow start alone does not explain it. Keycloak's log on the VM is needed.
- **Recommendation:** read that log, fix the cause and deploy again. Make CD print the logs of unhealthy containers when it fails. Load representative synthetic data, which NFR10 asks for.
- **Follow-up ticket:** "Find why Keycloak was unhealthy in the deployment and deploy again"

## REV-10 Web UI and Keycloak images are not checked

**Gap, Medium.** SLO11, NFR8, Q6.

- Trivy scans the backend and simulator images, but not the web UI's and Keycloak's, which are deployed. Already an open risk in [SECURITY.md](../SECURITY.md).
- Nothing checks the npm packages. `npm audit` finds 1 critical (`cross-spawn`) and 1 low (`minimatch`) in `projI/frontend`. Both are development tools: `npm audit --omit=dev` finds none, so they do not reach the deployed web UI. `projI/keycloak-theme` has none.
- CI does not run the web UI's lint, type check or unit tests. They pass today.
- The specification says Dependabot verifies SLO11, but it is not configured.

Steps: in `projI/frontend`, run `npm audit`.

- **Recommendation:** run `npm audit fix`. Add a CI job for the web UI (lint, type check, tests, `npm audit`) and the two images to `container-scan`.
- **Follow-up ticket:** "Check the web UI and scan every deployed image in CI" (SCRUM-447, SCRUM-452)

## REV-11 Planned tests do not exist

**Gap, Medium.** T7, T8, NFR9, SLO2, SLO6.

| Check | What the reports say | What exists |
|---|---|---|
| Pairwise tests of BR9 and BR16 | "Done" in the manual's table, "Planned" in its section 5.5 | When reviewed, none, only boundary tests. Added by SCRUM-450 |
| Accessibility with axe-core | Planned | None; axe-core is not a dependency |
| SLO2 at 10 readings per second | k6 or a simulator run | A metric and an alert; no run at that rate. The simulator it needed now exists |
| SLO6, paid within 3 s in 95% of cases | Verified by integration tests | The tests check the result, not the time. There is no metric |

- **Recommendation:** do accessibility first, as NFR9 is a requirement, in the Playwright journeys. Measure SLO2 and SLO6, or say in the reports that they are not measured.
- **Follow-up tickets:** "Check the accessibility of the tourist pages" (SCRUM-451), "Add pairwise tests for BR9 and BR16" (SCRUM-450), "Measure SLO2 and SLO6" (SCRUM-473)

## REV-12 Nine operator controllers have no role check

**Difference, Low.** BR3, SLO9, NFR5.

`AGENTS.md` asks for `@PreAuthorize("hasRole('...')")` on endpoints. These nine controllers do not have it: `CompanyRules`, `CompanyTrip`, `Driver`, `Hub`, `MaintenanceTicket`, `OperatorDashboard`, `Revenue`, `TripAssignment` and `Vehicle`.

No unauthorized access was found. Their services refuse anyone without a company, and only operators have one. The risk is a future endpoint whose service forgets that check.

- **Where:** `projI/backend/src/main/java/ua/tqs/joyride/controller/operator/`, `service/operator/OperatorAccess.java`
- **Recommendation:** add the annotation to the nine classes and keep the checks in the services.
- **Follow-up ticket:** "Check the operator role on every operator endpoint" (SCRUM-472)
