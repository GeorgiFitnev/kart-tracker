# KartTracker — Endurance Race Manager

Live kart pace tracking for endurance races. Track lap times as they arrive,
compare your latest lap with the fastest recent laps in the same category, review
performance by pit lane, and analyze pace before and after stops. Live feeds are
supported for **ApexTiming** and **HammerTiming**; category comparison requires
the selected feed to provide category data.

---

## Stack

| Layer    | Technology                             |
|----------|----------------------------------------|
| Frontend | React 18 + Vite 5, Recharts           |
| Backend  | Spring Boot 3.5, Java 17 (core API + race-setup service) |
| Services | Spring Boot Weather gateway + Node.js Strategy service |
| Database | MySQL 8                                |
| Live data | WebSocket (Spring client) → SSE push   |

---

## Project Layout

```
karttracker/
├── backend/          Spring Boot app
│   └── src/main/java/com/karttracker/
│       ├── controller/   RaceController, PitStopController, TimingController, LaneSettingsController
│       ├── service/      LiveTimingService, PitStopService, LapAnalysisService, LapComparisonService
│       │                 LaneSettingsService, ApexTimingClient, HammerTimingClient, HammerTimingParser
│       │                 HammerTimingUrlResolver, SseEmitterService
│       ├── model/        Lap, PitStop, RaceSession, LaneSetting
│       ├── repository/   JPA repos for each entity
│       └── dto/          LapWindowDto, LapComparisonDto
├── services/
│   ├── race-setup/   Spring Boot service for race setup and blueprints
│   ├── weather/      Spring Boot forecast gateway for Open-Meteo
│   └── strategy/     Node.js service for strategy generation and rules
└── frontend/         React/Vite app
    └── src/
        ├── components/   SessionSetup, StatsBar, LiveLapTicker, LapComparison,
        │                 LanePerformance, LaneSettings, PitBoxButton, PitAnalysis
        ├── hooks/        useRaceData, useSSE
        ├── pages/        Dashboard
        └── services/     api.js (all fetch calls)
```

---

## Getting Started

### 1. Pick the timing source

The start screen requires only a **Live timing link**. KartTracker detects Apex Timing or
HammerTiming from the link automatically. Unsupported providers are rejected.

In the start form choose the source and paste the **Timing URL**.

- **ApexTiming**: every track has its own socket port (e.g. 8013 for `lemans-karting2`). Enter just the port,
  a full `wss://live-data.apex-timing.com:PORT/` URL, or the live-timing page link; for a link the backend
  downloads the page and its apex-timing.com scripts and searches them for the port (best effort, falls back
  to a clear error). The resolved URL is shown in the session panel. The app records lap events for karts in the
  feed so it can compare your latest lap with the fastest latest laps in your color-coded category. When the live
  grid arrives, KartTracker also imports the selected kart's available ApexTiming lap history for that session.
  Manual lookup:
  DevTools → Network → WS. The parser (`ApexFrameParser`) is built from real captured frames and covered by
  `ApexFrameParserTest`.
- **HammerTiming**: paste the public session page URL, including its `?session=<UUID>` value
  (for example, `https://live.hammertiming.com/kartvolan?session=...`). KartTracker derives the
  live WebSocket endpoint, subscribes to the selected session, and tracks lap times and pit state.
  Category comparison is available when HammerTiming supplies category information; the example
  Volan session has categories disabled, so the category comparison panel will remain unavailable
  for that session.
- **Manual**: no socket, add laps with the curl command below.

### 2. Record and replay races

```properties
karttracker.timing.record-frames=true      # writes ./data/frames/apex_timing-<date>.jsonl
```

Replay a recording through the same parser (start a session for the right kart first):

```bash
curl -X POST "http://localhost:8088/api/timing/replay?source=APEX_TIMING&file=apex_timing-20261205-130000.jsonl&speed=10"
```

### 3. Run the full stack with Docker Compose

Install Docker Desktop (or Docker Engine with the Compose plugin), copy `.env.example` to `.env`,
replace all example credentials with strong values, and use a 64-character hexadecimal value for
`RACE_SETUP_DB_PASSWORD` (for example, generate one with `openssl rand -hex 32`):

```powershell
Copy-Item .env.example .env
docker compose up --build -d
```

Open `http://localhost:8088`. The frontend container serves the built site and proxies API and live SSE
requests to the backend. The backend calls the private Weather service for forecasts. MySQL is not published to the host; its data is stored in the `mysql-data`
volume. The backend API remains the public facade; the race-setup service is private to the Compose
network. On startup, a schema initializer creates the service-owned database and copies existing
setup rows once from the core database. See [the architecture and migration notes](docs/architecture.md).

Live timing connections are shared only when provider and resolved feed URL match. Each subscribed
session receives parser output independently and is filtered by its own transponder.

Create an account or sign in before starting a race. Email addresses are unique, and each account has
its own sessions, lane settings, and live timing feed; starting another race only ends that account's
previous active race.

Sign-in always verifies the BCrypt password for an existing account; public registration creates
standard user accounts and cannot grant administrator privileges. To provision an administrator,
use a trusted database operator to update the account role explicitly.

Pit laps are reconciled from provider Pits sections where available. Manual lap flags remain
authoritative; the legacy short/slow-lap heuristic is disabled by default and is only a fallback
for providers that return no pit data.

For Apex Timing sessions, KartTracker stores the comments feed per session and streams new notices
to that session's dashboard. Current and historical selected-kart penalties have distinct alerts;
dismissing an alert does not change its penalty calculation. "Laps after penalties" subtracts stored
lap penalties from raw lap progress. A time penalty is added to the next minimum pit-time target,
with a countdown shown as guidance only—the app cannot control pit release. The planner uses the
official start time from the comments feed when it is available.

The separate Strategy and Weather screens use the live race clock, lap basis, pit history, drivers, and
championship setup. KEB 2025 rules are used only for its designated Apex Timing page. Other timing
pages use a manual race setup: add and edit stints yourself because automatic schedule generation
and championship-rule validation are unavailable without verified rules. The planner still checks
schedule duration and the known circuit minimum pit time, and weather suggestions can adjust a manual
schedule. Strategy validation runs in the Strategy service; editable plans remain local to this
browser. Forecasts can use the selected circuit or a custom map pin; the browser can also set the pin
from GPS after permission is granted. Open-Meteo resolves the pinned location's timezone, and hourly
weather conditions include icons. The planner does not maintain a kart roster or kart pace.

Generation is deterministic and greedy: it starts from elapsed race time and remaining mandatory
stops, allocates the longest legal stint first, keeps enough time and pits for the remaining stints,
and leaves unavoidable short stints at the end. Closed-pit windows, minimum pit time, driver change
and driving-total rules are validated before a plan is accepted. Future rows remain manually editable.

Raw lap progress uses the highest completed lap number, including pit laps; "Laps after penalties"
subtracts stored penalties from that total. Apex repeated lap-number updates with a changed time are
treated as corrections to that lap, not a new numbered lap.

Administrators can list active users, sessions, and accounts through `/api/admin/**`. Session
termination is admin-only; normal dashboard reads allow administrators to view a session as read-only
while write endpoints remain owner-only.

Billing enforcement is disabled by default (`karttracker.billing.enforced=false`). When enabled,
manual administrator grants control plan, expiry, and optional session limits; the billing webhook
is reserved for a future provider and currently returns 501.

Scheduled cleanup defaults to Wednesday 03:00 Europe/Sofia and preserves active sessions with
activity inside the configured 12-hour protection window. Cleanup endpoints support dry runs and
never remove users, auth sessions, entitlements, or lane names.

The Live timing tab embeds the original public timing page URL saved on the session. The iframe
remains mounted while hidden and is sandboxed; providers that block framing can be opened directly
when an external-link fallback is added by the deployment.

The Adjusted order tab shows only teams in the selected session's team category. It estimates standing
after outstanding minimum pit-box time, using configured category stop requirements and either the
track minimum, measured pit durations, or a manual pit-cost override. Reference lap can use recent
field/category clean laps or a manual value. It is not a projected finishing order and does not apply
five-lap penalties for missing stops; both could be considered as follow-up features.

The Lane Performance view keeps pit-line configuration and long kart queues inside scrollable
regions. The dashboard flex chain preserves a minimum height of zero so the lane panel can be
scrolled instead of clipped.

Lane assignments support a 30-second server-side random auto-assignment fallback. The session lane
reset endpoint restores 3 or a configured 0-20 karts per line and clears the session queue state.

The Lane Performance tab can create a share link for the active session. A teammate can open it
without signing in to view that session's lane queues, add/remove unassigned kart slots, and assign
a kart to a transponder from another device. Changes are pushed live to the manager dashboard and
other lane viewers. The random link is session-specific, grants no timing/history access, and can
be revoked; it is invalidated automatically when the session ends or a replacement link is made.
Treat the link like a password and share it only with the team.

Useful commands:

```bash
docker compose logs -f
docker compose down
```

`docker compose down` preserves the database. Avoid `docker compose down -v` unless you intend to delete
the database and recorded timing files. For an Oracle VM, set `FRONTEND_PORT=80` in `.env` and allow
inbound TCP port 80 in the VM firewall and OCI network rules. Configure a TLS reverse proxy before
opening port 443 for HTTPS, and keep ports 3306 and 8080 private.

### 4. Run the backend without Docker

Create the database tables by running the initialization script from the repository root as a MySQL administrator:

```bash
mysql -u root -p < backend/src/main/resources/db/init.sql
```

In PowerShell, run the MySQL command through `cmd.exe` to use input redirection:

```powershell
cmd.exe /c "mysql -u root -p < backend\src\main\resources\db\init.sql"
```

Then create the application user:

```sql
CREATE USER 'karttracker'@'localhost' IDENTIFIED BY 'choose-a-password';
GRANT ALL PRIVILEGES ON karttracker.* TO 'karttracker'@'localhost';
```

Set the connection values in the environment (do not commit credentials):

```bash
cd backend
# PowerShell:
$env:DB_URL = "jdbc:mysql://localhost:3306/karttracker?serverTimezone=UTC"
$env:DB_USERNAME = "karttracker"
$env:DB_PASSWORD = "choose-a-password"

# macOS/Linux:
export DB_URL=jdbc:mysql://localhost:3306/karttracker?serverTimezone=UTC
export DB_USERNAME=karttracker
export DB_PASSWORD=choose-a-password

mvn spring-boot:run   # requires Java 17, Maven 3.9+, and MySQL 8
# → http://localhost:8080
```

`DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` can point to a local or managed MySQL instance.
The existing H2 file under `backend/data` is not deleted or imported automatically.
The core API also requires the race-setup service. Configure `RACE_SETUP_URL` and the matching
`RACE_SETUP_INTERNAL_TOKEN` for both processes, and configure the service's `RACE_SETUP_DB_URL`,
`RACE_SETUP_DB_USERNAME`, and `RACE_SETUP_DB_PASSWORD` for its separately provisioned database.
Weather forecasts are proxied through `WEATHER_SERVICE_URL` and require the same
`WEATHER_INTERNAL_TOKEN` in the core API and Weather service.
See [the architecture and migration notes](docs/architecture.md) for the service's local setup.

### 5. Run the frontend without Docker

```bash
cd frontend
npm install
npm run dev
# → http://localhost:5173
```

---

## REST API

### Sessions
| Method | Path | Description |
|--------|------|-------------|
| GET | /api/sessions | List all sessions |
| GET | /api/sessions/active | Active session |
| POST | /api/sessions/start | Start new session |
| POST | /api/sessions/{id}/finish | End session |

**Start body:**
```json
{ "kartNumber": "24", "sessionName": "Race 1", "timingSource": "APEX_TIMING",
  "timingUrl": "wss://live-data.apex-timing.com:8013/" }
```
`timingSource`: `APEX_TIMING` | `HAMMER_TIMING` | `MANUAL`
`kartNumber` identifies the team's transponder from the timing feed, not the physical kart.

### Pit Stops
| Method | Path | Description |
|--------|------|-------------|
| POST | /api/pit/enter | Log box entry (pit crew button) |
| POST | /api/pit/exit | Log box exit + compute averages |
| GET | /api/pit/{sessionId}/stops | All pit stops |
| GET | /api/pit/{sessionId}/windows | All analysis windows |
| GET | /api/pit/open | Currently open pit stop |
| GET | /api/pit/performance/latest | Per-lane-kart performance from that kart's latest session |
| PUT | /api/pit/{sessionId}/stops/{pitStopId}/lane | Assign the first available kart from a lane to a waiting transponder |

**Enter/Exit body:**
```json
{ "sessionId": "...", "notes": "Fuel + front tyres" }
```
The lap on pit entry and the first completed lap after pit exit remain visible in lap history but are excluded from pace, comparison, and stint calculations.

### Timing
| Method | Path | Description |
|--------|------|-------------|
| GET | /api/timing/{sessionId}/laps | All laps |
| GET | /api/timing/{sessionId}/messages | Session comments and penalty state |
| POST | /api/timing/{sessionId}/messages/{messageId}/dismiss | Dismiss a timing alert |
| GET | /api/timing/{sessionId}/comparison?top=3 | Compare against the fastest 3, 5, or 10 latest laps in the same color category |
| GET | /api/timing/{sessionId}/stream | SSE live stream |
| PUT | /api/timing/{sessionId}/laps/{lapId}/pit | Mark or unmark a lap as a pit lap |
| POST | /api/timing/manual-lap | Add manual lap |
| POST | /api/timing/replay | Replay a recorded frame file |

### Lane Settings
| Method | Path | Description |
|--------|------|-------------|
| GET | /api/lanes | Get the configured lane names (defaults to Blue, Green, Red) |
| PUT | /api/lanes | Save one to three reusable lane names |
| GET | /api/lanes/queue | List available karts in FIFO order with their last team/transponder |
| POST | /api/lanes/queue | Add an untracked kart slot to a lane's available queue |
| DELETE | /api/lanes/queue/{id} | Remove an available kart slot from a lane |

**Add kart slot body:**
```json
{ "laneName": "Blue" }
```

---

## Live Pace Comparison

The **Pace Comparison** screen identifies your kart's category using its color marker in the Apex Timing table.
It finds each other kart's latest clean lap in that same category, selects the fastest 3, 5, or 10, and compares
their average with your latest lap. A positive delta means your lap was slower; a negative delta means it was faster.
The view refreshes as competitor laps arrive. If fewer than the selected number of competitors have a lap, it uses
the available karts and displays the actual count.

This comparison works with **ApexTiming** and **HammerTiming** when the feed provides category data. Some
HammerTiming races have categories disabled; lap tracking and pit detection still work, but category comparison
is unavailable for those sessions.

## Lane and Stint Performance

Live timing's kart number identifies the team's transponder; chassis numbers are not available. Staff adds untracked
kart slots to each lane's available FIFO queue in **Lane Performance**. When a transponder pits, its assigned kart
returns to the end of its original lane queue and is labeled with the team name and transponder number that last drove
it. A waiting transponder receives the first available kart from its selected lane. The assignment is reserved while
the team is in the box and leaves the assigned list when pit exit is detected, even if timing does not provide a kart
slot assignment. Performance is tracked per lane slot and shown with its most recent team/transponder label; the
displayed average lap and lap count come only from that slot's latest completed stint. Each box entry records the
transponder's preceding stint, excluding the pit-entry lap. Any kart still assigned at session end is returned to its
lane queue and its final completed stint is recorded.

---

## Lap Analysis — How It Works

Historical pit stops are rebuilt on session reads from persisted pit-lap flags. Pit analysis compares
the five clean laps before a stop with the next five clean laps after it, excluding the pit lap and
the first out-lap.

When a pit stop closes (automatically from Apex Timing or manually from the pit crew), the backend:

1. Finds the N laps **before** the pit entry lap (`pre-pit-window`, default 3)
2. Finds the N laps **after** the exit lap (`post-pit-window`, default 3)
3. Skips the out-lap after the box (`post-pit-skip-laps`, default 1) and excludes pit-flagged laps
4. Computes the average of each window
5. Returns the delta (`post − pre`): positive = slower after, negative = faster

Window sizes are configurable in `application.properties`:
```properties
karttracker.analysis.pre-pit-window=3
karttracker.analysis.post-pit-window=3
karttracker.analysis.post-pit-skip-laps=1
```

---

## Development Tips

**Testing without a live timing feed:**
Use the manual lap endpoint to simulate a race:
```bash
# Add laps one by one
curl -X POST http://localhost:8080/api/timing/manual-lap \
  -H 'Content-Type: application/json' \
  -d '{"lapTimeMs": 83456}'
```

When using Docker Compose, use port `8088` instead of `8080` in the API URL.
To inspect the MySQL tables in the Compose database:

```bash
docker compose exec db mysql -u karttracker -p karttracker
```

**Multiple timing sources:** The backend deduplicates by
`(sessionId, kartNumber, lapNumber)` — if both ApexTiming and HammerTiming
deliver the same lap, only the first one is stored.
