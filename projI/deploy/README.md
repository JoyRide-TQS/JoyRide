# Deploying JoyRide

The deployed platform runs on the DETI VM `deti-tqs-11.ua.pt` (reachable only from the University's network or VPN)
with Docker Compose: one Compose project per environment, all from `docker-compose.yml` and that environment's `.env`.
There are two environments:

- **Production** (`main`): checkout at `~/joyride`, Compose project `joyride`, at `https://deti-tqs-11.ua.pt` (ports 80 / 443).
- **Staging** (`dev`): checkout at `~/joyride-staging`, Compose project `joyride-staging`, at `https://deti-tqs-11.ua.pt:8443` (ports 8080 / 8443).

| Address | Service |
| :--- | :--- |
| `https://deti-tqs-11.ua.pt/` | Web UI |
| `https://deti-tqs-11.ua.pt/api/` | REST API |
| `https://deti-tqs-11.ua.pt/swagger/` | Swagger UI (API documentation, on `/v3/api-docs`) |
| `https://deti-tqs-11.ua.pt/auth/` | Keycloak (login and sign-up pages of the `joyride` realm) |
| `https://deti-tqs-11.ua.pt/grafana/` | Grafana: dashboards and alerts (`GRAFANA_ADMIN_USER` and `GRAFANA_ADMIN_PASSWORD`) |

HTTP (port 80) only redirects to HTTPS. HTTPS is required: the login (keycloak-js) only works in a secure context.
Only the proxy publishes ports; the database, RabbitMQ (MQTT and its management UI), the backend's `/actuator`, Prometheus, Loki, Keycloak's admin console and API
(`/auth/admin`) and its `master` realm are reachable only inside the Docker networks (the proxy answers 404). Query
Prometheus and Loki from Grafana (Explore).

Merges into `main` deploy automatically through GitHub Actions and GHCR (see [Continuous deployment](#continuous-deployment));
manual deploys (`up -d --build`) remain supported as a fallback. Only one account on the VM owns the deploy: the others
never run `docker compose` on it, so there is one copy of the repository, of `.env` and of the certificate.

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
7. Register the companies with their first operators (Companies); tourists sign up themselves.

## Fleet telemetry

RabbitMQ (with MQTT, configured by `../rabbitmq`) and JoyRide's fleet simulator (`../simulator`) run here too, on the
`internal` network only. The backend and the simulator log in to RabbitMQ as `RABBITMQ_USER` with `RABBITMQ_PASSWORD`
(required in `.env`), and the backend gives the simulator every vehicle the companies register: a vehicle reports its
energy and position within 10 s, and rides its trip's route when the operator starts the trip.

- **Upgrading a VM deployed before SCRUM-453:** add `RABBITMQ_USER`, `RABBITMQ_PASSWORD` (a long random value) and
  `JOYRIDE_TELEMETRY_ENABLED=true` to `.env` **before** the merge reaches `main`; otherwise Compose refuses to start
  and the deployment fails.
- RabbitMQ creates its user on its first start only. To change it later: `docker compose -p joyride stop rabbitmq
  simulator backend`, remove the volume (`docker volume rm joyride_rabbitmq-data`), update `.env` and start again.
- `JOYRIDE_TELEMETRY_ENABLED=false` runs the backend without the telemetry; the admin's system health then leaves the
  simulator out.
- Check them with `docker compose -p joyride ps rabbitmq simulator` and `docker compose -p joyride logs -f simulator`.

## Data

- The platform starts with no data: Flyway creates the schema, and the only account is the platform admin. No
  demonstration or development data is loaded (`SPRING_PROFILES_ACTIVE=prod`).
- The data lives in the `joyride_db-data` volume. `docker compose down` keeps it; **`down -v` deletes it** (and
  Keycloak's accounts with it).
- Back up the database before risky changes (CD also writes automatic backups here before every deploy, keeping the
  last 5):
  ```bash
  install -d -m 700 ~/backups
  (umask 077 && docker compose -p joyride --env-file .env exec -T db pg_dumpall -U joyride > ~/backups/joyride-manual-$(date -u +%Y%m%dT%H%M%SZ).sql)
  ```

## Later deploys (manual)

CD and rollbacks leave `~/joyride` on a detached `HEAD`, so switch back to `main` before pulling, record a unique
`local-<short-sha>` tag in `.env` so local builds never collide with older `:local` images, and recreate `proxy` so
changes to `nginx/templates` take effect:

```bash
cd ~/joyride
git checkout main
git pull
cd ~/joyride/projI/deploy
tag="local-$(git rev-parse --short HEAD)"
grep -q '^IMAGE_TAG=' .env && sed -i "s/^IMAGE_TAG=.*/IMAGE_TAG=${tag}/" .env || printf '\nIMAGE_TAG=%s\n' "$tag" >> .env
docker compose -p joyride --env-file .env up -d --build --remove-orphans
docker compose -p joyride --env-file .env up -d --no-deps --force-recreate proxy
```

Flyway applies new migrations when the backend starts.

To apply changes to `.env` **without** deploying new code, keep the active `IMAGE_TAG` already stored in `.env`:

```bash
cd ~/joyride/projI/deploy
docker compose -p joyride --env-file .env up -d --no-build
docker compose -p joyride --env-file .env up -d --no-deps --force-recreate proxy
```

## Continuous deployment

Pushes to `dev` (staging) and `main` (production) deploy automatically without building images on the VM:

1. **CI (`.github/workflows/ci.yml`)** runs formatting, unit/integration/Cucumber tests, coverage, SonarQube (on PRs and
    `main`), web UI checks, fleet simulator tests, OWASP Dependency-Check, Trivy container scan, Xray script tests and
    Playwright E2E tests.
2. When every quality and security check passes on `dev` or `main`, the `publish-images` job builds and pushes
    `backend`, `frontend`, `keycloak` and `simulator` to GHCR (`ghcr.io/joyride-tqs/joyride-<service>`) tagged
    `sha-<commit>` (plus `staging` when the commit is the tip of `origin/dev`, and `latest` when it is the tip of
    `origin/main`). If the `STRIPE_PUBLIC_KEY` repository variable is set, it is baked into the `frontend` image.
3. **CD (`.github/workflows/cd.yml`)** triggers on `workflow_run` when `CI` succeeds on a push to `dev` or `main`. It
    runs on the VM's self-hosted runner (`[self-hosted, joyride-vm]`, `environment: staging` or `production`,
    concurrency group `deploy-dev` or `deploy-main`) and:
    - verifies that `<head_sha>` is still the tip of `origin/<branch>` (skipping stale re-runs) and updates
      `~/joyride-staging` (`dev`) or `~/joyride` (`main`) with `git checkout --detach <head_sha>` so Compose and config
      files match the built images;
    - logs in to GHCR with `GITHUB_TOKEN`;
    - backs up PostgreSQL with `pg_dumpall` into `~/backups/` (`0700` directory, `0600` files, keeping the 5 latest
      backups per environment) when `db` is running;
    - pulls the `sha-<head_sha>` images, saves `IMAGE_TAG=sha-<head_sha>` into `.env`, runs
      `docker compose -p <project> --env-file .env up -d --no-build --remove-orphans`, and force-recreates `proxy` so
      `nginx/templates` changes are rendered;
    - waits for `keycloak-init` to finish with exit code `0`, and waits (up to ~2.5 min) for the backend's
      `/actuator/health` inside the container and for the HTTPS proxy at `https://localhost:<HTTPS_PORT>/` (failing with
      the last 50 backend log lines if unhealthy);
    - removes older `sha-*` tags of `joyride-backend`, `joyride-frontend`, `joyride-keycloak` and `joyride-simulator`
      (keeping the deployed tag, the other environment's active tag, and up to 2 rollback tags per branch) and runs
      `docker image prune -f`.

### Setting up the self-hosted runner on the VM

Run these steps once as the deploy account (the owner of `~/joyride`, with access to Docker and SSH pull access to
`origin`):

1. In GitHub, open **Settings → Actions → Runners → New self-hosted runner** (Linux x64) and follow the download and
    configure commands on the VM, adding the custom label `joyride-vm`:
    ```bash
    ./config.sh --url https://github.com/JoyRide-TQS/JoyRide --token <REGISTRATION_TOKEN> --labels joyride-vm
    ```
2. Install and start the runner as a systemd service so it survives reboots:
    ```bash
    sudo ./svc.sh install
    sudo ./svc.sh start
    sudo ./svc.sh status
    ```
3. If the GHCR packages (`joyride-backend`, `joyride-frontend`, `joyride-keycloak`) are private, grant the repository
    read access in each package's **Package settings → Manage Actions access**.
4. Verify the runner by triggering **Runner test** (`.github/workflows/runner-test.yml`) manually from the Actions tab;
    it prints the user, Docker and Compose versions and confirms `~/joyride/projI/deploy/.env` exists without printing
    its contents.

### Rollback

To roll back to a previous commit `<previous-sha>` whose images were published to GHCR:

```bash
cd ~/joyride
git fetch origin
git checkout --detach <previous-sha>
cd ~/joyride/projI/deploy
IMAGE_TAG=sha-<previous-sha> docker compose -p joyride --env-file .env pull
grep -q '^IMAGE_TAG=' .env && sed -i "s/^IMAGE_TAG=.*/IMAGE_TAG=sha-<previous-sha>/" .env || printf '\nIMAGE_TAG=sha-<previous-sha>\n' >> .env
docker compose -p joyride --env-file .env up -d --no-build --remove-orphans
docker compose -p joyride --env-file .env up -d --no-deps --force-recreate proxy
```

If the newer release applied an incompatible Flyway migration, restore the pre-deploy backup from `~/backups/`. Notice
that `git checkout --detach` leaves `~/joyride` detached; run `git checkout main && git pull` before doing a manual
deploy again.

### Limitations

- Deployment only runs while the VM is up and the self-hosted runner service is online (if offline, the job queues
  until the runner reconnects or times out).
- CD does not run tests; it relies on `CI` succeeding on `main` before deploying.
- Secrets in `.env` and the TLS certificates in `certs/` are managed manually on the VM; CD only updates `IMAGE_TAG=` in
  `.env` and never reads or alters secrets.
- GitHub only evaluates `workflow_run` workflows present on the default branch, so `cd.yml` activates only after it is
  merged into `main`.
- Anyone with write access to the repository can target the `joyride-vm` runner from a branch workflow before review
  (see [`docs/SECURITY.md`](../../docs/SECURITY.md#self-hosted-runner-and-continuous-deployment)); branch and
  environment protection rules are not available on the current GitHub plan.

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
2. Ensure the GitHub Actions repository variable `STRIPE_PUBLIC_KEY` (**Settings → Secrets and variables → Actions →
    Variables**, already configured) matches `STRIPE_PUBLIC_KEY` in `.env`. Continuous deployment bakes that repository
    variable into the `frontend` image, whereas manual `up -d --build` uses `.env` — both places must match so the next
    CD deploy does not overwrite the key set on the VM.
3. Get the webhook secret that `stripe-cli` uses and put it in `STRIPE_WEBHOOK_SECRET`:
    ```bash
    docker compose -p joyride --env-file .env run --rm stripe-cli listen --print-secret
    ```
4. Apply the `.env` changes (`docker compose -p joyride --env-file .env up -d --no-build` if the deployed `frontend`
    image already carries that `STRIPE_PUBLIC_KEY`; if `STRIPE_PUBLIC_KEY` itself changed, update both the GitHub
    repository variable and `.env`, then redeploy via `CI` + `CD` or a manual build).

## Certificate

`scripts/create-certificate.sh` creates a small certificate authority (kept in `certs/`) and a server certificate valid
for 397 days. Running it again renews the server certificate with the same authority; then
`docker compose -p joyride restart proxy`. If the University provides a certificate for the host, put it in
`certs/joyride.crt` and `certs/joyride.key` instead.

## Staging environment

Nothing in `docker-compose.yml` is named per environment. Staging runs from its own checkout (`~/joyride-staging`),
Compose project (`joyride-staging`), `.env` (`.env.staging.example`) and ports (`8080` / `8443`), with completely
separate volumes, networks, secrets and backups from production (`joyride`).

One-time setup on the VM (as the deploy account):

1. Clone the repository into `~/joyride-staging` on `dev`:
    ```bash
    git clone -b dev git@github.com:JoyRide-TQS/JoyRide.git ~/joyride-staging
    cd ~/joyride-staging/projI/deploy
    ```
2. Copy the TLS certificate from production (valid for `deti-tqs-11.ua.pt` on any port) or set `TLS_CERT_DIR` in `.env`
    to production's `certs/` path:
    ```bash
    cp -a ~/joyride/projI/deploy/certs ./certs
    ```
3. Create `.env` from `.env.staging.example` with fresh random passwords and secrets (separate from production), and set
    `JOYRIDE_PUBLIC_URL=https://deti-tqs-11.ua.pt:8443`:
    ```bash
    cp .env.staging.example .env
    chmod 600 .env
    nano .env
    ```
4. Start staging (after CI has published `:staging`, or locally with `--build`):
    ```bash
    docker compose -p joyride-staging --env-file .env up -d --no-build
    ```

From then on, every green push to `dev` deploys automatically to staging via `cd.yml` (once `cd.yml` is on `main`).
To promote a verified staging release to production, merge `dev` into `main` through a pull request.
