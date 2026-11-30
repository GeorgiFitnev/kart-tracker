# KartTracker — Endurance Race Manager

Real-time kart tracking and pit stop analysis for endurance races.
Connects to **ApexTiming** and **HammerTiming** via WebSocket, lets the
pit crew manually log box entries, and computes pre/post pit lap averages.

---

## Stack

| Layer    | Technology                             |
|----------|----------------------------------------|
| Frontend | React 18 + Vite 5, Recharts           |
| Backend  | Spring Boot 3.2, Java 21               |
| Database | H2 file-based (persists between runs)  |
| Live data | WebSocket (Spring client) → SSE push   |

---

## Project Layout

```
karttracker/
├── backend/          Spring Boot app
│   └── src/main/java/com/karttracker/
│       ├── controller/   RaceController, PitStopController, TimingController
│       ├── service/      LiveTimingService, PitStopService, LapAnalysisService
│       │                 ApexTimingClient, HammerTimingClient, SseEmitterService
│       ├── model/        Lap, PitStop, RaceSession
│       ├── repository/   JPA repos for each entity
│       └── dto/          LapWindowDto (analysis result)
└── frontend/         React/Vite app
    └── src/
        ├── components/   SessionSetup, StatsBar, LiveLapTicker,
        │                 PitBoxButton, PitAnalysis
        ├── hooks/        useRaceData, useSSE
        ├── pages/        Dashboard
        └── services/     api.js (all fetch calls)
```

---

## Getting Started

### 1. Configure timing feed URLs

Edit `backend/src/main/resources/application.properties`:

```properties
karttracker.timing.apextiming.url=ws://your-apextiming-host/live
karttracker.timing.hammertiming.url=ws://your-hammertiming-host/live
```

### 2. Adapt the message parsers

Each timing provider has its own WebSocket frame format.
Open the two client files and update `parseMessage()`:

- `ApexTimingClient.java` — look for the `// ── Adapt` comment
- `HammerTimingClient.java` — same

The base class handles all deduplication, session filtering, DB persistence,
and SSE broadcasting — you only need to map the provider's JSON to a `Lap`.

### 3. Run the backend

```bash
cd backend
mvn spring-boot:run   # requires Java 21 + Maven 3.9+
# → http://localhost:8080
# H2 console: http://localhost:8080/h2-console
#   JDBC URL: jdbc:h2:file:./data/karttracker
```

### 4. Run the frontend

```bash
cd frontend
npm install
npm run dev
# → http://localhost:5173
```

### Race session setup

Starting a session asks for the public ApexTiming page URL, team number, and race
city. City search uses Open-Meteo geocoding; the selected coordinates and time zone
are saved with the session and used for its weather forecast. The selected circuit
in the strategy planner continues to determine championship pit-time rules.

The supplied timing URL is currently saved for reference, but is not yet used to
connect to a live feed or import the team's driver roster. Driver import depends
on inspecting an active race page and its actual timing data format.

### Pit strategy planner

Open **Pit strategy** to set the race length, category, circuit, driver lineup, and
representative kart lap times. The planner builds an editable stint schedule that
prioritizes faster karts while checking stint caps, pit limits, driver time rules,
minimum box time, and closed-pit windows from the 2025 championship regulations.
It can also use hourly Open-Meteo forecasts for the selected circuit and race start
to favor wetter pit windows when a legal shift is possible. Forecast suggestions are
advisory; unavailable forecast hours leave the base strategy unchanged.
Plans are saved in the current browser's local storage and are not synchronized
between devices. Confirm the event bulletin and race-control instructions before
using a generated schedule.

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
{ "kartNumber": "42", "sessionName": "Race 1", "timingSource": "APEX_TIMING" }
```
`timingSource`: `APEX_TIMING` | `HAMMER_TIMING` | `MANUAL`

### Pit Stops
| Method | Path | Description |
|--------|------|-------------|
| POST | /api/pit/enter | Log box entry (pit crew button) |
| POST | /api/pit/exit | Log box exit + compute averages |
| GET | /api/pit/{sessionId}/stops | All pit stops |
| GET | /api/pit/{sessionId}/windows | All analysis windows |
| GET | /api/pit/open | Currently open pit stop |

**Enter/Exit body:**
```json
{ "sessionId": "...", "notes": "Fuel + front tyres" }
```

### Timing
| Method | Path | Description |
|--------|------|-------------|
| GET | /api/timing/{sessionId}/laps | All laps |
| GET | /api/timing/{sessionId}/stream | SSE live stream |
| POST | /api/timing/manual-lap | Add manual lap |

---

## Lap Analysis — How It Works

When the pit crew presses **EXIT BOX**, the backend:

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

**H2 console** at http://localhost:8080/h2-console lets you inspect
all tables (laps, pit_stops, race_sessions) during development.

**Multiple timing sources:** The backend deduplicates by
`(sessionId, kartNumber, lapNumber)` — if both ApexTiming and HammerTiming
deliver the same lap, only the first one is stored.
