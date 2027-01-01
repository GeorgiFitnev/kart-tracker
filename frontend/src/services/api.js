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
  getMessages:  (sessionId) => request(`/timing/${sessionId}/messages`),
  dismissMessage: (sessionId, messageId) =>
    request(`/timing/${sessionId}/messages/${messageId}/dismiss`, { method: 'POST' }),
  getLapComparison: (sessionId, top) =>
    request(`/timing/${sessionId}/comparison?top=${top}`),
  getField: (sessionId) => request(`/timing/${sessionId}/field`),
  getAdjustedStandings: (sessionId) =>
    request(`/timing/${sessionId}/adjusted-standings`),
  getWeatherForecast: (latitude, longitude, options = {}) =>
    request(`/weather/forecast?latitude=${encodeURIComponent(latitude)}&longitude=${encodeURIComponent(longitude)}`, options),
  updateAdjustedStandingsSettings: (sessionId, body) =>
    request(`/timing/${sessionId}/adjusted-standings/settings`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  setLapPitFlag: (sessionId, lapId, pitLap) =>
    request(`/timing/${sessionId}/laps/${lapId}/pit`, {
      method: 'PUT',
      body: JSON.stringify({ pitLap }),
    }),
  addManualLap: (body)     => request('/timing/manual-lap', { method: 'POST', body: JSON.stringify(body) }),
  getStatus:    ()         => request('/timing/status'),
}

export const StrategyAPI = {
  validate: (plan, options = {}) =>
    request('/strategy/validate', {
      method: 'POST',
      body: JSON.stringify({ plan }),
      ...options,
    }),
  generate: (plan, forecast = null, raceLocation = null) =>
    request('/strategy/generate', {
      method: 'POST',
      body: JSON.stringify({ plan, forecast, raceLocation }),
    }),
  adjustForWeather: (plan, forecast, raceLocation) =>
    request('/strategy/adjust-weather', {
      method: 'POST',
      body: JSON.stringify({ plan, forecast, raceLocation }),
    }),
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
  getShareStatus: (sessionId) => request(`/lanes/share/${sessionId}`),
  createShare: (sessionId) => request(`/lanes/share/${sessionId}`, { method: 'POST' }),
  revokeShare: (sessionId) => request(`/lanes/share/${sessionId}`, { method: 'DELETE' }),
  getSharedState: (token) => sharedRequest('/state', token),
  addSharedKart: (token, laneName) =>
    sharedRequest('/queue', token, { method: 'POST', body: JSON.stringify({ laneName }) }),
  removeSharedKart: (token, id) =>
    sharedRequest(`/queue/${id}`, token, { method: 'DELETE' }),
  assignSharedLane: (token, stopId, laneName) =>
    sharedRequest(`/stops/${stopId}`, token, { method: 'PUT', body: JSON.stringify({ laneName }) }),
}

async function sharedRequest(path, token, options = {}) {
  const response = await fetch(`${BASE}/lanes/shared${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...options.headers,
      'X-Lane-Share-Token': token,
    },
    credentials: 'omit',
    cache: 'no-store',
  })
  if (!response.ok) {
    const err = await response.json().catch(() => ({ error: response.statusText }))
    throw new Error(err.error || `HTTP ${response.status}`)
  }
  if (response.status === 204) return null
  return response.json()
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
  es.addEventListener('field-state', (e) => handlers.onFieldState?.(JSON.parse(e.data)))
  es.addEventListener('pit-entry', (e) => handlers.onPitEntry?.(JSON.parse(e.data)))
  es.addEventListener('pit-exit',  (e) => handlers.onPitExit?.(JSON.parse(e.data)))
  es.addEventListener('pit-count', (e) => handlers.onPitCount?.(JSON.parse(e.data)))
  es.addEventListener('timing-message', (e) => handlers.onTimingMessage?.(JSON.parse(e.data)))
  es.addEventListener('official-race-start', (e) => handlers.onOfficialRaceStart?.(JSON.parse(e.data)))
  es.addEventListener('adjusted-standings-update', (e) => handlers.onAdjustedStandingsUpdate?.(JSON.parse(e.data)))
  es.addEventListener('lane-update', (e) => handlers.onLaneUpdate?.(JSON.parse(e.data)))
  es.onerror = (e) => handlers.onError?.(e)

  return () => es.close()
}

export function createSharedLaneStream(token, handlers) {
  let stopped = false
  let controller
  let reconnectTimer

  async function connect() {
    controller = new AbortController()
    try {
      const response = await fetch(`${BASE}/lanes/shared/stream`, {
        headers: { 'X-Lane-Share-Token': token },
        credentials: 'omit',
        cache: 'no-store',
        signal: controller.signal,
      })
      if (!response.ok || !response.body) {
        if (response.status === 404) handlers.onClosed?.()
        else handlers.onError?.(new Error(`Lane stream failed: HTTP ${response.status}`))
        return
      }

      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''
      while (!stopped) {
        const { value, done } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n')
        let boundary = buffer.indexOf('\n\n')
        while (boundary !== -1) {
          const frame = buffer.slice(0, boundary)
          buffer = buffer.slice(boundary + 2)
          const lines = frame.split('\n')
          const event = lines.find(line => line.startsWith('event:'))?.slice(6).trim()
          const data = lines.filter(line => line.startsWith('data:'))
            .map(line => line.slice(5).trim()).join('\n')
          if (event === 'lane-update') handlers.onUpdate?.(JSON.parse(data))
          if (event === 'lane-closed') {
            handlers.onClosed?.(JSON.parse(data))
            stopped = true
          }
          boundary = buffer.indexOf('\n\n')
        }
      }
      if (!stopped) reconnect()
    } catch (error) {
      if (!stopped && error.name !== 'AbortError') {
        handlers.onError?.(error)
        reconnect()
      }
    }
  }

  function reconnect() {
    reconnectTimer = window.setTimeout(connect, 3000)
  }

  connect()
  return () => {
    stopped = true
    window.clearTimeout(reconnectTimer)
    controller?.abort()
  }
}
