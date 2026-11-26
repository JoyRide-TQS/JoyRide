# Deploying JoyRide

The deployed platform runs on the DETI VM `deti-tqs-11.ua.pt` (reachable only from the University's network or VPN)
with Docker Compose: one Compose project per environment, all from `docker-compose.yml` and that environment's `.env`.
Today there is one environment, project `joyride`, at `https://deti-tqs-11.ua.pt`.

| Address | Service |
| :--- | :--- |
| `https://deti-tqs-11.ua.pt/` | Web UI |
| `https://deti-tqs-11.ua.pt/api/` | REST API |
| `https://deti-tqs-11.ua.pt/auth/` | Keycloak (login and sign-up pages of the `joyride` realm) |

HTTP (port 80) only redirects to HTTPS. HTTPS is required: the login (keycloak-js) only works in a secure context.
Only the proxy publishes ports; the database, the backend's `/actuator`, Keycloak's admin console and API
(`/auth/admin`) and its `master` realm are reachable only inside the Docker networks (the proxy answers 404).
Prometheus and Grafana (`/grafana`) are planned.

The deploy is manual for now; continuous delivery (GitHub Actions pushing images to GHCR) is planned. Only one account
on the VM owns the deploy: the others never run `docker compose` on it, so there is one copy of the repository, of
`.env` and of the certificate.

## First deploy

On the VM, as the deploy account:

1. Check Docker and Compose: `docker --version` and `docker compose version` (Compose v2). The account must be in the
    `docker` group (`groups`).
2. Clone the repository and go to this folder:
    ```bash
    git clone git@github.com:JoyRide-TQS/JoyRide.git ~/joyride
    cd ~/joyride/projI/deploy
    ```
    Deploy from `main` (`git checkout main`).
3. Create the TLS certificate (in `certs/`, ignored by Git):
    ```bash
    bash scripts/create-certificate.sh deti-tqs-11.ua.pt
    ```
4. Create `.env` from the example and fill in every empty value: the passwords and secrets with long random values
    (`openssl rand -hex 32`), and the platform admin's email. Compose refuses to start while a required one is empty.
    The demonstration operator and tourist are optional (created only with both email and password): on a VM
    reachable beyond the demonstration, leave them empty or give them strong passwords.
    ```bash
    cp .env.example .env
    chmod 600 .env
    nano .env
    ```
    Keep `JOYRIDE_PUBLIC_URL=https://deti-tqs-11.ua.pt`. Share the passwords with the team through a password manager,
    never through Git or chat.
5. Start everything:
    ```bash
    docker compose -p joyride --env-file .env up -d --build
    ```
    The first build takes several minutes. Then check that every service is running (`keycloak-init` exits with 0):
    ```bash
    docker compose -p joyride ps -a
    docker compose -p joyride logs keycloak-init
    ```
6. Open `https://deti-tqs-11.ua.pt` and accept the certificate warning, or import `certs/ca.crt` into the browser as a
    trusted authority (it can only vouch for `deti-tqs-11.ua.pt`). Log in with `JOYRIDE_ADMIN_EMAIL`.
7. Give the demonstration operator (`JOYRIDE_OPERATOR_EMAIL`) a company: as the admin, in Accounts, set its company to
    Ria Tours.

## Data

- The `demo` profile loads the demonstration dataset (`backend/src/main/resources/db/demo`: three companies, their
  hubs, vehicles, drivers and trips over the following 4 weeks) **once, on an empty database**. It never loads again,
  so what the platform gathers is kept across deploys.
- The data lives in the `joyride_db-data` volume. `docker compose down` keeps it; **`down -v` deletes it** (and
  Keycloak's accounts with it).
- Back up the database before risky changes:
  ```bash
  docker compose -p joyride exec -T db pg_dumpall -U joyride > ~/joyride-backup-$(date +%F).sql
  ```

## Later deploys

```bash
cd ~/joyride/projI/deploy
git pull
docker compose -p joyride --env-file .env up -d --build
```

Flyway applies new migrations when the backend starts. Changes to `.env` are applied by the same command.

## Useful commands

```bash
docker compose -p joyride ps                  # services and their health
docker compose -p joyride logs -f backend     # follow the backend's log
docker compose -p joyride restart backend     # restart one service
docker compose -p joyride down                # stop everything, keeping the data
```

## Keycloak administration

The proxy does not serve Keycloak's admin console (`/auth/admin`) nor the `master` realm. JoyRide's accounts and roles
are managed in the web UI (`/admin/accounts`); for anything else, use Keycloak's admin CLI inside its container, logged
in as the master admin of `.env` (`KEYCLOAK_ADMIN_USER`, `KEYCLOAK_ADMIN_PASSWORD`):

```bash
docker compose -p joyride exec keycloak /opt/keycloak/bin/kcadm.sh config credentials \
  --server http://localhost:8080/auth --realm master --user admin   # asks for the password
docker compose -p joyride exec keycloak /opt/keycloak/bin/kcadm.sh get users -r joyride -q email=someone@example.com
```

The login is kept in the container (`~/.keycloak/kcadm.config`) until it is recreated.

## Stripe (test mode)

1. In `.env`: `JOYRIDE_PAYMENTS_GATEWAY=stripe`, `STRIPE_SECRET_KEY=sk_test_...`, `STRIPE_PUBLIC_KEY=pk_test_...` and
    `COMPOSE_PROFILES=stripe`.
2. Get the webhook secret that `stripe-cli` uses and put it in `STRIPE_WEBHOOK_SECRET`:
    ```bash
    docker compose -p joyride --env-file .env run --rm stripe-cli listen --print-secret
    ```
3. Deploy again (`up -d --build`: the publishable key is built into the web UI).

## Certificate

`scripts/create-certificate.sh` creates a small certificate authority (kept in `certs/`) and a server certificate valid
for 397 days. Running it again renews the server certificate with the same authority; then
`docker compose -p joyride restart proxy`. If the University provides a certificate for the host, put it in
`certs/joyride.crt` and `certs/joyride.key` instead.

## A second environment

Nothing in `docker-compose.yml` is named per environment. A staging environment, for example, needs its own folder or
`.env` with another `COMPOSE_PROJECT_NAME`, its own ports (`HTTP_PORT`, `HTTPS_PORT`) and `JOYRIDE_PUBLIC_URL` with that
port (e.g. `https://deti-tqs-11.ua.pt:8443`), and is started with `-p joyride-staging`.
