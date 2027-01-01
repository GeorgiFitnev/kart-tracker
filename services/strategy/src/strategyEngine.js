import { getWeatherAt, parseVenueLocalDateTime } from './weather.js'

export class StrategyRequestError extends Error { }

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

export function getPlanRules(plan) {
  if (plan?.blueprintId === 'manual') {
    const durationMinutes = Number(plan.durationHours) * 60
    return {
      maxStint: Number.isFinite(durationMinutes) ? durationMinutes : 0,
      firstStint: {},
      requiredChanges: {},
      minDrivers: 1,
      maxDrivers: null,
      pitClosureMinutes: 0,
      directionBufferMinutes: 0,
      officialMinStint: 0,
    }
  }
  return RACE_RULES[Number(plan?.durationHours)]
}

export function getPlanFirstStintLimit(plan) {
  if (plan?.blueprintId === 'manual') return getPlanRules(plan)?.maxStint ?? 0
  return getFirstStintLimit(plan?.durationHours, plan?.category)
}

export function getPlanDriverTimeLimits(plan, driverCount) {
  if (plan?.blueprintId === 'manual') return { minimum: 0, maximum: 0 }
  return getDriverTimeLimits(Number(plan?.durationHours), driverCount)
}

export function formatClock(minutes) {
  if (!Number.isFinite(minutes) || minutes < 0) return '—'
  const totalSeconds = Math.round(minutes * 60)
  const hours = Math.floor(totalSeconds / 3600)
  const mins = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  return `${String(hours).padStart(2, '0')}:${String(mins).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

export function estimateStintLaps(durationMinutes, averageLapMs) {
  if (!Number.isFinite(Number(durationMinutes)) || Number(durationMinutes) <= 0) return null
  if (!Number.isFinite(Number(averageLapMs)) || Number(averageLapMs) <= 0) return null
  return Math.floor(Number(durationMinutes) * 60_000 / Number(averageLapMs))
}

export function buildRaceState({
  session,
  setup,
  pitStops = [],
  laps = [],
  raceClock = null,
  now = Date.now(),
}) {
  const startedAt = session?.startedAt == null ? null : new Date(session.startedAt).getTime()
  const durationMinutes = Number(setup?.durationHours) * 60
  const officialElapsed = raceClock?.elapsedMinutes != null
    ? Number(raceClock.elapsedMinutes)
    : Number.isFinite(startedAt) ? Math.max(0, (now - startedAt) / 60_000) : 0
  const elapsedMinutes = Number.isFinite(durationMinutes) && durationMinutes > 0
    ? Math.min(durationMinutes, Math.max(0, officialElapsed))
    : Math.max(0, officialElapsed)

  const ownStops = pitStops.filter(stop => stop.kartNumber == null
    || String(stop.kartNumber) === String(session?.kartNumber))
  const recordedStops = ownStops.filter(stop => stop.entryTime != null).length
  const stopsDone = Math.max(
    recordedStops,
    Math.max(0, Math.floor(Number(session?.reportedPitStopCount) || 0))
  )

  const clean = laps
    .filter(lap => lap.kartNumber == null || String(lap.kartNumber) === String(session?.kartNumber))
    .filter(lap => !lap.pitLap)
    .sort((a, b) => Number(a.lapNumber) - Number(b.lapNumber))
  const recentClean = clean.slice(-15).filter(lap => lap.lapTimeMs > 0)
  const mean = values => values.length
    ? values.reduce((sum, value) => sum + value, 0) / values.length
    : null
  const avgLapSeconds = recentClean.length >= 5
    ? mean(recentClean.map(lap => lap.lapTimeMs)) / 1000
    : clean.length > 0
      ? mean(clean.map(lap => lap.lapTimeMs)) / 1000
      : null

  const orderedStops = ownStops
    .filter(stop => stop.entryTime != null)
    .sort((a, b) => new Date(a.entryTime).getTime() - new Date(b.entryTime).getTime())
  const completedStints = orderedStops.map((stop, index) => {
    const start = index === 0
      ? (Number.isFinite(startedAt) ? startedAt : now)
      : new Date(orderedStops[index - 1].exitTime ?? orderedStops[index - 1].entryTime).getTime()
    const end = new Date(stop.entryTime).getTime()
    const stintLaps = laps.filter(lap =>
      lap.lapNumber != null
      && lap.timestamp != null
      && new Date(lap.timestamp).getTime() >= start
      && new Date(lap.timestamp).getTime() <= end
    )
    return {
      startRaceMinutes: Math.max(0, (start - (Number.isFinite(startedAt) ? startedAt : now)) / 60_000),
      endRaceMinutes: Math.max(0, (end - (Number.isFinite(startedAt) ? startedAt : now)) / 60_000),
      driver: stop.driverName ?? stop.driver ?? 'unknown',
      actualLaps: stintLaps.length,
      averageLapSeconds: mean(stintLaps.map(lap => lap.lapTimeMs).filter(value => value > 0)) / 1000,
    }
  })

  const lastStop = orderedStops.at(-1)
  const openStop = pitStops.find(stop => stop.exitTime == null)
  const lastOutTime = [...orderedStops].reverse().find(stop => stop.exitTime != null)?.exitTime
  const currentStart = openStop?.entryTime ?? lastOutTime ?? (Number.isFinite(startedAt) ? new Date(startedAt).toISOString() : null)
  const currentStartMs = currentStart == null ? now : new Date(currentStart).getTime()
  const currentStint = {
    start: currentStart,
    elapsedMinutes: Math.max(0, (now - (Number.isFinite(currentStartMs) ? currentStartMs : now)) / 60_000),
    driver: lastStop?.driverName ?? lastStop?.driver ?? 'unknown',
    isFirst: orderedStops.length === 0,
  }

  return {
    stopsDone,
    completedStints,
    currentStint,
    elapsedRaceMinutes: elapsedMinutes,
    remainingRaceMinutes: Math.max(0, (durationMinutes || 0) - elapsedMinutes),
    elapsedRaceSource: raceClock?.elapsedMinutes != null
      ? (raceClock.source ?? 'feed')
      : Number.isFinite(startedAt) ? 'session start' : 'unknown',
    avgLapSeconds: avgLapSeconds ?? null,
    driverTotals: {},
  }
}

export function buildRaceProgress({
  session,
  pitStops,
  openPitStop,
  durationHours,
  minPitMinutes,
  plan,
  now = Date.now(),
}) {
  const startedAt = session?.startedAt == null ? NaN : new Date(session.startedAt).getTime()
  if (!session?.id || !Number.isFinite(startedAt)) return null

  const elapsedMinutes = Math.min(
    Number(durationHours) * 60,
    Math.max(0, (now - startedAt) / 60_000)
  )
  const recordedStops = new Map()
  for (const stop of [...pitStops, ...(openPitStop ? [openPitStop] : [])]) {
    const entryTime = stop.entryTime == null ? NaN : new Date(stop.entryTime).getTime()
    if (stop.id != null && Number.isFinite(entryTime) && entryTime <= now) {
      recordedStops.set(stop.id, { ...stop, entryTime })
    }
  }

  const currentStop = openPitStop?.id == null ? null : recordedStops.get(openPitStop.id)
  const currentPitElapsed = currentStop
    ? Math.max(0, (now - currentStop.entryTime) / 60_000)
    : minPitMinutes
  const priorProgress = plan.raceProgress?.sessionId === session.id
    ? plan.raceProgress
    : null
  const pitStopsCompleted = Math.max(recordedStops.size, priorProgress?.pitStopsCompleted ?? 0)
  const completedDriverMinutes = { ...(priorProgress?.completedDriverMinutes ?? {}) }
  const recentDriverIds = [...(priorProgress?.recentDriverIds ?? [])]
  let consecutiveDriverStints = priorProgress?.consecutiveDriverStints ?? 0
  let lastKartId = priorProgress?.lastKartId ?? null
  const orderedStops = [...recordedStops.values()].sort((a, b) => a.entryTime - b.entryTime)
  const previousStopCount = priorProgress?.pitStopsCompleted ?? 0
  const newlyEnteredStops = priorProgress ? orderedStops.slice(previousStopCount) : []
  let latestExitTime = orderedStops
    .slice(0, previousStopCount)
    .reduce((latest, stop) => {
      const exitTime = stop.exitTime == null ? NaN : new Date(stop.exitTime).getTime()
      return Number.isFinite(exitTime) ? Math.max(latest, exitTime) : latest
    }, startedAt)
  const accountedThrough = priorProgress
    ? startedAt + priorProgress.elapsedMinutes * 60_000
    : now

  newlyEnteredStops.forEach((stop, index) => {
    const stint = plan.stints[index]
    const stintStart = Math.max(accountedThrough, latestExitTime)
    if (stint?.driverId) {
      if (stop.entryTime > stintStart) {
        completedDriverMinutes[stint.driverId] = (Number(completedDriverMinutes[stint.driverId]) || 0)
          + (stop.entryTime - stintStart) / 60_000
      }
      if (stint.driverId === recentDriverIds[0]) {
        consecutiveDriverStints += 1
      } else {
        recentDriverIds.unshift(stint.driverId)
        recentDriverIds.length = Math.min(2, recentDriverIds.length)
        consecutiveDriverStints = 1
      }
    }
    lastKartId = stint?.kartId ?? lastKartId
    const exitTime = stop.exitTime == null ? NaN : new Date(stop.exitTime).getTime()
    latestExitTime = Number.isFinite(exitTime) && exitTime <= now ? exitTime : stop.entryTime
  })

  const activeStint = !currentStop && priorProgress
    ? plan.stints[newlyEnteredStops.length]
    : null
  const activeStintStart = Math.max(accountedThrough, latestExitTime)
  if (activeStint?.driverId && !currentStop && now > activeStintStart) {
    completedDriverMinutes[activeStint.driverId] = (Number(completedDriverMinutes[activeStint.driverId]) || 0)
      + (now - activeStintStart) / 60_000
  }

  return {
    sessionId: session.id,
    elapsedMinutes,
    pitStopsCompleted,
    currentPitRemainingMinutes: currentStop
      ? Math.max(0, minPitMinutes - currentPitElapsed)
      : 0,
    completedDriverMinutes,
    recentDriverIds,
    consecutiveDriverStints,
    lastKartId,
    currentDriverId: activeStint?.driverId ?? null,
    currentKartId: activeStint?.kartId ?? null,
  }
}

export function getScheduleRows(stints, pitMinutes, startOffsetMinutes = 0) {
  let elapsedMinutes = startOffsetMinutes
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

export function buildStrategyRows(plan, raceState = null) {
  const completed = (raceState?.completedStints ?? []).map((stint, index) => ({
    id: `completed-${index + 1}`,
    status: 'completed',
    startMinutes: stint.startRaceMinutes,
    endMinutes: stint.endRaceMinutes,
    driverName: stint.driver,
    durationMinutes: Math.max(0, stint.endRaceMinutes - stint.startRaceMinutes),
    actualLaps: stint.actualLaps,
    averageLapSeconds: stint.averageLapSeconds,
  }))
  const pitMinutes = (TRACKS.find(track => track.id === plan.trackId)?.minPitSeconds ?? 0) / 60
  const startOffset = raceState?.elapsedRaceMinutes
    ?? normalizeRaceProgress(plan.raceProgress, Number(plan.durationHours) * 60, pitMinutes).startOffsetMinutes
  const future = getScheduleRows(plan.stints, pitMinutes, startOffset).map((stint, index) => ({
    ...stint,
    status: index === 0 ? 'current' : 'planned',
  }))
  return [...completed, ...future]
}

export function isPlanOutdated(plan, raceState) {
  if (!plan?.generatedSettings || !raceState) return false
  const basis = plan.regenerationBasis
  if (!basis) return false
  return Math.max(0, Number(basis.stopsDone) || 0)
    !== Math.max(0, Number(raceState.stopsDone) || 0)
}

export function shouldRegeneratePit(lastStopId, nextStopId) {
  return nextStopId != null && String(nextStopId) !== String(lastStopId ?? '')
}

export function generateStrategy(plan) {
  if (plan.blueprintId === 'manual') {
    throw new StrategyRequestError(
      'Automatic generation is unavailable without championship rules. Add and edit stints manually.')
  }
  const durationHours = Number(plan.durationHours)
  const rules = getPlanRules(plan)
  const category = plan.category
  const track = TRACKS.find(item => item.id === plan.trackId)
  const drivers = plan.drivers.filter(driver => driver.name.trim())

  if (!rules) throw new StrategyRequestError('Choose a supported race duration.')
  if (!rules.requiredChanges[category]) throw new StrategyRequestError('Choose a valid championship category.')
  if (!track) throw new StrategyRequestError('Choose a circuit.')
  if (drivers.length < rules.minDrivers || drivers.length > rules.maxDrivers) {
    throw new StrategyRequestError(`This race requires ${rules.minDrivers}–${rules.maxDrivers} drivers.`)
  }
  const pitMinutes = track.minPitSeconds / 60
  const raceMinutes = durationHours * 60
  const maxStint = rules.maxStint
  const progress = normalizeRaceProgress(plan.raceProgress, raceMinutes, pitMinutes)
  const remainingMinutes = raceMinutes - progress.startOffsetMinutes
  if (remainingMinutes <= 1e-8) {
    throw new StrategyRequestError('The race has ended; there is no remaining strategy to generate.')
  }
  const firstStintMax = progress.elapsedMinutes === 0 && progress.pitStopsCompleted === 0
    ? getFirstStintLimit(durationHours, category)
    : maxStint
  const stintCountNeededForMaxTime = 1 + Math.ceil(
    Math.max(0, remainingMinutes - firstStintMax - 1e-8) / (maxStint + pitMinutes)
  )
  const requiredStintCount = Math.max(0, rules.requiredChanges[category] - progress.pitStopsCompleted) + 1

  const officialMinimum = rules.officialMinStint
  const technicalFloor = Number(plan.shortestStintMinutes)
  const lapTechnicalFloor = Number(plan.averageLapMs) > 0
    ? 2 * Number(plan.averageLapMs) / 60_000
    : 0
  const planningMinimum = Math.max(
    officialMinimum,
    lapTechnicalFloor,
    Number.isFinite(technicalFloor) && technicalFloor > 0
      ? technicalFloor
      : Number(plan.minPlannedStint) > 0 ? Number(plan.minPlannedStint) : 1
  )
  if (planningMinimum > maxStint) {
    throw new StrategyRequestError(`The planning floor must not exceed the ${maxStint}-minute stint limit.`)
  }

  const driverLimits = getDriverTimeLimits(durationHours, drivers.length)
  const driverMinimumById = new Map()
  const driverMaximumById = new Map()
  for (const driver of drivers) {
    const alreadyDriven = Number(progress.completedDriverMinutes[driver.id]) || 0
    driverMinimumById.set(driver.id, Math.max(0, driverLimits.minimum - alreadyDriven))
    driverMaximumById.set(
      driver.id,
      driverLimits.maximum ? Math.max(0, driverLimits.maximum - alreadyDriven) : null
    )
  }
  const minimumStintCount = Math.max(requiredStintCount, stintCountNeededForMaxTime)
  const maximumStintCount = Math.floor((remainingMinutes + pitMinutes) / (planningMinimum + pitMinutes))
  for (let stintCount = minimumStintCount; stintCount <= maximumStintCount; stintCount += 1) {
    const pitStops = stintCount - 1
    const totalTrackMinutes = remainingMinutes - pitStops * pitMinutes
    if (totalTrackMinutes < stintCount * planningMinimum) break

    const baseDurations = Array(stintCount).fill(planningMinimum)
    const baseAssignment = assignDrivers({
      durations: baseDurations,
      drivers,
      category,
      maximumMinutesByDriver: driverMaximumById,
      priorDriverIds: progress.recentDriverIds,
      currentDriverId: progress.currentDriverId,
    })
    if (!baseAssignment) continue

    const durations = allocateStintDurations({
      stintCount,
      totalTrackMinutes,
      planningMinimum,
      maxStint,
      firstStintMax,
      driverIds: baseAssignment.driverIds,
      driverMinimumById,
      driverMaximumById,
    })
    if (!durations) continue

    const scheduleIsLegal = keepPitsOutOfClosedWindows({
      durations,
      minimum: planningMinimum,
      maxStint,
      firstStintMax,
      progress,
      durationHours,
      pitMinutes,
      directionRestartMinutes: Number(plan.directionRestartMinutes),
    })
    if (!scheduleIsLegal) continue

    const assigned = validateDriverAssignment({
      durations,
      drivers,
      driverIds: baseAssignment.driverIds,
      minimumMinutesByDriver: driverMinimumById,
      maximumMinutesByDriver: driverMaximumById,
    })
    if (!assigned) continue

    return durations.map((durationMinutes, index) => ({
      id: `generated-${index + 1}`,
      driverId: assigned.driverIds[index],
      durationMinutes: Number(durationMinutes.toFixed(2)),
    }))
  }

  throw new StrategyRequestError(
    'No schedule fits the required changes, stint, driver-time, and closed-pit rules. Adjust the setup or edit the plan manually.')
}

export function applyRainAwareStrategy(plan, forecast, raceLocation = null) {
  const track = TRACKS.find(item => item.id === plan.trackId)
  const timeZone = raceLocation?.timeZone ?? track?.timeZone
  const raceStart = timeZone && parseVenueLocalDateTime(plan.raceStartLocal, timeZone)
  if (!raceStart || !forecast?.hours?.length || validateStrategy(plan).errors.length > 0) {
    return { stints: plan.stints, adjustments: [] }
  }

  const rules = getPlanRules(plan)
  const minimum = Math.max(
    rules.officialMinStint,
    Number(plan.averageLapMs) > 0 ? 2 * Number(plan.averageLapMs) / 60_000 : 0,
    Number(plan.shortestStintMinutes) > 0
      ? Number(plan.shortestStintMinutes)
      : Number(plan.minPlannedStint) > 0 ? Number(plan.minPlannedStint) : 1
  )
  const progress = normalizeRaceProgress(plan.raceProgress, Number(plan.durationHours) * 60, track.minPitSeconds / 60)
  const firstStintMax = progress.elapsedMinutes === 0 && progress.pitStopsCompleted === 0
    ? getPlanFirstStintLimit(plan)
    : rules.maxStint
  const pitMinutes = track.minPitSeconds / 60
  let stints = plan.stints.map(stint => ({ ...stint }))
  const adjustments = []

  for (let index = 0; index < stints.length - 1; index += 1) {
    const rows = getScheduleRows(stints, pitMinutes, progress.startOffsetMinutes)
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
  driverIds,
  driverMinimumById,
  driverMaximumById,
}) {
  const durations = Array(stintCount).fill(planningMinimum)
  let remaining = totalTrackMinutes - stintCount * planningMinimum
  if (remaining < -1e-7) return null
  const driverTotals = new Map()
  for (let index = 0; index < driverIds.length; index += 1) {
    const driverId = driverIds[index]
    driverTotals.set(driverId, (driverTotals.get(driverId) ?? 0) + planningMinimum)
  }

  while (remaining > 1e-7) {
    const driversNeedingMinimum = new Set(
      [...driverTotals]
        .filter(([driverId, total]) => total < driverMinimumById.get(driverId) - 1e-7)
        .map(([driverId]) => driverId)
    )
    const candidates = durations
      .map((_, index) => index)
      .filter(index => {
        const maximum = driverMaximumById.get(driverIds[index])
        const driverRoom = maximum == null
          ? Number.POSITIVE_INFINITY
          : maximum - driverTotals.get(driverIds[index])
        const stintLimit = index === 0 ? firstStintMax : maxStint
        return driverRoom > 1e-7 && stintLimit - durations[index] > 1e-7
          && (driversNeedingMinimum.size === 0 || driversNeedingMinimum.has(driverIds[index]))
      })
      .sort((a, b) => {
        return driverTotals.get(driverIds[a]) - driverTotals.get(driverIds[b]) || a - b
      })

    const index = candidates[0]
    if (index === undefined) return null

    const driverId = driverIds[index]
    const maximum = driverMaximumById.get(driverId)
    const driverRoom = maximum == null
      ? Number.POSITIVE_INFINITY
      : maximum - driverTotals.get(driverId)
    const stintLimit = index === 0 ? firstStintMax : maxStint
    const minimumNeeded = driversNeedingMinimum.size > 0
      ? driverMinimumById.get(driverId) - driverTotals.get(driverId)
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

function assignDrivers({
  durations,
  drivers,
  category,
  maximumMinutesByDriver,
  priorDriverIds = [],
  currentDriverId = null,
}) {
  const totals = new Map(drivers.map(driver => [driver.id, 0]))
  const recentDrivers = [...priorDriverIds]
  const driverIds = []

  for (let stintIndex = 0; stintIndex < durations.length; stintIndex += 1) {
    const duration = durations[stintIndex]
    const eligible = drivers.filter(driver => {
      const maximum = maximumMinutesByDriver.get(driver.id)
      if (maximum != null && totals.get(driver.id) + duration > maximum + 1e-7) return false
      if (stintIndex === 0 && currentDriverId && driver.id !== currentDriverId) return false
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

function validateDriverAssignment({
  durations,
  drivers,
  driverIds,
  minimumMinutesByDriver,
  maximumMinutesByDriver,
}) {
  const totals = new Map(drivers.map(driver => [driver.id, 0]))
  durations.forEach((duration, index) => {
    totals.set(driverIds[index], totals.get(driverIds[index]) + duration)
  })

  for (const driver of drivers) {
    const total = totals.get(driver.id)
    const minimum = minimumMinutesByDriver.get(driver.id)
    const maximum = maximumMinutesByDriver.get(driver.id)
    if (total < minimum - 1e-7 || (maximum != null && total > maximum + 1e-7)) return null
  }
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
  progress,
  durationHours,
  pitMinutes,
  directionRestartMinutes,
}) {
  const rules = RACE_RULES[durationHours]
  const closures = getPitClosures(durationHours, rules, directionRestartMinutes)
  const limitFor = index => index === 0 ? firstStintMax : maxStint
  const maxAttempts = durations.length * closures.length * 3

  for (let attempt = 0; attempt < maxAttempts; attempt += 1) {
    let elapsed = progress.startOffsetMinutes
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
      .reduce((sum, duration) => sum + duration, progress.startOffsetMinutes)
      + violation.index * pitMinutes
    const targets = [
      { minute: violation.closure.start - 0.01, direction: 'earlier' },
      { minute: violation.closure.end + 0.01, direction: 'later' },
    ].filter(target => target.minute >= progress.startOffsetMinutes && target.minute <= durationHours * 60)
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
  const manualSetup = plan.blueprintId === 'manual'
  const rules = getPlanRules(plan) ?? RACE_RULES[6]
  const category = rules.requiredChanges[plan.category] ? plan.category : 'PRO'
  const track = TRACKS.find(item => item.id === plan.trackId) ?? TRACKS[0]
  const pitMinutes = track.minPitSeconds / 60
  const raceMinutes = durationHours * 60
  const progress = normalizeRaceProgress(plan.raceProgress, raceMinutes, pitMinutes)
  const firstStintMax = progress.elapsedMinutes === 0 && progress.pitStopsCompleted === 0
    ? getPlanFirstStintLimit({ ...plan, category })
    : rules.maxStint
  const drivers = plan.drivers.filter(driver => driver.name.trim())
  const driverById = new Map(drivers.map(driver => [driver.id, driver]))
  const rows = getScheduleRows(plan.stints, pitMinutes, progress.startOffsetMinutes)
  const driverTotals = new Map(drivers.map(driver => [
    driver.id,
    Number(progress.completedDriverMinutes[driver.id]) || 0,
  ]))

  if (manualSetup) {
    if (!Number.isInteger(durationHours) || durationHours < 1 || durationHours > 48) {
      errors.push('Set a manual race duration between 1 and 48 hours.')
    }
  } else {
    if (!RACE_RULES[durationHours]) errors.push('Select a race duration from the championship schedule.')
    if (!rules.requiredChanges[plan.category]) errors.push('Select PRO, GOLD, or SILVER.')
  }
  if (!TRACKS.some(item => item.id === plan.trackId)) errors.push('Select a circuit.')
  if (drivers.length < rules.minDrivers || (rules.maxDrivers != null && drivers.length > rules.maxDrivers)) {
    errors.push(rules.maxDrivers == null
      ? `Enter at least ${rules.minDrivers} named driver for this race.`
      : `Enter ${rules.minDrivers}–${rules.maxDrivers} named drivers for this race.`)
  }
  if (plan.stints.length === 0) errors.push('Generate a strategy or add a stint to begin.')

  const requiredStops = rules.requiredChanges[category] ?? 0
  const stopCount = Math.max(0, plan.stints.length - 1) + progress.pitStopsCompleted
  if (stopCount < requiredStops) {
    errors.push(`This plan has ${stopCount} stops; ${category} requires at least ${requiredStops}.`)
  }

  let priorDriverId = progress.recentDriverIds[0] ?? null
  let consecutiveDriverStints = progress.consecutiveDriverStints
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
    } else if (duration < (Number(plan.shortestStintMinutes) > 0
      ? Number(plan.shortestStintMinutes)
      : Number(plan.minPlannedStint))) {
      warnings.push(`Stint ${row.index + 1} is below your planning floor (not a championship minimum).`)
    }

    const driver = driverById.get(stint.driverId)
    if (!driver) {
      errors.push(`Choose a valid driver for stint ${row.index + 1}.`)
    } else {
      driverTotals.set(driver.id, driverTotals.get(driver.id) + duration)
      consecutiveDriverStints = driver.id === priorDriverId ? consecutiveDriverStints + 1 : 1
      if (!manualSetup && category === 'SILVER' && driver.id === priorDriverId) {
        errors.push('SILVER requires a driver change at every race pit stop.')
      } else if (!manualSetup && category !== 'SILVER' && consecutiveDriverStints > 2) {
        errors.push('PRO/GOLD drivers may do at most two consecutive stints.')
      }
      priorDriverId = driver.id
    }
  }

  const scheduledMinutes = rows.length > 0
    ? rows[rows.length - 1].endMinutes
    : 0
  if (Math.abs(scheduledMinutes - raceMinutes) > 0.05) {
    errors.push(`The stints and minimum pit times total ${formatClock(scheduledMinutes)}; target is ${formatClock(raceMinutes)}.`)
  }

  const driverLimits = getPlanDriverTimeLimits(plan, drivers.length)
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
  if (!manualSetup && (!Number.isFinite(restart) || restart < midpoint || restart > raceMinutes)) {
    errors.push(`Set the direction-change restart between ${formatClock(midpoint)} and ${formatClock(raceMinutes)}.`)
  }
  const closures = manualSetup ? [] : [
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

function normalizeRaceProgress(progress, raceMinutes, pitMinutes) {
  const elapsedMinutes = Math.min(
    raceMinutes,
    Math.max(0, Number(progress?.elapsedMinutes) || 0)
  )
  const currentPitRemainingMinutes = Math.min(
    pitMinutes,
    Math.max(0, Number(progress?.currentPitRemainingMinutes) || 0)
  )
  const pitStopsCompleted = Math.max(0, Math.floor(Number(progress?.pitStopsCompleted) || 0))
  const completedDriverMinutes = progress?.completedDriverMinutes
    && typeof progress.completedDriverMinutes === 'object'
    ? progress.completedDriverMinutes
    : {}
  const recentDriverIds = Array.isArray(progress?.recentDriverIds)
    ? progress.recentDriverIds.filter(id => typeof id === 'string').slice(0, 2)
    : []
  return {
    elapsedMinutes,
    currentPitRemainingMinutes,
    pitStopsCompleted,
    completedDriverMinutes,
    recentDriverIds,
    consecutiveDriverStints: Math.max(0, Number(progress?.consecutiveDriverStints) || 0),
    lastKartId: typeof progress?.lastKartId === 'string' ? progress.lastKartId : null,
    currentDriverId: typeof progress?.currentDriverId === 'string' ? progress.currentDriverId : null,
    currentKartId: typeof progress?.currentKartId === 'string' ? progress.currentKartId : null,
    startOffsetMinutes: Math.min(raceMinutes, elapsedMinutes + currentPitRemainingMinutes),
  }
}
