# JoyRide

[![CI](https://github.com/JoyRide-TQS/JoyRide/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/JoyRide-TQS/JoyRide/actions/workflows/ci.yml?query=branch%3Amain)
[![CD](https://github.com/JoyRide-TQS/JoyRide/actions/workflows/cd.yml/badge.svg?branch=main)](https://github.com/JoyRide-TQS/JoyRide/actions/workflows/cd.yml?query=branch%3Amain)
[![Load tests](https://github.com/JoyRide-TQS/JoyRide/actions/workflows/load-tests.yml/badge.svg?branch=main)](https://github.com/JoyRide-TQS/JoyRide/actions/workflows/load-tests.yml?query=branch%3Amain)
[![CodeQL](https://github.com/JoyRide-TQS/JoyRide/actions/workflows/codeql.yml/badge.svg?branch=main)](https://github.com/JoyRide-TQS/JoyRide/actions/workflows/codeql.yml?query=branch%3Amain)

**JoyRide** is a platform where tourists book and pay for tourist services in one place, and where companies manage their trips, payments and fleet.

It is built for tourists who want to plan their trip easily, and for companies that still run their operation with legacy systems. Tourists can search for trips, book seats, combine trips from different companies into one itinerary and pay online. Operators manage vehicles, drivers, trips and maintenance. Administrators onboard companies and control access.


## Project team

| Nmec | Name | Email | Github | Roles |
| :--- | :--- | :--- | :--- | :--- |
| 125059 | Bernardo Coelho | bernardomcoelho@ua.pt | [Bernardo2409](https://github.com/Bernardo2409) | QA Engineer |
| 124754 | Mª Inês Gonçalves | m.ines.goncalves@ua.pt | [inecalves](https://github.com/inecalves) | Team Coordinator & Product Owner |
| 125913 | Tiago Vale | tiagofcvale@ua.pt | [tiagofcvale](https://github.com/tiagofcvale) | DevOps Master |


## Project bookmarks

| Resource | Link |
| :--- | :--- |
| Jira backlog | [SCRUM board](https://joyride-tqs.atlassian.net/jira/software/projects/SCRUM/boards/1) |
| CI/CD pipelines | [GitHub Actions](https://github.com/JoyRide-TQS/JoyRide/actions) |
| Static analysis dashboard | [SonarQube Cloud](https://sonarcloud.io/project/overview?id=JoyRide-TQS_JoyRide) |
| Related repositories | None |

### Deployed

Reachable only from the University's network or VPN. Production runs the `main` branch and staging runs `dev`. The certificate is signed by the team's own CA, so the browser shows a warning on the first visit to each address: accept it to continue.

| Resource | Production | Staging |
| :--- | :--- | :--- |
| Web application | [deti-tqs-11.ua.pt](https://deti-tqs-11.ua.pt/) | [deti-tqs-11.ua.pt:8443](https://deti-tqs-11.ua.pt:8443/) |
| API documentation (Swagger UI) | [deti-tqs-11.ua.pt/swagger](https://deti-tqs-11.ua.pt/swagger/) | [deti-tqs-11.ua.pt:8443/swagger](https://deti-tqs-11.ua.pt:8443/swagger/) |
| OpenAPI document | [deti-tqs-11.ua.pt/v3/api-docs](https://deti-tqs-11.ua.pt/v3/api-docs) | [deti-tqs-11.ua.pt:8443/v3/api-docs](https://deti-tqs-11.ua.pt:8443/v3/api-docs) |
| Observability dashboard (Grafana, needs login) | [https://deti-tqs-11.ua.pt/grafana](https://deti-tqs-11.ua.pt/grafana/d/joyride-overview) | [https://deti-tqs-11.ua.pt:8443/grafana](https://deti-tqs-11.ua.pt:8443/grafana/d/joyride-overview) |

Prometheus (metrics) and Loki (logs) are deployed too, but have no public address: Grafana reads them over the internal Docker network. See their data in the Grafana dashboard, or query them in Grafana's **Explore** (needs an Editor or Admin account). RabbitMQ's management UI and Keycloak's admin console are not exposed either. See the [deployment guide](projI/deploy/README.md).

### Local

Available after starting the stack with Docker Compose (see [Running the whole application](docs/DEVELOPMENT.md#running-the-whole-application)). The addresses use the default ports; the credentials are the ones set in `projI/.env`.

| Resource | Link |
| :--- | :--- |
| Web application | [localhost](http://localhost/) |
| API documentation (Swagger UI) | [localhost/swagger](http://localhost/swagger/) |
| OpenAPI document | [localhost/v3/api-docs](http://localhost/v3/api-docs) |
| Observability dashboard (Grafana, needs login) | [localhost/grafana](http://localhost/grafana/d/joyride-overview) |
| Metrics and alert rules (Prometheus) | [localhost:9090](http://localhost:9090) |
| Keycloak admin console (needs login) | [localhost/auth/admin](http://localhost/auth/admin/) |
| Message broker (RabbitMQ management, needs login) | [localhost:15672](http://localhost:15672) |
| Static analysis (local SonarQube, needs login) | [localhost:9000](http://localhost:9000) |

### Project documents

- [QA Manual](<docs/TQS26- Quality Manual report (template).docx>)
- [Product Specification](<docs/TQS26 - Product Specs report.docx>)
- [AI Policy](docs/AI_POLICY.md)
- [Architecture](ARCHITECTURE.md)
- [Agent instructions](AGENTS.md)
- [Contributing guide](CONTRIBUTING.md)
