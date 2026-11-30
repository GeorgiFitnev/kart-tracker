import { getWeatherAt, parseVenueLocalDateTime } from './weather.js'

export const TRACKS = [
  { id: 'haskovo', name: 'Haskovo', minPitSeconds: 135, latitude: 41.93415, longitude: 25.55557, timeZone: 'Europe/Sofia' },
  { id: 'vratsa', name: 'Vratsa', minPitSeconds: 150, latitude: 43.21052, longitude: 23.56312, timeZone: 'Europe/Sofia' },
  { id: 'kyustendil', name: 'Pautalia — Kyustendil', minPitSeconds: 135, latitude: 42.28314, longitude: 22.69224, timeZone: 'Europe/Sofia' },
  { id: 'slovakia', name: 'Slovak Karting Center', minPitSeconds: 165, latitude: 48.054621, longitude: 17.564862, timeZone: 'Europe/Bratislava' },
  { id: 'serres', name: 'Serres', minPitSeconds: 150, latitude: 41.08499, longitude: 23.54757, timeZone: 'Europe/Athens' },
]

export const RACE_RULES = {
  3: {
    maxStint: 25,
    requiredChanges: { PRO: 9, GOLD: 10, SILVER: 11 },
    minDrivers: 2,
    maxDrivers: 5,
    pitClosureMinutes: 10,
    directionBufferMinutes: 5,
    officialMinStint: 0,
  },
  4: {
    maxStint: 40,
    firstStint: { PRO: 40, GOLD: 35, SILVER: 30 },
    requiredChanges: { PRO: 8, GOLD: 10, SILVER: 11 },
    minDrivers: 2,
    maxDrivers: 5,
    pitClosureMinutes: 10,
    directionBufferMinutes: 5,
    officialMinStint: 0,
  },
  6: {
    maxStint: 40,
    firstStint: { PRO: 40, GOLD: 35, SILVER: 30 },
    requiredChanges: { PRO: 13, GOLD: 15, SILVER: 16 },
    minDrivers: 2,
    maxDrivers: 5,
    pitClosureMinutes: 10,
    directionBufferMinutes: 5,
    officialMinStint: 0,
  },
  7: {
    maxStint: 45,
    firstStint: { PRO: 45, GOLD: 40, SILVER: 35 },
    requiredChanges: { PRO: 15, GOLD: 17, SILVER: 18 },
    minDrivers: 2,
    maxDrivers: 5,
    pitClosureMinutes: 10,
    directionBufferMinutes: 5,
    officialMinStint: 0,
  },
  8: {
    maxStint: 45,
    firstStint: { PRO: 45, GOLD: 40, SILVER: 35 },
    requiredChanges: { PRO: 16, GOLD: 18, SILVER: 19 },
    minDrivers: 2,
    maxDrivers: 5,
    pitClosureMinutes: 10,
    directionBufferMinutes: 5,
    officialMinStint: 0,
  },
  12: {
    maxStint: 60,
    firstStint: { PRO: 60, GOLD: 50, SILVER: 40 },
    requiredChanges: { PRO: 17, GOLD: 19, SILVER: 20 },
    minDrivers: 2,
    maxDrivers: 7,
    pitClosureMinutes: 15,
    directionBufferMinutes: 10,
    officialMinStint: 10,
  },
  24: {
    maxStint: 70,
    firstStint: { PRO: 70, GOLD: 60, SILVER: 50 },
    requiredChanges: { PRO: 30, GOLD: 33, SILVER: 35 },
    minDrivers: 2,
    maxDrivers: 9,
    pitClosureMinutes: 15,
    directionBufferMinutes: 10,
    officialMinStint: 10,
  },
}

const DRIVER_MAX_MINUTES = {
  4: { 2: 150, 3: 105, 4: 75, 5: 60 },
  6: { 2: 195, 3: 135, 4: 90, 5: 75 },
  7: { 2: 240, 3: 165, 4: 135, 5: 105 },
  8: { 2: 300, 3: 210, 4: 150, 5: 120 },
}

const DRIVER_MIN_MINUTES = {
  12: { 2: 270, 3: 180, 4: 150, 5: 120 },
  24: { 2: 600, 3: 360, 4: 270, 5: 180, 6: 120, 7: 30, 8: 30, 9: 30 },
}

export function getFirstStintLimit(durationHours, category) {
  const rules = RACE_RULES[Number(durationHours)]
  return rules?.firstStint?.[category] ?? rules?.maxStint ?? 0
}

export function getDriverTimeLimits(durationHours, driverCount) {
  return {
    minimum: DRIVER_MIN_MINUTES[durationHours]?.[driverCount] ?? 0,
    maximum: DRIVER_MAX_MINUTES[durationHours]?.[driverCount] ?? 0,
  }
}

export function formatClock(minutes) {
  if (!Number.isFinite(minutes) || minutes < 0) return '—'
  const totalSeconds = Math.round(minutes * 60)
  const hours = Math.floor(totalSeconds / 3600)
  const mins = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  return `${String(hours).padStart(2, '0')}:${String(mins).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

export function getScheduleRows(stints, pitMinutes) {
  let elapsedMinutes = 0
  let trackMinutes = 0

  return stints.map((stint, index) => {
    const rawDuration = Number(stint.durationMinutes)
    const duration = Number.isFinite(rawDuration) && rawDuration > 0 ? rawDuration : 0
    const startMinutes = elapsedMinutes
    const endMinutes = startMinutes + duration
    trackMinutes += duration
    elapsedMinutes = endMinutes + (index < stints.length - 1 ? pitMinutes : 0)

    return {
      ...stint,
      durationMinutes: duration,
      index,
      startMinutes,
      endMinutes,
      pitEntryMinutes: index < stints.length - 1 ? endMinutes : null,
      trackMinutes,
    }
  })
}

export function generateStrategy(plan) {
  const durationHours = Number(plan.durationHours)
  const rules = RACE_RULES[durationHours]
  const category = plan.category
  const track = TRACKS.find(item => item.id === plan.trackId)
  const drivers = plan.drivers.filter(driver => driver.name.trim())
  const karts = plan.karts.filter(kart => kart.name.trim() && Number(kart.lapSeconds) > 0)

  if (!rules) throw new Error('Choose a supported race duration.')
  if (!rules.requiredChanges[category]) throw new Error('Choose a valid championship category.')
  if (!track) throw new Error('Choose a circuit.')
  if (drivers.length < rules.minDrivers || drivers.length > rules.maxDrivers) {
    throw new Error(`This race requires ${rules.minDrivers}–${rules.maxDrivers} drivers.`)
  }
  if (karts.length < 2) throw new Error('Add at least two karts with representative lap times.')

  const pitMinutes = track.minPitSeconds / 60
  const raceMinutes = durationHours * 60
  const maxStint = rules.maxStint
  const firstStintMax = getFirstStintLimit(durationHours, category)
  const stintCountNeededForMaxTime = 1 + Math.ceil(
    Math.max(0, raceMinutes - firstStintMax - 1e-8) / (maxStint + pitMinutes)
  )
  const requiredStintCount = rules.requiredChanges[category] + 1

  const officialMinimum = rules.officialMinStint
  const planningMinimum = Math.max(
    officialMinimum,
    Number(plan.minPlannedStint) > 0 ? Number(plan.minPlannedStint) : 1
  )
  if (planningMinimum > maxStint) {
    throw new Error(`The planning floor must not exceed the ${maxStint}-minute stint limit.`)
  }

  const rankedKarts = [...karts].sort((a, b) => Number(a.lapSeconds) - Number(b.lapSeconds))
  const driverLimits = getDriverTimeLimits(durationHours, drivers.length)
  const minimumStintCount = Math.max(requiredStintCount, stintCountNeededForMaxTime)
  const maximumStintCount = Math.floor((raceMinutes + pitMinutes) / (planningMinimum + pitMinutes))
  for (let stintCount = minimumStintCount; stintCount <= maximumStintCount; stintCount += 1) {
    const pitStops = stintCount - 1
    const totalTrackMinutes = raceMinutes - pitStops * pitMinutes
    if (totalTrackMinutes < stintCount * planningMinimum) break

    const kartForStint = Array.from(
      { length: stintCount },
      (_, index) => rankedKarts[index % rankedKarts.length]
    )
    const baseDurations = Array(stintCount).fill(planningMinimum)
    const baseAssignment = assignDrivers({
      durations: baseDurations,
      drivers,
      category,
      maximumMinutes: 0,
    })
    if (!baseAssignment) continue

    const durations = allocateStintDurations({
      stintCount,
      totalTrackMinutes,
      planningMinimum,
      maxStint,
      firstStintMax,
      kartForStint,
      driverIds: baseAssignment.driverIds,
      driverMinimum: driverLimits.minimum,
      driverMaximum: driverLimits.maximum,
    })
    if (!durations) continue

    const scheduleIsLegal = keepPitsOutOfClosedWindows({
      durations,
      minimum: planningMinimum,
      maxStint,
      firstStintMax,
      durationHours,
      pitMinutes,
      directionRestartMinutes: Number(plan.directionRestartMinutes),
    })
    if (!scheduleIsLegal) continue

    const assigned = validateDriverAssignment({
      durations,
      drivers,
      driverIds: baseAssignment.driverIds,
      minimumMinutes: driverLimits.minimum,
      maximumMinutes: driverLimits.maximum,
    })
    if (!assigned) continue

    return durations.map((durationMinutes, index) => ({
      id: `generated-${index + 1}`,
      driverId: assigned.driverIds[index],
      kartId: kartForStint[index].id,
      durationMinutes: Number(durationMinutes.toFixed(2)),
    }))
  }

  throw new Error('No schedule fits the required changes, stint, driver-time, and closed-pit rules. Adjust the setup or edit the plan manually.')
}

export function applyRainAwareStrategy(plan, forecast, raceLocation = null) {
  const track = TRACKS.find(item => item.id === plan.trackId)
  const timeZone = raceLocation?.timeZone ?? track?.timeZone
  const raceStart = timeZone && parseVenueLocalDateTime(plan.raceStartLocal, timeZone)
  if (!raceStart || !forecast?.hours?.length || validateStrategy(plan).errors.length > 0) {
    return { stints: plan.stints, adjustments: [] }
  }

  const rules = RACE_RULES[Number(plan.durationHours)]
  const minimum = Math.max(
    rules.officialMinStint,
    Number(plan.minPlannedStint) > 0 ? Number(plan.minPlannedStint) : 1
  )
  const firstStintMax = getFirstStintLimit(plan.durationHours, plan.category)
  const pitMinutes = track.minPitSeconds / 60
  let stints = plan.stints.map(stint => ({ ...stint }))
  const adjustments = []

  for (let index = 0; index < stints.length - 1; index += 1) {
    const rows = getScheduleRows(stints, pitMinutes)
    const currentBoundary = rows[index].pitEntryMinutes
    const currentTimestamp = raceStart + currentBoundary * 60_000
    const currentWeather = getWeatherAt(forecast, currentTimestamp)

    const currentDuration = Number(stints[index].durationMinutes)
    const currentLimit = index === 0 ? firstStintMax : rules.maxStint
    const stintLimits = stints.map((_, stintIndex) => stintIndex === 0 ? firstStintMax : rules.maxStint)
    const laterCapacity = stints.slice(index + 1).reduce((total, stint, offset) => {
      const duration = Number(stint.durationMinutes)
      return total + Math.max(0, stintLimits[index + offset + 1] - duration)
    }, 0)
    const laterMinimumRoom = stints.slice(index + 1).reduce((total, stint) => {
      return total + Math.max(0, Number(stint.durationMinutes) - minimum)
    }, 0)
    const minimumDelta = Math.max(minimum - currentDuration, -laterCapacity)
    const maximumDelta = Math.min(currentLimit - currentDuration, laterMinimumRoom)
    if (minimumDelta > maximumDelta) continue

    const deltas = new Set([0, minimumDelta, maximumDelta])
    for (let delta = Math.ceil(minimumDelta / 5) * 5; delta <= maximumDelta; delta += 5) {
      deltas.add(Number(delta.toFixed(2)))
    }
    for (const hour of forecast.hours) {
      const delta = (hour.timestamp - currentTimestamp) / 60_000
      if (delta >= minimumDelta - 1e-7 && delta <= maximumDelta + 1e-7) {
        deltas.add(Number(delta.toFixed(2)))
      }
    }

    let best = { delta: 0, score: currentWeather?.rainScore ?? -1, stints }
    for (const delta of deltas) {
      if (delta === 0) continue
      const timestamp = currentTimestamp + delta * 60_000
      const weather = getWeatherAt(forecast, timestamp)
      if (!weather) continue

      const candidate = shiftPitBoundary(stints, index, delta, minimum, stintLimits)
      if (!candidate) continue
      if (validateStrategy({ ...plan, stints: candidate }).errors.length > 0) continue

      const improvesRainWindow = weather.rainScore >= 0.35
        && weather.rainScore > best.score + 0.05
      const sameRainWindowCloser = weather.rainScore >= 0.35
        && Math.abs(weather.rainScore - best.score) <= 0.05
        && Math.abs(delta) < Math.abs(best.delta)
      if (improvesRainWindow || sameRainWindowCloser) {
        best = { delta, score: weather.rainScore, stints: candidate }
      }
    }

    if (best.delta !== 0) {
      stints = best.stints
      adjustments.push({
        stop: index + 1,
        fromTimestamp: currentTimestamp,
        toTimestamp: currentTimestamp + best.delta * 60_000,
        rainScoreBefore: currentWeather?.rainScore ?? null,
        rainScoreAfter: best.score,
      })
    }
  }

  return { stints, adjustments }
}

function shiftPitBoundary(stints, index, delta, minimum, stintLimits) {
  const shifted = stints.map(stint => ({ ...stint }))
  const amount = Math.abs(delta)
  shifted[index].durationMinutes = Number((Number(shifted[index].durationMinutes) + delta).toFixed(2))
  let remaining = amount

  for (let laterIndex = index + 1; laterIndex < shifted.length && remaining > 1e-7; laterIndex += 1) {
    const duration = Number(shifted[laterIndex].durationMinutes)
    const available = delta < 0
      ? stintLimits[laterIndex] - duration
      : duration - minimum
    const change = Math.min(remaining, Math.max(0, available))
    shifted[laterIndex].durationMinutes = Number((duration + (delta < 0 ? change : -change)).toFixed(2))
    remaining = Number((remaining - change).toFixed(2))
  }

  return remaining > 1e-7 ? null : shifted
}

function allocateStintDurations({
  stintCount,
  totalTrackMinutes,
  planningMinimum,
  maxStint,
  firstStintMax,
  kartForStint,
  driverIds,
  driverMinimum,
  driverMaximum,
}) {
  const durations = Array(stintCount).fill(planningMinimum)
  let remaining = totalTrackMinutes - stintCount * planningMinimum
  if (remaining < -1e-7) return null

  const kartRank = new Map()
  kartForStint.forEach(kart => {
    if (!kartRank.has(kart.id)) kartRank.set(kart.id, kartRank.size)
  })
  const driverTotals = new Map()
  for (let index = 0; index < driverIds.length; index += 1) {
    const driverId = driverIds[index]
    driverTotals.set(driverId, (driverTotals.get(driverId) ?? 0) + planningMinimum)
  }

  while (remaining > 1e-7) {
    const driversNeedingMinimum = new Set(
      [...driverTotals]
        .filter(([, total]) => total < driverMinimum - 1e-7)
        .map(([driverId]) => driverId)
    )
    const candidates = durations
      .map((_, index) => index)
      .filter(index => {
        const driverRoom = driverMaximum
          ? driverMaximum - driverTotals.get(driverIds[index])
          : Number.POSITIVE_INFINITY
        const stintLimit = index === 0 ? firstStintMax : maxStint
        return driverRoom > 1e-7 && stintLimit - durations[index] > 1e-7
          && (driversNeedingMinimum.size === 0 || driversNeedingMinimum.has(driverIds[index]))
      })
      .sort((a, b) => {
        const kartOrder = kartRank.get(kartForStint[a].id) - kartRank.get(kartForStint[b].id)
        return kartOrder || driverTotals.get(driverIds[a]) - driverTotals.get(driverIds[b]) || a - b
      })

    const index = candidates[0]
    if (index === undefined) return null

    const driverId = driverIds[index]
    const driverRoom = driverMaximum
      ? driverMaximum - driverTotals.get(driverId)
      : Number.POSITIVE_INFINITY
    const stintLimit = index === 0 ? firstStintMax : maxStint
    const minimumNeeded = driversNeedingMinimum.size > 0
      ? driverMinimum - driverTotals.get(driverId)
      : Number.POSITIVE_INFINITY
    const addition = Math.min(
      remaining,
      stintLimit - durations[index],
      driverRoom,
      minimumNeeded
    )
    durations[index] += addition
    driverTotals.set(driverId, driverTotals.get(driverId) + addition)
    remaining -= addition
  }

  return durations
}

function assignDrivers({ durations, drivers, category, maximumMinutes }) {
  const totals = new Map(drivers.map(driver => [driver.id, 0]))
  const recentDrivers = []
  const driverIds = []

  for (const duration of durations) {
    const eligible = drivers.filter(driver => {
      if (maximumMinutes && totals.get(driver.id) + duration > maximumMinutes + 1e-7) return false
      if (recentDrivers[0] !== driver.id) return true
      return category !== 'SILVER' && !(recentDrivers.length > 1 && recentDrivers[1] === driver.id)
    })
    eligible.sort((a, b) => totals.get(a.id) - totals.get(b.id))
    const driver = eligible[0]
    if (!driver) return null

    totals.set(driver.id, totals.get(driver.id) + duration)
    driverIds.push(driver.id)
    recentDrivers.unshift(driver.id)
    recentDrivers.length = Math.min(recentDrivers.length, 2)
  }

  return { driverIds, totals }
}

function validateDriverAssignment({ durations, drivers, driverIds, minimumMinutes, maximumMinutes }) {
  const totals = new Map(drivers.map(driver => [driver.id, 0]))
  durations.forEach((duration, index) => {
    totals.set(driverIds[index], totals.get(driverIds[index]) + duration)
  })

  if (minimumMinutes && [...totals.values()].some(total => total < minimumMinutes - 1e-7)) return null
  if (maximumMinutes && [...totals.values()].some(total => total > maximumMinutes + 1e-7)) return null
  return { driverIds, totals }
}

function getPitClosures(durationHours, rules, directionRestartMinutes) {
  const raceMinutes = durationHours * 60
  const midpoint = raceMinutes / 2
  const restart = Number.isFinite(directionRestartMinutes) ? directionRestartMinutes : midpoint

  return [
    { start: 0, end: rules.pitClosureMinutes },
    { start: raceMinutes - rules.pitClosureMinutes, end: raceMinutes },
    {
      start: midpoint - rules.directionBufferMinutes,
      end: restart + rules.directionBufferMinutes,
    },
  ]
}

function keepPitsOutOfClosedWindows({
  durations,
  minimum,
  maxStint,
  firstStintMax,
  durationHours,
  pitMinutes,
  directionRestartMinutes,
}) {
  const rules = RACE_RULES[durationHours]
  const closures = getPitClosures(durationHours, rules, directionRestartMinutes)
  const limitFor = index => index === 0 ? firstStintMax : maxStint
  const maxAttempts = durations.length * closures.length * 3

  for (let attempt = 0; attempt < maxAttempts; attempt += 1) {
    let elapsed = 0
    let violation = null
    for (let index = 0; index < durations.length - 1; index += 1) {
      elapsed += durations[index]
      const closure = closures.find(item => elapsed >= item.start && elapsed <= item.end)
      if (closure) {
        violation = { index, elapsed, closure }
        break
      }
      elapsed += pitMinutes
    }

    if (!violation) return true

    const pitEntry = durations
      .slice(0, violation.index + 1)
      .reduce((sum, duration) => sum + duration, 0) + violation.index * pitMinutes
    const targets = [
      { minute: violation.closure.start - 0.01, direction: 'earlier' },
      { minute: violation.closure.end + 0.01, direction: 'later' },
    ].filter(target => target.minute >= 0 && target.minute <= durationHours * 60)
    let adjusted = false

    for (const target of targets) {
      const delta = Math.abs(target.minute - pitEntry)
      const sourceIndex = violation.index
      if (target.direction === 'earlier') {
        let laterCapacity = 0
        for (let index = sourceIndex + 1; index < durations.length; index += 1) {
          laterCapacity += limitFor(index) - durations[index]
        }
        if (durations[sourceIndex] - minimum + 1e-7 < delta || laterCapacity + 1e-7 < delta) continue

        durations[sourceIndex] -= delta
        let remaining = delta
        for (let index = sourceIndex + 1; index < durations.length && remaining > 1e-7; index += 1) {
          const addition = Math.min(remaining, limitFor(index) - durations[index])
          durations[index] += addition
          remaining -= addition
        }
        if (remaining > 1e-7) return false
        adjusted = true
      } else {
        let laterCapacity = 0
        for (let index = sourceIndex + 1; index < durations.length; index += 1) {
          laterCapacity += durations[index] - minimum
        }
        if (limitFor(sourceIndex) - durations[sourceIndex] + 1e-7 < delta || laterCapacity + 1e-7 < delta) continue

        durations[sourceIndex] += delta
        let remaining = delta
        for (let index = sourceIndex + 1; index < durations.length && remaining > 1e-7; index += 1) {
          const reduction = Math.min(remaining, durations[index] - minimum)
          durations[index] -= reduction
          remaining -= reduction
        }
        if (remaining > 1e-7) return false
        adjusted = true
      }

      if (adjusted) break
    }

    if (!adjusted) return false
  }
  return false
}

export function validateStrategy(plan) {
  const errors = []
  const warnings = []
  const durationHours = Number(plan.durationHours)
  const rules = RACE_RULES[durationHours] ?? RACE_RULES[6]
  const category = rules.requiredChanges[plan.category] ? plan.category : 'PRO'
  const track = TRACKS.find(item => item.id === plan.trackId) ?? TRACKS[0]
  const pitMinutes = track.minPitSeconds / 60
  const raceMinutes = durationHours * 60
  const firstStintMax = getFirstStintLimit(durationHours, category)
  const drivers = plan.drivers.filter(driver => driver.name.trim())
  const karts = plan.karts.filter(kart => kart.name.trim())
  const driverById = new Map(drivers.map(driver => [driver.id, driver]))
  const kartById = new Map(karts.map(kart => [kart.id, kart]))
  const rows = getScheduleRows(plan.stints, pitMinutes)
  const driverTotals = new Map(drivers.map(driver => [driver.id, 0]))

  if (!RACE_RULES[durationHours]) errors.push('Select a race duration from the championship schedule.')
  if (!rules.requiredChanges[plan.category]) errors.push('Select PRO, GOLD, or SILVER.')
  if (!TRACKS.some(item => item.id === plan.trackId)) errors.push('Select a circuit.')
  if (drivers.length < rules.minDrivers || drivers.length > rules.maxDrivers) {
    errors.push(`Enter ${rules.minDrivers}–${rules.maxDrivers} named drivers for this race.`)
  }
  if (karts.length < 2) errors.push('Enter at least two karts; a kart change is required at every stop.')
  if (plan.karts.some(kart => !kart.name.trim() || !Number.isFinite(Number(kart.lapSeconds)) || Number(kart.lapSeconds) <= 0)) {
    errors.push('Give every kart a name and a positive representative lap time.')
  }
  if (plan.stints.length === 0) errors.push('Generate a strategy or add a stint to begin.')

  const requiredStops = rules.requiredChanges[category] ?? 0
  const stopCount = Math.max(0, plan.stints.length - 1)
  if (stopCount < requiredStops) {
    errors.push(`This plan has ${stopCount} stops; ${category} requires at least ${requiredStops}.`)
  }

  let priorDriverId = null
  let consecutiveDriverStints = 0
  let priorKartId = null
  for (const row of rows) {
    const stint = plan.stints[row.index]
    const duration = Number(stint.durationMinutes)
    if (!Number.isFinite(duration) || duration <= 0) {
      errors.push(`Stint ${row.index + 1} needs a positive duration.`)
      continue
    }

    const stintLimit = row.index === 0 ? firstStintMax : rules.maxStint
    if (duration > stintLimit + 1e-7) {
      errors.push(`Stint ${row.index + 1} exceeds its ${stintLimit}-minute limit.`)
    }
    if (duration < rules.officialMinStint) {
      errors.push(`Stint ${row.index + 1} is below the official ${rules.officialMinStint}-minute minimum.`)
    } else if (duration < Number(plan.minPlannedStint)) {
      warnings.push(`Stint ${row.index + 1} is below your planning floor (not a championship minimum).`)
    }

    const driver = driverById.get(stint.driverId)
    if (!driver) {
      errors.push(`Choose a valid driver for stint ${row.index + 1}.`)
    } else {
      driverTotals.set(driver.id, driverTotals.get(driver.id) + duration)
      consecutiveDriverStints = driver.id === priorDriverId ? consecutiveDriverStints + 1 : 1
      if (category === 'SILVER' && driver.id === priorDriverId) {
        errors.push('SILVER requires a driver change at every race pit stop.')
      } else if (category !== 'SILVER' && consecutiveDriverStints > 2) {
        errors.push('PRO/GOLD drivers may do at most two consecutive stints.')
      }
      priorDriverId = driver.id
    }

    if (!kartById.has(stint.kartId)) {
      errors.push(`Choose a valid kart for stint ${row.index + 1}.`)
    } else if (stint.kartId === priorKartId) {
      errors.push(`Change kart at the stop before stint ${row.index + 1}.`)
    }
    priorKartId = stint.kartId
  }

  const scheduledMinutes = rows.length > 0
    ? rows[rows.length - 1].endMinutes
    : 0
  if (Math.abs(scheduledMinutes - raceMinutes) > 0.05) {
    errors.push(`The stints and minimum pit times total ${formatClock(scheduledMinutes)}; target is ${formatClock(raceMinutes)}.`)
  }

  const driverLimits = getDriverTimeLimits(durationHours, drivers.length)
  for (const driver of drivers) {
    const total = driverTotals.get(driver.id) ?? 0
    if (driverLimits.minimum && total < driverLimits.minimum - 1e-7) {
      errors.push(`${driver.name} needs at least ${driverLimits.minimum} minutes of total driving.`)
    }
    if (driverLimits.maximum && total > driverLimits.maximum + 1e-7) {
      errors.push(`${driver.name} exceeds the ${driverLimits.maximum}-minute total-driving limit.`)
    }
  }

  const midpoint = raceMinutes / 2
  const restart = Number(plan.directionRestartMinutes)
  const restartTime = Number.isFinite(restart) ? restart : midpoint
  if (!Number.isFinite(restart) || restart < midpoint || restart > raceMinutes) {
    errors.push(`Set the direction-change restart between ${formatClock(midpoint)} and ${formatClock(raceMinutes)}.`)
  }
  const closures = [
    { start: 0, end: rules.pitClosureMinutes, label: 'start-of-race closure' },
    { start: raceMinutes - rules.pitClosureMinutes, end: raceMinutes, label: 'end-of-race closure' },
    {
      start: midpoint - rules.directionBufferMinutes,
      end: restartTime + rules.directionBufferMinutes,
      label: 'direction-change closure',
    },
  ]
  for (const row of rows) {
    if (row.pitEntryMinutes === null) continue
    const closure = closures.find(item => row.pitEntryMinutes >= item.start && row.pitEntryMinutes <= item.end)
    if (closure) errors.push(`Pit ${row.index + 1} falls inside the ${closure.label}; move the stint boundary.`)
  }

  return {
    errors: [...new Set(errors)],
    warnings: [...new Set(warnings)],
    rows,
    driverTotals,
    driverLimits,
    pitMinutes,
    scheduledMinutes,
    raceMinutes,
    requiredStops,
    firstStintMax,
    rules,
    track,
  }
}
