# KartTracker project context

Read this file before exploring the repository. It summarizes the current product and architecture so routine work can start with the relevant files and tests rather than rediscovering the whole codebase. Source code is authoritative; verify details here against the code when changing behavior.

## Product and stack

KartTracker is a multi-account endurance kart-race tracker. The React 18/Vite frontend talks to a Spring Boot 3.5 / Java 17 backend and MySQL 8. Docker Compose runs the database, API, and Nginx-served frontend. Live timing arrives through Apex Timing or HammerTiming; the backend parses it, stores laps and pit events, then streams updates to the browser with SSE.

## User-facing functionality

- **Accounts:** Registration and login use email/password. Emails are normalized and unique; passwords require at least 12 characters and are BCrypt-hashed. Authentication uses an HttpOnly cookie. Race APIs require sign-in, except registration/login and public race-blueprint retrieval. Sessions and lane settings are scoped to the account. Each account has at most one active race: starting another ends only that account's previous active race. Sign-out does not finish the race.
- **Race sessions:** Start a race for a selected transponder and live timing link; the backend detects the provider. Race history, active session, laps, pits, and race setup belong to the session owner.
- **Live timing and pace:** Apex Timing supports its live feed and selected-kart history import; HammerTiming resolves a public session page and subscribes to its feed. Lap records are deduplicated per session/kart/lap. The dashboard shows live laps, pace chart, best/average lap, pit status, and category comparison against the fastest 3, 5, or 10 competitor latest clean laps when category data is available.
- **Pit analysis:** Feed pit-in/out events open and close pit stops automatically. The app records box time, pit laps, and pre/post-stop lap windows; the default analysis excludes the out-lap. Pit flags can be manually changed. Manual pit endpoints exist for fallback/testing.
- **Pit-lane kart tracking:** Lane names default to Blue/Green/Red (up to three). Crew must manually add untracked kart slots to each session's lanes and choose a lane for each waiting transponder. Assignment takes the first available kart in that lane's FIFO queue. When a transponder returns on a later pit-in, its previous kart is returned to its original lane and associated with its team/transponder and completed-stint pace/lap count. Pit-out marks the kart on track; its history link remains, but it is hidden from the waiting/in-box list until returned.
- **Race setup:** A session can store race duration, track, and category overrides from the bundled KEB 2025 blueprint.
- **Strategy and weather:** The Strategy & Weather tab is available during a session. Users enter race duration/category/venue/start time, expected direction-change restart, drivers, and kart names; kart pace inputs are not required. The browser planner generates an editable, history-aware schedule that favors long early stints, counts recorded stops, predicts stint lap counts from the team's clean-lap average, and regenerates after pit-in. It validates bundled race rules (stint/driver limits, remaining stop requirements, pit time, and pit closures). Hourly Open-Meteo forecasts cover up to 16 days; rain-aware suggestions can shift pit timing toward wetter forecast hours without violating the planner's rules. Forecasts are advisory.

## Important current limitations

- The app does **not** automatically create three starting kart slots per lane; add them manually for each session.
- The crew selects the lane at each stop. Blue/Green/Red is not automatically rotated or enforced as a sequence.
- Live pit-out events close the app's pit stop, but the app does not enforce the venue's minimum box time or control physical release.
- Strategy plans are stored in browser `localStorage`, not on the account/server. Accounts using the same browser profile can see the same saved strategy plan. Race setup and race data are server-side and owner-scoped.
- Forecast data may be unavailable or change; the strategy remains editable and can be generated without weather data.

## Main code map

| Area | Entry points |
|---|---|
| Auth and account isolation | `backend/src/main/java/com/karttracker/config/AuthFilter.java`, `controller/AuthController.java`, `service/AuthService.java` |
| Session ownership and feed lifecycle | `controller/RaceController.java`, `service/LiveTimingService.java`, `service/TimingWebSocketClient.java` |
| Provider parsers | `service/ApexTimingClient.java`, `ApexFrameParser.java`, `HammerTimingClient.java`, `HammerTimingParser.java` |
| Laps, SSE, comparisons | `controller/TimingController.java`, `service/LapComparisonService.java`, `service/SseEmitterService.java` |
| Pit stops and kart queues | `controller/PitStopController.java`, `service/PitStopService.java`, `service/LaneQueueService.java`, `service/LaneSettingsService.java` |
| Race blueprint/setup | `controller/RaceSetupController.java`, `service/RaceBlueprintService.java`, `service/RaceSetupService.java`, `backend/src/main/resources` |
| Frontend dashboard and API | `frontend/src/pages/Dashboard.jsx`, `frontend/src/hooks/useRaceData.js`, `frontend/src/services/api.js` |
| Strategy and forecast | `frontend/src/pages/StrategyPlanner.jsx`, `frontend/src/utils/strategy.js`, `frontend/src/utils/weather.js` |
| User docs | `docs/index.html`; setup and API notes are also in `README.md` |

The main REST groups are `/api/auth`, `/api/sessions`, `/api/sessions/{id}/setup`, `/api/timing`, `/api/pit`, and `/api/lanes`. SSE events use `/api/timing/{sessionId}/stream`. Preserve owner checks on every session-bound route; return not-found for another account's session rather than exposing its existence.

## Development and validation

- Full stack: set strong local values in `.env` (never commit it), then `docker compose up --build -d`. The app is served on port 8088 by default.
- Frontend: from `frontend`, run `npm test` and `npm run build`.
- Backend: from `backend`, run `mvn test`. If Maven is unavailable on the host, run from the repository root in PowerShell:
  `docker run --rm -v "${PWD}\backend:/workspace" -w /workspace maven:3.9-eclipse-temurin-17 mvn -q test`
- Schema: new MySQL volumes initialize from `backend/src/main/resources/db/init.sql`; Hibernate updates existing schemas, and `LaneSettingsSchemaMigration` removes the old global lane-name unique index.
- Keep changes surgical. Prefer focused tests in existing suites. `frontend/src` tests run with Node's built-in test runner.
