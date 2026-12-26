const BASE = '/api'

async function request(path, options = {}) {
  const res = await fetch(`${BASE}${path}`, {
    headers: { 'Content-Type': 'application/json', ...options.headers },
    credentials: 'include',
    ...options,
  })
  if (!res.ok) {
    const err = await res.json().catch(() => ({ error: res.statusText }))
    throw new Error(err.error || `HTTP ${res.status}`)
  }
  if (res.status === 204) return null
  return res.json()
}

export const AuthAPI = {
  me: () => request('/auth/me'),
  register: (body) => request('/auth/register', { method: 'POST', body: JSON.stringify(body) }),
  login: (body) => request('/auth/login', { method: 'POST', body: JSON.stringify(body) }),
  logout: () => request('/auth/logout', { method: 'POST' }),
}

// ── Sessions ──────────────────────────────────────────────────────────────

export const SessionsAPI = {
  list:         ()         => request('/sessions'),
  getActive:    ()         => request('/sessions/active'),
  get:          (id)       => request(`/sessions/${id}`),
  start:        (body)     => request('/sessions/start', { method: 'POST', body: JSON.stringify(body) }), // body: { kartNumber, sessionName, timingUrl }; timingSource is deprecated
  finish:       (id)       => request(`/sessions/${id}/finish`, { method: 'POST' }),
}

// ── Timing ────────────────────────────────────────────────────────────────

export const TimingAPI = {
  getLaps:      (sessionId, kartNumber) =>
    request(`/timing/${sessionId}/laps${kartNumber ? `?kartNumber=${kartNumber}` : ''}`),
  getLapComparison: (sessionId, top) =>
    request(`/timing/${sessionId}/comparison?top=${top}`),
  setLapPitFlag: (sessionId, lapId, pitLap) =>
    request(`/timing/${sessionId}/laps/${lapId}/pit`, {
      method: 'PUT',
      body: JSON.stringify({ pitLap }),
    }),
  addManualLap: (body)     => request('/timing/manual-lap', { method: 'POST', body: JSON.stringify(body) }),
  getStatus:    ()         => request('/timing/status'),
}

// ── Pit Stops ─────────────────────────────────────────────────────────────

export const PitAPI = {
  enter:        (body)              => request('/pit/enter', { method: 'POST', body: JSON.stringify(body) }),
  exit:         (body)              => request('/pit/exit',  { method: 'POST', body: JSON.stringify(body) }),
  assignLane:   (sessionId, stopId, laneName) =>
    request(`/pit/${sessionId}/stops/${stopId}/lane`, { method: 'PUT', body: JSON.stringify({ laneName }) }),
  getStops:     (sessionId, kart)   =>
    request(`/pit/${sessionId}/stops${kart ? `?kartNumber=${kart}` : ''}`),
  getLatestKartPerformance: ()     => request('/pit/performance/latest'),
  getWindows:   (sessionId, kart)   => request(`/pit/${sessionId}/windows?kartNumber=${kart}`),
  getOpen:      (sessionId, kart)   => request(`/pit/open?sessionId=${sessionId}&kartNumber=${kart}`),
}

// ── Lane configuration ────────────────────────────────────────────────────

export const LaneAPI = {
  get:  () => request('/lanes'),
  save: (lanes) => request('/lanes', { method: 'PUT', body: JSON.stringify({ lanes }) }),
  getQueue: () => request('/lanes/queue'),
  addKart: (body) => request('/lanes/queue', { method: 'POST', body: JSON.stringify(body) }),
  removeKart: (id) => request(`/lanes/queue/${id}`, { method: 'DELETE' }),
}

export const RaceAPI = {
  getBlueprints: () => request('/races/blueprints'),
  getSetup: (sessionId) => request(`/sessions/${sessionId}/setup`),
  saveSetup: (sessionId, body) =>
    request(`/sessions/${sessionId}/setup`, { method: 'PUT', body: JSON.stringify(body) }),
}

// ── SSE stream ────────────────────────────────────────────────────────────

export function createTimingStream(sessionId, handlers) {
  const es = new EventSource(`/api/timing/${sessionId}/stream`)

  es.addEventListener('new-lap',   (e) => handlers.onLap?.(JSON.parse(e.data)))
  es.addEventListener('competitor-lap', (e) => handlers.onCompetitorLap?.(JSON.parse(e.data)))
  es.addEventListener('pit-entry', (e) => handlers.onPitEntry?.(JSON.parse(e.data)))
  es.addEventListener('pit-exit',  (e) => handlers.onPitExit?.(JSON.parse(e.data)))
  es.addEventListener('pit-count', (e) => handlers.onPitCount?.(JSON.parse(e.data)))
  es.onerror = (e) => handlers.onError?.(e)

  return () => es.close()
}
