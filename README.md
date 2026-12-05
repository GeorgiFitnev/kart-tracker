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

### 1. Pick the timing source

In the start form choose the source and paste the **Timing URL**.

- **ApexTiming**: every track has its own socket port (e.g. 8013 for `lemans-karting2`). Enter just the port,
  a full `wss://live-data.apex-timing.com:PORT/` URL, or the live-timing page link; for a link the backend
  downloads the page and its apex-timing.com scripts and searches them for the port (best effort, falls back
  to a clear error). The resolved URL is shown in the session panel. Manual lookup: DevTools → Network → WS.
  The parser (`ApexFrameParser`) is built from real captured frames and covered by `ApexFrameParserTest`.
- **HammerTiming**: the parser is still a placeholder; it needs a capture from a live page.
- **Manual**: no socket, add laps with the curl command below.

### 2. Record and replay races

```properties
karttracker.timing.record-frames=true      # writes ./data/frames/apex_timing-<date>.jsonl
```

Replay a recording through the same parser (start a session for the right kart first):

```bash
curl -X POST "http://localhost:8080/api/timing/replay?source=APEX_TIMING&file=apex_timing-20261205-130000.jsonl&speed=10"
```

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
| POST | /api/timing/replay | Replay a recorded frame file |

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
