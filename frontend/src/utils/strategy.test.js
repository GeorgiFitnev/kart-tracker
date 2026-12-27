import test from 'node:test'
import assert from 'node:assert/strict'
import {
  applyRainAwareStrategy,
  generateStrategy,
  getScheduleRows,
  TRACKS,
  validateStrategy,
} from './strategy.js'
import { getWeatherAt, normalizeWeatherForecast, parseVenueLocalDateTime } from './weather.js'

function makePlan(overrides = {}) {
  return {
    durationHours: 4,
    category: 'PRO',
    trackId: 'haskovo',
    minPlannedStint: 10,
    directionRestartMinutes: 120,
    drivers: [
      { id: 'd1', name: 'Alex' },
      { id: 'd2', name: 'Sam' },
    ],
    karts: [
      { id: 'k1', name: '#1', lapSeconds: '58.2' },
      { id: 'k2', name: '#2', lapSeconds: '59.1' },
    ],
    stints: [],
    ...overrides,
  }
}

test('generates a race-length plan within stint, stop, and kart-change rules', () => {
  const plan = makePlan()
  plan.stints = generateStrategy(plan)

  const result = validateStrategy(plan)
  assert.deepEqual(result.errors, [])
  assert.equal(plan.stints.length - 1, 8)
  assert.equal(result.scheduledMinutes, 240)
  assert.ok(plan.stints.every(stint => stint.durationMinutes <= 40))
  assert.notEqual(plan.stints[0].kartId, plan.stints[1].kartId)
})

test('kart representative lap times do not affect a rules-aware schedule', () => {
  const plan = makePlan({
    durationHours: 6,
    category: 'SILVER',
    karts: [
      { id: 'slow', name: '#slow', lapSeconds: '62.0' },
      { id: 'fast', name: '#fast', lapSeconds: '58.0' },
    ],
  })
  const firstSchedule = generateStrategy(plan)
  const paceChanged = {
    ...plan,
    karts: plan.karts.map(kart => ({
      ...kart,
      lapSeconds: kart.id === 'slow' ? '58.0' : '62.0',
    })),
  }
  const secondSchedule = generateStrategy(paceChanged)

  assert.deepEqual(
    firstSchedule.map(stint => stint.durationMinutes),
    secondSchedule.map(stint => stint.durationMinutes)
  )
  assert.equal(firstSchedule[0].durationMinutes, 30)
  assert.ok(firstSchedule.every((stint, index) => index === 0 || stint.durationMinutes <= 40))
  assert.ok(firstSchedule.every((stint, index) => index === 0 || stint.driverId !== firstSchedule[index - 1].driverId))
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
    { id: 's1', driverId: 'd1', kartId: 'k1', durationMinutes: 9 },
    { id: 's2', driverId: 'd2', kartId: 'k2', durationMinutes: 708 - pitSeconds / 60 - 9 },
  ]

  const result = validateStrategy(plan)
  assert.ok(result.errors.some(error => error.includes('official 10-minute minimum')))
})

test('shifts a pit toward forecast rain later without violating race rules', () => {
  const plan = makePlan({ raceStartLocal: '2026-04-04T08:12' })
  plan.stints = generateStrategy(plan)
  const pitMinutes = TRACKS.find(track => track.id === plan.trackId).minPitSeconds / 60
  const boundary = getScheduleRows(plan.stints, pitMinutes)[5].pitEntryMinutes
  const raceStart = parseVenueLocalDateTime(plan.raceStartLocal, 'Europe/Sofia')
  const wetHour = Math.round((raceStart + (boundary + 10) * 60_000) / 3_600_000) * 3_600_000
  const forecast = makeForecast(raceStart, [wetHour])

  const result = applyRainAwareStrategy(plan, forecast)
  const updatedBoundary = getScheduleRows(result.stints, pitMinutes)[5].pitEntryMinutes

  assert.ok(result.adjustments.some(adjustment => adjustment.stop === 6 && adjustment.toTimestamp > adjustment.fromTimestamp))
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
  const boundary = getScheduleRows(plan.stints, pitMinutes)[5].pitEntryMinutes
  const raceStart = parseVenueLocalDateTime(plan.raceStartLocal, location.timeZone)
  const wetHour = Math.round((raceStart + (boundary + 10) * 60_000) / 3_600_000) * 3_600_000
  const forecast = makeForecast(raceStart, [wetHour])

  const result = applyRainAwareStrategy(plan, forecast, location)
  const updatedBoundary = getScheduleRows(result.stints, pitMinutes)[5].pitEntryMinutes

  assert.ok(result.adjustments.some(adjustment => adjustment.stop === 6 && adjustment.toTimestamp > adjustment.fromTimestamp))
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
