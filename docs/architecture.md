# Architecture and service migration

KartTracker is moving incrementally from a single Spring Boot application toward independently
deployable services. The existing backend remains the public API facade during the migration, so
browser routes, account ownership checks, and session behavior stay in place while a domain is
extracted.

## Current service boundary

| Service | Owns today | Database |
| --- | --- | --- |
| Core API (`backend/`) | Accounts and authentication, sessions, timing feeds and laps, pit stops, lane queues, SSE, and the public REST API | `karttracker` |
| Race Setup (`services/race-setup/`) | Race setup records and the bundled KEB 2025 blueprint | `karttracker_race_setup` |
| Weather (`services/weather/`) | Open-Meteo forecast requests and provider response validation | Stateless |
| Strategy (`services/strategy/`) | Stint generation, rule validation, and rain-aware schedule adjustment | Stateless |

The frontend continues to call the core API. Its public `/api/races/blueprints` and
`/api/sessions/{id}/setup` routes remain compatible; the core API checks session ownership before
proxying setup reads and writes. The race-setup service is not published on a host port. Its
`/internal/**` endpoints require the shared `RACE_SETUP_INTERNAL_TOKEN`; only `/internal/health` is
unauthenticated for container health checks.

Weather forecasts are requested through the authenticated core endpoint
`/api/weather/forecast?latitude=...&longitude=...`, which proxies to the private Weather service.
The service is stateless and requires `WEATHER_INTERNAL_TOKEN` for all internal endpoints except
`/internal/health`; it retrieves hourly forecast data from Open-Meteo and reports upstream failures
instead of returning a success-shaped empty forecast.

Strategy operations are requested through authenticated core endpoints under `/api/strategy/**`.
The core API forwards plan validation, generation, and rain-aware adjustment to the private Node.js
service using `STRATEGY_INTERNAL_TOKEN`. The Strategy service has no database: race drafts remain in
browser local storage, while the authoritative schedule generation and rule validation are server-side.

Race, timing, and pit/lane functionality have **not** been extracted yet. Extract them as separate
incremental slices, preserving the public API and moving each domain's data ownership only when its
service boundary and migration are ready. Avoid synchronous cross-service database access.

## Data migration and cleanup

On startup, `race-setup-schema-init` creates the service schema and database user, then copies legacy
rows from `karttracker.race_setups` into the service database. A migration marker makes the copy
one-time and safe to rerun. Keep the legacy table during this transition; the service database is
the source of truth after deployment.

Session cleanup writes a setup-deletion event to the core outbox in the same transaction that removes
the session. The scheduled publisher retries deletion in the race-setup service and removes any
legacy setup row only after the service call succeeds. This avoids a cross-database transaction and
makes deletion safe to retry.

`RACE_SETUP_DB_PASSWORD` must be at least 32 hexadecimal characters because the schema initializer
passes it through SQL. Generate a unique 64-character value with `openssl rand -hex 32`. Keep the
internal tokens secret and set each same token value for the core API and its target service.

## Running and testing

Docker Compose is the supported full-stack setup:

```powershell
Copy-Item .env.example .env
# Replace every sample credential in .env before running.
docker compose up --build -d
```

For a local service process, provide a MySQL database and user with access to
`karttracker_race_setup`, and set:

```text
RACE_SETUP_DB_URL
RACE_SETUP_DB_USERNAME
RACE_SETUP_DB_PASSWORD
RACE_SETUP_INTERNAL_TOKEN
```

Run the service from `services/race-setup/` with `mvn spring-boot:run`. Point the core API's
`RACE_SETUP_URL` to that service and set the same `RACE_SETUP_INTERNAL_TOKEN` before starting the
backend. The schema helper at `backend/src/main/resources/db/zz-race-setup-schema.sh` can provision
the service database and copy legacy setup rows when run with MySQL administrator credentials.

Weather uses `WEATHER_INTERNAL_TOKEN` in the core API and Weather service. Strategy uses
`STRATEGY_INTERNAL_TOKEN` in the core API and Strategy service. For local development, run
`services/weather/` with `mvn spring-boot:run` and `services/strategy/` with `node src/server.js`
from its directory. The Strategy service requires Node.js 22 or later.

Validate changes with:

```powershell
# From backend/
mvn test

# From services/race-setup/
mvn test

# From services/weather/
mvn test

# From services/strategy/
npm test

# From the repository root, with required Compose variables set
docker compose config --quiet
```
