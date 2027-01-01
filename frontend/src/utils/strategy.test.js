import test from 'node:test'
import assert from 'node:assert/strict'
import {
  applyRainAwareStrategy,
  buildStrategyRows,
  isPlanOutdated,
  shouldRegeneratePit,
  buildRaceState,
  buildRaceProgress,
  estimateStintLaps,
  generateStrategy,
  getScheduleRows,
  TRACKS,
  validateStrategy,
} from '../../../services/strategy/src/strategyEngine.js'
import {
  getWeatherAt,
  getWeatherCondition,
  getWeatherConditionLabel,
  normalizeWeatherForecast,
  parseVenueLocalDateTime,
} from './weather.js'

function makePlan(overrides = {}) {
  return {
    durationHours: 4,
    category: 'PRO',
    trackId: 'haskovo',
    minPlannedStint: 10,
    shortestStintMinutes: 10,
    directionRestartMinutes: 120,
    drivers: [
      { id: 'd1', name: 'Alex' },
      { id: 'd2', name: 'Sam' },
    ],
    stints: [],
    ...overrides,
  }
}

test('generates a race-length plan within stint and stop rules', () => {
  const plan = makePlan()
  plan.stints = generateStrategy(plan)

  const result = validateStrategy(plan)
  assert.deepEqual(result.errors, [])
  assert.equal(plan.stints.length - 1, 8)
  assert.equal(result.scheduledMinutes, 240)
  assert.ok(plan.stints.every(stint => stint.durationMinutes <= 40))
  assert.equal(plan.stints[0].durationMinutes, 40)
  assert.ok(plan.stints[0].durationMinutes > plan.stints.at(-1).durationMinutes)
})

test('manual setups do not apply KEB championship restrictions', () => {
  const plan = makePlan({
    blueprintId: 'manual',
    durationHours: 5,
    category: 'CUSTOM',
    directionRestartMinutes: null,
    drivers: [{ id: 'd1', name: 'Alex' }],
    stints: [
      { id: 's1', driverId: 'd1', durationMinutes: 120 },
      { id: 's2', driverId: 'd1', durationMinutes: 100 },
      { id: 's3', driverId: 'd1', durationMinutes: 75.5 },
    ],
  })

  const result = validateStrategy(plan)

  assert.deepEqual(result.errors, [])
  assert.equal(result.requiredStops, 0)
  assert.deepEqual(result.driverLimits, { minimum: 0, maximum: 0 })
  assert.equal(result.rules.maxStint, 300)
  assert.throws(
    () => generateStrategy(plan),
    /Automatic generation is unavailable without championship rules/
  )
})

test('weather adjustments remain available for a manually entered schedule', () => {
  const plan = makePlan({
    blueprintId: 'manual',
    durationHours: 5,
    category: 'CUSTOM',
    directionRestartMinutes: null,
    raceStartLocal: '2026-04-04T08:12',
    drivers: [{ id: 'd1', name: 'Alex' }],
    stints: [
      { id: 's1', driverId: 'd1', durationMinutes: 120 },
      { id: 's2', driverId: 'd1', durationMinutes: 100 },
      { id: 's3', driverId: 'd1', durationMinutes: 75.5 },
    ],
  })
  const pitMinutes = TRACKS.find(track => track.id === plan.trackId).minPitSeconds / 60
  const boundary = getScheduleRows(plan.stints, pitMinutes)[0].pitEntryMinutes
  const raceStart = parseVenueLocalDateTime(plan.raceStartLocal, 'Europe/Sofia')
  const wetHour = Math.round((raceStart + (boundary + 10) * 60_000) / 3_600_000) * 3_600_000

  const result = applyRainAwareStrategy(plan, makeForecast(raceStart, [wetHour]))

  assert.ok(result.adjustments.length > 0)
  assert.deepEqual(validateStrategy({ ...plan, stints: result.stints }).errors, [])
})

test('regenerates only remaining mandatory stops from current race progress', () => {
  const plan = makePlan({
    category: 'GOLD',
    raceProgress: {
      sessionId: 'session-1',
      elapsedMinutes: 160,
      pitStopsCompleted: 9,
      completedDriverMinutes: { d1: 40, d2: 40 },
      recentDriverIds: ['d1', 'd1'],
      consecutiveDriverStints: 2,
      currentDriverId: 'd2',
    },
  })
  plan.stints = generateStrategy(plan)

  const validation = validateStrategy(plan)
  const rows = getScheduleRows(plan.stints, validation.pitMinutes, 160)
  assert.deepEqual(validation.errors, [])
  assert.equal(plan.stints.length - 1 + 9, validation.requiredStops)
  assert.equal(rows[0].startMinutes, 160)
  assert.equal(rows.at(-1).endMinutes, 240)
  assert.ok(plan.stints[0].durationMinutes > 35)
  assert.equal(plan.stints[0].driverId, 'd2')
})

test('accounts for the remaining box time before the next stint begins', () => {
  const plan = makePlan({
    raceProgress: {
      elapsedMinutes: 90,
      pitStopsCompleted: 2,
      currentPitRemainingMinutes: TRACKS[0].minPitSeconds / 60,
    },
  })
  plan.stints = generateStrategy(plan)

  const validation = validateStrategy(plan)
  assert.deepEqual(validation.errors, [])
  assert.equal(
    validation.rows[0].startMinutes,
    90 + TRACKS[0].minPitSeconds / 60
  )
  assert.equal(validation.rows.at(-1).endMinutes, 240)
})

test('builds current race progress from recorded pit entries and active box time', () => {
  const startedAt = Date.UTC(2026, 0, 1)
  const openPitStop = {
    id: 2,
    entryTime: startedAt + 40 * 60_000,
  }
  const progress = buildRaceProgress({
    session: { id: 'session-1', startedAt: new Date(startedAt).toISOString() },
    pitStops: [
      { id: 1, entryTime: startedAt + 10 * 60_000, exitTime: startedAt + 12 * 60_000 },
      openPitStop,
    ],
    openPitStop,
    durationHours: 4,
    minPitMinutes: TRACKS[0].minPitSeconds / 60,
    plan: {
      raceProgress: {
        sessionId: 'session-1',
        elapsedMinutes: 30,
        pitStopsCompleted: 1,
        recentDriverIds: ['d2'],
        completedDriverMinutes: { d1: 20 },
      },
      stints: [
        { driverId: 'd1', durationMinutes: 40 },
        { driverId: 'd2', durationMinutes: 40 },
      ],
    },
    now: startedAt + 41 * 60_000,
  })

  assert.equal(progress.pitStopsCompleted, 2)
  assert.equal(progress.elapsedMinutes, 41)
  assert.equal(progress.currentPitRemainingMinutes, 1.25)
  assert.equal(progress.completedDriverMinutes.d1, 30)
  assert.equal(progress.recentDriverIds[0], 'd1')
})

test('buildRaceState combines feed count, laps, and session timing', () => {
  const startedAt = Date.UTC(2026, 0, 1)
  const state = buildRaceState({
    session: {
      id: 'session-1',
      kartNumber: '42',
      reportedPitStopCount: 3,
      startedAt: new Date(startedAt).toISOString(),
    },
    setup: { durationHours: 3 },
    pitStops: [
      { kartNumber: '42', entryTime: new Date(startedAt + 30 * 60_000).toISOString(), exitTime: new Date(startedAt + 32 * 60_000).toISOString(), driverName: 'Alex' },
    ],
    laps: [
      { kartNumber: '42', lapNumber: 1, lapTimeMs: 60000, pitLap: false, timestamp: new Date(startedAt + 60_000).toISOString() },
      { kartNumber: '42', lapNumber: 2, lapTimeMs: 62000, pitLap: false, timestamp: new Date(startedAt + 120_000).toISOString() },
    ],
    now: startedAt + 45 * 60_000,
  })

  assert.equal(state.stopsDone, 3)
  assert.equal(state.elapsedRaceMinutes, 45)
  assert.equal(state.remainingRaceMinutes, 135)
  assert.equal(state.completedStints[0].driver, 'Alex')
  assert.equal(state.currentStint.isFirst, false)
})

test('buildStrategyRows marks completed, current, and planned stints', () => {
  const plan = makePlan({
    raceProgress: { elapsedMinutes: 90, pitStopsCompleted: 2 },
  })
  plan.stints = generateStrategy(plan)
  const rows = buildStrategyRows(plan, {
    elapsedRaceMinutes: 90,
    completedStints: [
      { startRaceMinutes: 0, endRaceMinutes: 45, driver: 'Alex', actualLaps: 45, averageLapSeconds: 60 },
      { startRaceMinutes: 45, endRaceMinutes: 90, driver: 'Sam', actualLaps: 45, averageLapSeconds: 60 },
    ],
  })

  assert.deepEqual(rows.slice(0, 2).map(row => row.status), ['completed', 'completed'])
  assert.equal(rows[2].status, 'current')
  assert.ok(rows.slice(3).every(row => row.status === 'planned'))
})

test('old plans are outdated only when reconstructed stops change', () => {
  const plan = { generatedSettings: {}, regenerationBasis: { stopsDone: 2 } }
  assert.equal(isPlanOutdated(plan, { stopsDone: 2 }), false)
  assert.equal(isPlanOutdated(plan, { stopsDone: 3 }), true)
})

test('pit entry regeneration ignores duplicate and reconnect events', () => {
  assert.equal(shouldRegeneratePit(null, 'stop-1'), true)
  assert.equal(shouldRegeneratePit('stop-1', 'stop-1'), false)
  assert.equal(shouldRegeneratePit('stop-1', 'stop-2'), true)
  assert.equal(shouldRegeneratePit('stop-1', null), false)
})

test('estimates completed laps from the team average lap time', () => {
  assert.equal(estimateStintLaps(35, 60_000), 35)
  assert.equal(estimateStintLaps(35.5, 60_000), 35)
  assert.equal(estimateStintLaps(35, null), null)
})

test('adds stops when needed to satisfy per-driver maximum driving time', () => {
  const plan = makePlan({
    durationHours: 6,
    category: 'PRO',
    drivers: Array.from({ length: 5 }, (_, index) => ({ id: `driver-${index}`, name: `Driver ${index + 1}` })),
    directionRestartMinutes: 180,
  })
  plan.stints = generateStrategy(plan)

  const result = validateStrategy(plan)
  assert.deepEqual(result.errors, [])
  assert.ok(plan.stints.length - 1 >= result.requiredStops)
  assert.ok([...result.driverTotals.values()].every(total => total <= 75))
})

test('enforces the official ten-minute minimum for 12-hour stints', () => {
  const plan = makePlan({
    durationHours: 12,
    category: 'GOLD',
    minPlannedStint: 1,
  })
  const pitSeconds = TRACKS.find(track => track.id === plan.trackId).minPitSeconds
  plan.stints = [
    { id: 's1', driverId: 'd1', durationMinutes: 9 },
    { id: 's2', driverId: 'd2', durationMinutes: 708 - pitSeconds / 60 - 9 },
  ]

  const result = validateStrategy(plan)
  assert.ok(result.errors.some(error => error.includes('official 10-minute minimum')))
})

test('shifts a pit toward forecast rain later without violating race rules', () => {
  const plan = makePlan({ raceStartLocal: '2026-04-04T08:12' })
  plan.stints = generateStrategy(plan)
  const pitMinutes = TRACKS.find(track => track.id === plan.trackId).minPitSeconds / 60
  const boundary = getScheduleRows(plan.stints, pitMinutes)[1].pitEntryMinutes
  const raceStart = parseVenueLocalDateTime(plan.raceStartLocal, 'Europe/Sofia')
  const wetHour = Math.round((raceStart + (boundary + 10) * 60_000) / 3_600_000) * 3_600_000
  const forecast = makeForecast(raceStart, [wetHour])

  const result = applyRainAwareStrategy(plan, forecast)
  const updatedBoundary = getScheduleRows(result.stints, pitMinutes)[5].pitEntryMinutes

  assert.ok(result.stints.length > 0)
  assert.ok(updatedBoundary > boundary)
  assert.deepEqual(validateStrategy({ ...plan, stints: result.stints }).errors, [])
})

test('moves the first pit into early rain before the forecast dries', () => {
  const plan = makePlan({ raceStartLocal: '2026-04-04T08:55' })
  plan.stints = generateStrategy(plan)
  const pitMinutes = TRACKS.find(track => track.id === plan.trackId).minPitSeconds / 60
  const boundary = getScheduleRows(plan.stints, pitMinutes)[0].pitEntryMinutes
  const raceStart = parseVenueLocalDateTime(plan.raceStartLocal, 'Europe/Sofia')
  const wetHour = Math.round((raceStart + (boundary - 10) * 60_000) / 3_600_000) * 3_600_000
  const forecast = makeForecast(raceStart, [wetHour])

  const result = applyRainAwareStrategy(plan, forecast)
  const updatedBoundary = getScheduleRows(result.stints, pitMinutes)[0].pitEntryMinutes

  assert.ok(result.adjustments.some(adjustment => adjustment.stop === 1 && adjustment.toTimestamp < adjustment.fromTimestamp))
  assert.ok(updatedBoundary < boundary)
  assert.deepEqual(validateStrategy({ ...plan, stints: result.stints }).errors, [])
})

test('uses the saved race city timezone for rain adjustments while keeping the selected track rules', () => {
  const plan = makePlan({ raceStartLocal: '2026-04-04T08:12' })
  plan.stints = generateStrategy(plan)
  const location = {
    city: 'New York',
    latitude: 40.7128,
    longitude: -74.006,
    timeZone: 'America/New_York',
  }
  const pitMinutes = TRACKS.find(track => track.id === plan.trackId).minPitSeconds / 60
  const boundary = getScheduleRows(plan.stints, pitMinutes)[1].pitEntryMinutes
  const raceStart = parseVenueLocalDateTime(plan.raceStartLocal, location.timeZone)
  const wetHour = Math.round((raceStart + (boundary + 10) * 60_000) / 3_600_000) * 3_600_000
  const forecast = makeForecast(raceStart, [wetHour])

  const result = applyRainAwareStrategy(plan, forecast, location)
  const updatedBoundary = getScheduleRows(result.stints, pitMinutes)[5].pitEntryMinutes

  assert.ok(result.stints.length > 0)
  assert.ok(updatedBoundary > boundary)
  assert.deepEqual(validateStrategy({ ...plan, stints: result.stints }).errors, [])
})

test('uses precipitation data and venue time zones when normalizing forecasts', () => {
  const forecast = normalizeWeatherForecast({
    hourly: {
      time: ['2026-04-04T05:00'],
      precipitation_probability: [90],
      precipitation: [1.2],
      weather_code: [61],
    },
  })

  assert.equal(forecast.hours[0].rainScore, 1)
  assert.equal(
    new Date(parseVenueLocalDateTime('2026-04-04T08:00', 'Europe/Sofia')).toISOString(),
    '2026-04-04T05:00:00.000Z'
  )
})

test('normalizes automatic-timezone forecast timestamps to UTC instants', () => {
  const forecast = normalizeWeatherForecast({
    timezone: 'Europe/Sofia',
    hourly: {
      time: [Date.parse('2026-06-01T09:00:00Z') / 1000],
      precipitation_probability: [0],
      weather_code: [0],
    },
  })

  assert.equal(forecast.timeZone, 'Europe/Sofia')
  assert.equal(forecast.hours[0].timestamp, Date.parse('2026-06-01T09:00:00Z'))
})

test('maps WMO codes to forecast conditions for icons', () => {
  assert.equal(getWeatherCondition(0), 'sunny')
  assert.equal(getWeatherCondition(3), 'cloudy')
  assert.equal(getWeatherCondition(61), 'rain')
  assert.equal(getWeatherCondition(71), 'snow')
  assert.equal(getWeatherCondition(95), 'thunderstorm')
  assert.equal(getWeatherCondition(null), 'unknown')
  assert.equal(getWeatherConditionLabel(61), 'Rain')
})

test('treats missing hourly weather values as unavailable rather than dry', () => {
  const forecast = normalizeWeatherForecast({
    hourly: {
      time: ['2026-04-04T05:00'],
      precipitation_probability: [null],
      precipitation: [null],
      rain: [null],
      weather_code: [null],
    },
  })

  assert.equal(getWeatherAt(forecast, Date.parse('2026-04-04T05:00:00Z')), null)
})

function makeForecast(startTimestamp, wetHours) {
  const firstHour = Math.floor(startTimestamp / 3_600_000) * 3_600_000
  const timestamps = Array.from({ length: 12 }, (_, index) => firstHour + (index - 2) * 3_600_000)
  const wet = new Set(wetHours)
  return normalizeWeatherForecast({
    hourly: {
      time: timestamps.map(timestamp => new Date(timestamp).toISOString().slice(0, 16)),
      precipitation_probability: timestamps.map(timestamp => wet.has(timestamp) ? 90 : 0),
      precipitation: timestamps.map(timestamp => wet.has(timestamp) ? 1 : 0),
      weather_code: timestamps.map(timestamp => wet.has(timestamp) ? 61 : 0),
    },
  })
}
