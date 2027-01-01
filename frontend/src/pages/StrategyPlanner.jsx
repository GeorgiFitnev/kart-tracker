import { lazy, Suspense, useEffect, useRef, useState } from 'react'
import styles from './StrategyPlanner.module.css'
import {
  buildRaceState,
  buildRaceProgress,
  RACE_RULES,
  TRACKS,
  estimateStintLaps,
  formatClock,
  getPlanDriverTimeLimits,
  getPlanFirstStintLimit,
  getPlanRules,
  isPlanOutdated,
  shouldRegeneratePit,
} from '../utils/strategy'
import {
  formatVenueDateTimeLocal,
  formatVenueTime,
  getDefaultRaceStart,
  getRaceForecastHours,
  getWeatherAt,
  getWeatherConditionLabel,
  normalizeWeatherForecast,
  parseVenueLocalDateTime,
} from '../utils/weather'
import { getEffectiveRaceStartTimestamp } from '../utils/timingMessages'
import { WeatherIcon } from '../components/WeatherIcon'
import { StrategyAPI, TimingAPI } from '../services/api'

const WeatherLocationPicker = lazy(() =>
  import('../components/WeatherLocationPicker')
    .then(module => ({ default: module.WeatherLocationPicker })))

const STORAGE_KEY = 'karttracker.pit-strategy.v2'
const LEGACY_STORAGE_KEY = 'karttracker.pit-strategy.v1'

function createDefaultPlan(timeZone = TRACKS[0].timeZone, raceSetup = null) {
  return {
    durationHours: raceSetup?.durationHours ?? 6,
    blueprintId: raceSetup?.blueprintId ?? 'manual',
    category: 'PRO',
    trackId: raceSetup?.trackId ?? 'haskovo',
    weatherLocation: null,
    raceStartLocal: getDefaultRaceStart(timeZone),
    minPlannedStint: 10,
    shortestStintMinutes: 10,
    directionRestartMinutes: 180,
    drivers: [],
    stints: [],
    generatedSettings: null,
    autoRegenerate: true,
    regenerationBasis: null,
  }
}

function isPlan(value) {
  return value && typeof value === 'object'
    && Array.isArray(value.drivers)
    && value.drivers.every(driver => driver && typeof driver.id === 'string' && typeof driver.name === 'string')
    && Array.isArray(value.stints)
    && value.stints.every(stint => stint && typeof stint.id === 'string')
}

function isValidWeatherLocation(location) {
  return location
    && Number.isFinite(location.latitude)
    && location.latitude >= -90
    && location.latitude <= 90
    && Number.isFinite(location.longitude)
    && location.longitude >= -180
    && location.longitude <= 180
}

function loadSavedPlan(timeZone, raceSetup = null) {
  try {
    const saved = window.localStorage.getItem(STORAGE_KEY) ?? window.localStorage.getItem(LEGACY_STORAGE_KEY)
    if (!saved) return { plan: createDefaultPlan(timeZone, raceSetup), warning: '' }
    const parsed = JSON.parse(saved)
    if (!isPlan({ ...parsed, karts: undefined, drivers: parsed.drivers })) {
      return { plan: createDefaultPlan(timeZone, raceSetup), warning: 'Saved strategy data was invalid; a new plan was loaded.' }
    }
    const migrated = { ...parsed }
    delete migrated.karts
    migrated.weatherLocation = isValidWeatherLocation(parsed.weatherLocation)
      ? {
          latitude: parsed.weatherLocation.latitude,
          longitude: parsed.weatherLocation.longitude,
          name: typeof parsed.weatherLocation.name === 'string'
            ? parsed.weatherLocation.name
            : 'Pinned location',
        }
      : null
    migrated.shortestStintMinutes = Number(parsed.shortestStintMinutes)
      || Number(parsed.minPlannedStint)
      || 10
    migrated.stints = (parsed.stints ?? []).map(stint => {
      const next = { ...stint }
      delete next.kartId
      delete next.kartForStint
      delete next.kartRank
      return next
    })
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(migrated))
    return {
      plan: { ...createDefaultPlan(timeZone, raceSetup), ...migrated },
      warning: '',
    }
  } catch (error) {
    if (error instanceof SyntaxError) {
      return { plan: createDefaultPlan(timeZone, raceSetup), warning: 'Saved strategy data could not be read; a new plan was loaded.' }
    }
    if (error instanceof DOMException) {
      return { plan: createDefaultPlan(timeZone, raceSetup), warning: `Local storage is unavailable: ${error.message}` }
    }
    throw error
  }
}

function createId(prefix) {
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
}

function settingsFor(plan) {
  return {
    durationHours: Number(plan.durationHours),
    blueprintId: plan.blueprintId,
    category: plan.category,
    trackId: plan.trackId,
    raceStartLocal: plan.raceStartLocal,
    shortestStintMinutes: Number(plan.shortestStintMinutes),
    directionRestartMinutes: Number(plan.directionRestartMinutes),
    drivers: plan.drivers.map(driver => ({ id: driver.id, name: driver.name })),
  }
}

function sameSettings(a, b) {
  return a && b && JSON.stringify(a) === JSON.stringify(b)
}

function emptyValidation(plan) {
  const durationHours = Number(plan.durationHours)
  const track = TRACKS.find(item => item.id === plan.trackId) ?? TRACKS[0]
  const rules = getPlanRules(plan) ?? RACE_RULES[6]
  return {
    errors: [],
    warnings: [],
    rows: [],
    driverTotals: new Map(),
    driverLimits: getPlanDriverTimeLimits(
      plan,
      plan.drivers.filter(driver => driver.name.trim()).length),
    pitMinutes: track.minPitSeconds / 60,
    scheduledMinutes: 0,
    raceMinutes: durationHours * 60,
    requiredStops: 0,
    firstStintMax: getPlanFirstStintLimit(plan),
    rules,
    track,
  }
}

export function StrategyPlanner({
  view = 'strategy',
  raceLocation = null,
  raceSetup = null,
  raceSession = null,
  racePitStops = [],
  openPitStop = null,
  averageLapMs = null,
  raceLaps = [],
}) {
  const [loaded] = useState(() =>
    loadSavedPlan(raceLocation?.timeZone ?? TRACKS[0].timeZone, raceSetup))
  const [plan, setPlan] = useState(loaded.plan)
  const [validation, setValidation] = useState(() => emptyValidation(loaded.plan))
  const [validationError, setValidationError] = useState('')
  const [validationPending, setValidationPending] = useState(false)
  const [loadWarning] = useState(loaded.warning)
  const [saveStatus, setSaveStatus] = useState('Saving in this browser…')
  const [generationError, setGenerationError] = useState('')
  const [weatherMessage, setWeatherMessage] = useState('')
  const [weatherReload, setWeatherReload] = useState(0)
  const [weatherState, setWeatherState] = useState({
    status: 'loading', forecast: null, error: '', locationKey: '', timeZone: '',
  })
  const lastAutoPitStopId = useRef(null)
  const pitDebounceRef = useRef(null)
  const [undoSnapshot, setUndoSnapshot] = useState(null)
  const [regenerationSummary, setRegenerationSummary] = useState('')
  const durationHours = Number(plan.durationHours)
  const strategySetup = {
    ...plan,
    blueprintId: raceSetup?.blueprintId ?? plan.blueprintId,
  }
  const manualSetup = strategySetup.blueprintId === 'manual'
  const rules = getPlanRules(strategySetup) ?? RACE_RULES[6]
  const track = TRACKS.find(item => item.id === plan.trackId) ?? TRACKS[0]
  const customWeatherLocation = isValidWeatherLocation(plan.weatherLocation)
    ? plan.weatherLocation
    : null
  const useRaceLocation = raceLocation
    && isValidWeatherLocation(raceLocation)
    && typeof raceLocation.city === 'string'
    && raceLocation.city.length > 0
    && typeof raceLocation.timeZone === 'string'
  const baseForecastLocation = customWeatherLocation
    ? {
        ...customWeatherLocation,
        city: customWeatherLocation.name || 'Pinned location',
        timeZone: track.timeZone,
      }
    : useRaceLocation ? raceLocation : track
  const forecastLocationKey = `${baseForecastLocation.latitude},${baseForecastLocation.longitude}`
  const forecastTimeZone = weatherState.locationKey === forecastLocationKey && weatherState.timeZone
    ? weatherState.timeZone
    : baseForecastLocation.timeZone
  const forecastLocation = { ...baseForecastLocation, timeZone: forecastTimeZone }
  const forecastLocationName = baseForecastLocation.city ?? baseForecastLocation.name ?? track.name
  const forecastReady = weatherState.status === 'loaded' && weatherState.locationKey === forecastLocationKey
  const activeForecast = forecastReady ? weatherState.forecast : null
  const sessionStartedAt = getEffectiveRaceStartTimestamp(raceSession, forecastLocation.timeZone)
  const effectiveRaceSession = raceSession && Number.isFinite(sessionStartedAt)
    ? { ...raceSession, startedAt: new Date(sessionStartedAt).toISOString() }
    : raceSession
  const raceStartTimestamp = parseVenueLocalDateTime(plan.raceStartLocal, forecastLocation.timeZone)
  const raceForecastHours = getRaceForecastHours(activeForecast, raceStartTimestamp, durationHours)
  const raceState = buildRaceState({
    session: effectiveRaceSession,
    setup: raceSetup,
    pitStops: racePitStops,
    laps: raceLaps,
    now: Date.now(),
  })

  useEffect(() => {
    if (!raceSetup) return
    setPlan(current => ({
      ...current,
      durationHours: raceSetup.durationHours ?? current.durationHours,
      trackId: raceSetup.trackId ?? current.trackId,
      blueprintId: raceSetup.blueprintId ?? current.blueprintId,
      autoRegenerate: raceSetup.blueprintId === 'manual' ? false : current.autoRegenerate,
    }))
  }, [raceSetup?.blueprintId, raceSetup?.durationHours, raceSetup?.trackId])

  useEffect(() => {
    if (!Number.isFinite(sessionStartedAt) || !raceSession?.id) return
    const raceStartLocal = formatVenueDateTimeLocal(sessionStartedAt, forecastLocation.timeZone)
    setPlan(current => {
      const progressBelongsToSession = current.raceProgress?.sessionId === raceSession.id
      if (current.raceStartLocal === raceStartLocal && (!current.raceProgress || progressBelongsToSession)) {
        return current
      }
      return {
        ...current,
        raceStartLocal,
        raceProgress: progressBelongsToSession ? current.raceProgress : null,
      }
    })
  }, [forecastLocation.timeZone, raceSession?.id, sessionStartedAt])

  useEffect(() => {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(plan))
      setSaveStatus('Saved in this browser')
    } catch (error) {
      if (error instanceof DOMException) {
        setSaveStatus(`Could not save locally: ${error.message}`)
        return
      }
      throw error
    }
  }, [plan])

  useEffect(() => {
    const controller = new AbortController()
    const timeout = window.setTimeout(() => {
      setValidationPending(true)
      StrategyAPI.validate(plan, { signal: controller.signal })
        .then(result => {
          setValidation({
            ...result,
            driverTotals: new Map(Object.entries(result.driverTotals ?? {})
              .map(([id, minutes]) => [id, Number(minutes)])),
          })
          setValidationError('')
        })
        .catch(error => {
          if (error.name !== 'AbortError') setValidationError(error.message)
        })
        .finally(() => {
          if (!controller.signal.aborted) setValidationPending(false)
        })
    }, 180)

    return () => {
      window.clearTimeout(timeout)
      controller.abort()
    }
  }, [plan])

  useEffect(() => {
    const controller = new AbortController()
    setWeatherState({
      status: 'loading',
      forecast: null,
      error: '',
      locationKey: forecastLocationKey,
      timeZone: baseForecastLocation.timeZone,
    })
    setWeatherMessage('')

    TimingAPI.getWeatherForecast(
      forecastLocation.latitude,
      forecastLocation.longitude,
      { signal: controller.signal }
    )
      .then(data => {
        if (typeof data?.timezone !== 'string' || !data.timezone) {
          throw new Error('The forecast response did not include the selected location timezone.')
        }
        const forecast = normalizeWeatherForecast(data)
        setWeatherState({
          status: 'loaded',
          forecast,
          error: '',
          locationKey: forecastLocationKey,
          timeZone: forecast.timeZone,
        })
      })
      .catch(error => {
        if (error.name === 'AbortError') return
        setWeatherState({
          status: 'error',
          forecast: null,
          error: error.message,
          locationKey: forecastLocationKey,
          timeZone: baseForecastLocation.timeZone,
        })
      })

    return () => controller.abort()
  }, [forecastLocationKey, forecastLocation.latitude, forecastLocation.longitude, weatherReload])

  const firstStintLimit = getPlanFirstStintLimit(strategySetup)
  const driverLimits = getPlanDriverTimeLimits(
    strategySetup,
    plan.drivers.filter(driver => driver.name.trim()).length)
  const generatedSettings = settingsFor(strategySetup)
  const planNeedsRefresh = plan.stints.length > 0
    && !sameSettings(plan.generatedSettings, generatedSettings)
  const planOutdated = isPlanOutdated(plan, raceState)

  function updatePlan(key, value) {
    setPlan(current => ({ ...current, [key]: value }))
  }

  function updateDriver(id, key, value) {
    setPlan(current => ({
      ...current,
      drivers: current.drivers.map(driver => driver.id === id ? { ...driver, [key]: value } : driver),
    }))
  }

  function removeDriver(id) {
    setPlan(current => {
      const drivers = current.drivers.filter(driver => driver.id !== id)
      const fallbackId = drivers[0]?.id ?? ''
      return {
        ...current,
        drivers,
        stints: current.stints.map(stint => stint.driverId === id ? { ...stint, driverId: fallbackId } : stint),
        raceProgress: current.raceProgress?.currentDriverId === id
          ? { ...current.raceProgress, currentDriverId: fallbackId || null }
          : current.raceProgress,
      }
    })
  }

  async function createStrategy() {
    try {
      const raceProgress = buildRaceProgress({
        session: effectiveRaceSession,
        pitStops: racePitStops,
        openPitStop,
        durationHours,
        minPitMinutes: track.minPitSeconds / 60,
        plan,
      })
      const generationPlan = {
        ...plan,
        averageLapMs,
        raceProgress: raceProgress ?? plan.raceProgress,
      }
      const weatherResult = await StrategyAPI.generate(
        generationPlan,
        activeForecast,
        forecastLocation)
      setPlan(current => ({
        ...current,
        stints: weatherResult.stints,
        raceProgress: raceProgress
          ? {
              ...raceProgress,
              currentDriverId: openPitStop ? null : weatherResult.stints[0]?.driverId ?? null,
            }
          : current.raceProgress,
        generatedSettings: settingsFor(current),
        regenerationBasis: raceProgress
          ? {
              stopsDone: raceProgress.pitStopsCompleted,
              elapsedMinutes: raceProgress.elapsedMinutes,
              avgLapSeconds: averageLapMs ? averageLapMs / 1000 : null,
              generatedAt: new Date().toISOString(),
              trigger: openPitStop ? 'pit-in' : 'manual',
            }
          : current.regenerationBasis,
      }))
      setGenerationError('')
      setWeatherMessage(getWeatherAdjustmentMessage(weatherResult, forecastReady, raceStartTimestamp, raceForecastHours))
      return true
    } catch (error) {
      setGenerationError(error.message)
      return false
    }
  }

  useEffect(() => {
    if (raceSetup?.blueprintId === 'manual') return
    if (!plan.generatedSettings) return
    const recordedStopIds = new Set(racePitStops.map(stop => stop.id).filter(id => id != null))
    if (openPitStop?.id != null) recordedStopIds.add(openPitStop.id)
    const sameSessionProgress = plan.raceProgress?.sessionId === raceSession?.id
    const priorStopCount = sameSessionProgress ? plan.raceProgress.pitStopsCompleted : 0
    const newestStop = racePitStops.reduce((latest, stop) => {
      const entryTime = stop.entryTime == null ? NaN : new Date(stop.entryTime).getTime()
      return Number.isFinite(entryTime) && (!latest || entryTime > latest.entryTime)
        ? { id: stop.id, entryTime }
        : latest
    }, null)
    const pitStopId = openPitStop?.id ?? newestStop?.id
    if (pitStopId == null || (!openPitStop && recordedStopIds.size <= priorStopCount)) return
    if (!shouldRegeneratePit(lastAutoPitStopId.current, pitStopId)) return
    if (!plan.autoRegenerate) return
    if (pitDebounceRef.current) window.clearTimeout(pitDebounceRef.current)
    pitDebounceRef.current = window.setTimeout(() => {
      setUndoSnapshot(plan)
      createStrategy().then(succeeded => {
        if (!succeeded) return
        lastAutoPitStopId.current = pitStopId
        setRegenerationSummary(`Plan regenerated after pit stop ${pitStopId}; completed stints are unchanged.`)
      })
    }, 2000)
    return () => {
      if (pitDebounceRef.current) window.clearTimeout(pitDebounceRef.current)
    }
  }, [openPitStop?.id, plan.generatedSettings, plan.autoRegenerate, racePitStops, raceSession?.id, raceSetup?.blueprintId])

  async function adjustCurrentPlanForRain() {
    if (validation.errors.length > 0) {
      setWeatherMessage('Fix the plan rule violations before applying weather adjustments.')
      return
    }
    if (!forecastReady || raceStartTimestamp === null || !raceForecastHours.some(item => item.weather)) {
      setWeatherMessage('No forecast covers this race time; the current strategy was left unchanged.')
      return
    }

    try {
      const result = await StrategyAPI.adjustForWeather(plan, activeForecast, forecastLocation)
      setPlan(current => ({ ...current, stints: result.stints }))
      setWeatherMessage(getWeatherAdjustmentMessage(result, forecastReady, raceStartTimestamp, raceForecastHours))
    } catch (error) {
      setWeatherMessage(`Could not adjust the plan for weather: ${error.message}`)
    }
  }

  function refreshWeather() {
    setWeatherState({
      status: 'loading',
      forecast: null,
      error: '',
      locationKey: forecastLocationKey,
      timeZone: forecastLocation.timeZone,
    })
    setWeatherReload(value => value + 1)
  }

  function addStint() {
    const nextDriver = plan.drivers.find(driver => driver.id !== plan.stints.at(-1)?.driverId) ?? plan.drivers[0]
    setPlan(current => ({
      ...current,
      stints: [
        ...current.stints,
        {
          id: createId('manual'),
          driverId: nextDriver?.id ?? '',
          durationMinutes: Math.max(rules.officialMinStint, Number(plan.shortestStintMinutes) || 1),
        },
      ],
    }))
  }

  function updateStint(id, key, value) {
    setPlan(current => ({
      ...current,
      stints: current.stints.map(stint => stint.id === id ? { ...stint, [key]: value } : stint),
    }))
  }

  function removeStint(id) {
    setPlan(current => ({
      ...current,
      stints: current.stints.filter(stint => stint.id !== id),
      generatedSettings: null,
    }))
  }

  function resetStints() {
    setPlan(current => ({ ...current, stints: [], generatedSettings: null }))
    setGenerationError('')
  }

  const totalTrackMinutes = validation.rows.reduce((sum, row) => sum + row.durationMinutes, 0)
  const futureStopCount = Math.max(0, plan.stints.length - 1)
  const completedStopCount = plan.raceProgress?.pitStopsCompleted ?? 0
  const totalStopCount = futureStopCount + completedStopCount

  return (
    <main className={styles.page}>
      <header className={styles.heading}>
        <div>
          <div className={styles.eyebrow}>TEAM PIT WALL / {view === 'weather' ? 'WEATHER' : 'STRATEGY'}</div>
          <h1>{view === 'weather' ? 'Race weather' : 'Pit stop strategy'}</h1>
          <p>{view === 'weather'
            ? 'Review the forecast for your race window and adjust the forecast location.'
            : 'Build a driver rotation and pit schedule that satisfies the race rules.'}</p>
        </div>
        <div className={styles.saveState} aria-live="polite">
          <span className={styles.saveDot} />
          {saveStatus}
        </div>
      </header>

      {view === 'strategy' && loadWarning && <div className={styles.notice} role="status">{loadWarning}</div>}

      {view === 'strategy' && (
      <section className={styles.controlsCard} aria-labelledby="race-setup-heading">
        <div className={styles.cardHeading}>
          <div>
            <div className={styles.sectionKicker}>01 / RACE SETUP</div>
            <h2 id="race-setup-heading">{manualSetup ? 'Manual race setup' : 'Championship limits'}</h2>
          </div>
          {!manualSetup && <a
            className={styles.ruleVersion}
            href="https://docs.google.com/document/d/1kciMy0KYNTXv14EnyTMGL0Z7BLsp-JZc8kDVlkvAK78/edit?tab=t.0#heading=h.8j41yiue3vox"
            target="_blank"
            rel="noreferrer"
          >
            2025 regulation · Version 3 ↗
          </a>}
        </div>

        <div className={styles.setupGrid}>
          <label className={styles.field}>
            <span>Race duration</span>
            <select
              value={durationHours}
              onChange={event => updatePlan('durationHours', Number(event.target.value))}
            >
              {(manualSetup ? Array.from({ length: 48 }, (_, index) => index + 1) : Object.keys(RACE_RULES)).map(hours => (
                <option key={hours} value={hours}>{hours} hours</option>
              ))}
            </select>
          </label>
          <label className={styles.field}>
            <span>Race start <small>{forecastLocationName} local time</small></span>
            <input
              type="datetime-local"
              value={plan.raceStartLocal ?? ''}
              onChange={event => updatePlan('raceStartLocal', event.target.value)}
            />
          </label>
          {!manualSetup && <label className={styles.field}>
            <span>Category</span>
            <select value={plan.category} onChange={event => updatePlan('category', event.target.value)}>
              <option value="PRO">PRO</option>
              <option value="GOLD">GOLD</option>
              <option value="SILVER">SILVER</option>
            </select>
          </label>}
          <label className={styles.field}>
            <span>Circuit</span>
            <select value={plan.trackId} onChange={event => updatePlan('trackId', event.target.value)}>
              {TRACKS.map(item => (
                <option key={item.id} value={item.id}>{item.name}</option>
              ))}
            </select>
          </label>
          <label className={styles.field}>
            <span>Shortest stint to plan <small>advanced / minutes</small></span>
            <input
              type="number"
              min={Math.max(1, rules.officialMinStint)}
              max={rules.maxStint}
              step="1"
              value={plan.shortestStintMinutes}
              onChange={event => updatePlan('shortestStintMinutes', event.target.value)}
            />
          </label>
          {!manualSetup && <label className={styles.field}>
            <span>Expected direction-change restart <small>elapsed race time</small></span>
            <input
              type="time"
              step="60"
              value={formatClock(Number(plan.directionRestartMinutes)).slice(0, 5)}
              onChange={event => {
                const [hours, minutes] = event.target.value.split(':').map(Number)
                if (Number.isFinite(hours) && Number.isFinite(minutes)) {
                  updatePlan('directionRestartMinutes', hours * 60 + minutes)
                }
              }}
            />
          </label>}
        </div>

        <div className={styles.ruleTiles}>
          {manualSetup ? (
            <>
              <RuleTile label="Championship limits" value="Not configured" />
              <RuleTile label="Mandatory stops" value="Not specified" />
            </>
          ) : (
            <>
              <RuleTile label="Max stint" value={`${rules.maxStint} min`} />
              <RuleTile label="First stint cap" value={`${firstStintLimit} min`} />
              <RuleTile
                label="Stops remaining"
                value={Math.max(0, rules.requiredChanges[plan.category] - completedStopCount)}
              />
            </>
          )}
          <RuleTile label="Minimum pit time" value={formatClock(track.minPitSeconds / 60)} />
          {!manualSetup && <RuleTile label="Official stint minimum" value={rules.officialMinStint ? `${rules.officialMinStint} min` : 'None'} />}
        </div>
        <p className={styles.ruleNote}>
          {manualSetup
            ? 'No championship rules are loaded for this timing page. Add and edit your own stint schedule; only the circuit minimum pit time is known.'
            : `Pit entry is closed during the first and final ${rules.pitClosureMinutes} minutes, and around the direction change. Confirm the actual restart time with race control; it can move during the event.`}
        </p>
      </section>
      )}

      {view === 'weather' && (
      <section className={styles.weatherCard} aria-labelledby="weather-heading">
        <div className={styles.cardHeading}>
          <div>
            <div className={styles.sectionKicker}>WEATHER / {forecastLocationName.toUpperCase()}</div>
            <h2 id="weather-heading">Race forecast</h2>
          </div>
          <div className={styles.actions}>
            <button
              className={styles.secondaryButton}
              type="button"
              onClick={refreshWeather}
              disabled={weatherState.status === 'loading' && weatherState.locationKey === forecastLocationKey}
            >
              Refresh forecast
            </button>
            <button
              className={styles.secondaryButton}
              type="button"
              onClick={adjustCurrentPlanForRain}
              disabled={!forecastReady || plan.stints.length === 0}
            >
              Adjust current plan for rain
            </button>
          </div>
        </div>

        <Suspense fallback={<div className={styles.weatherStatus}>Loading map…</div>}>
          <WeatherLocationPicker
            location={baseForecastLocation}
            onLocationChange={location => updatePlan('weatherLocation', {
              ...location,
              name: 'Pinned location',
            })}
            onReset={() => updatePlan('weatherLocation', null)}
          />
        </Suspense>

        <div className={styles.weatherStatus} role="status" aria-live="polite">
          {!forecastReady && (weatherState.locationKey !== forecastLocationKey || weatherState.status === 'loading') && 'Loading hourly forecast…'}
          {!forecastReady && weatherState.locationKey === forecastLocationKey && weatherState.status === 'error' && `Forecast unavailable: ${weatherState.error}`}
          {forecastReady && raceStartTimestamp === null && 'Enter a valid venue-local race start to align the forecast.'}
          {forecastReady && raceStartTimestamp !== null && (
            raceForecastHours.some(item => item.weather)
              ? `Forecast coverage: ${raceForecastHours.filter(item => item.weather).length}/${raceForecastHours.length} race hours. Rain risk in ${raceForecastHours.filter(item => item.weather?.rainScore >= 0.35).length} covered hours.`
              : 'No forecast data covers this race time. Open-Meteo forecasts are available up to 16 days ahead.'
          )}
        </div>

        {forecastReady && raceStartTimestamp !== null && (
          raceForecastHours.some(item => item.weather) && (
            <div className={styles.weatherTimeline}>
              {raceForecastHours.map(({ timestamp, weather }) => (
                <div className={`${styles.weatherHour} ${weather?.rainScore >= 0.35 ? styles.wetHour : ''}`} key={timestamp}>
                  <span>{formatVenueTime(timestamp, forecastLocation.timeZone, { weekday: 'short', day: 'numeric', month: 'short' })}</span>
                  <div className={styles.weatherCondition}>
                    {weather && <WeatherIcon weatherCode={weather.weatherCode} />}
                    <strong>{weather ? getWeatherConditionLabel(weather.weatherCode) : 'No data'}</strong>
                  </div>
                  <small>
                    {weather ? (weather.rainScore >= 0.35 ? 'Rain risk' : 'Mostly dry') : ''}
                    {weather?.probability !== null && weather?.probability !== undefined
                      ? `${weather ? ' · ' : ''}${weather.probability}% chance`
                      : 'Chance unavailable'}
                    {weather?.precipitation !== null && weather?.precipitation !== undefined
                      ? ` · ${weather.precipitation.toFixed(1)} mm`
                      : ''}
                  </small>
                </div>
              ))}
            </div>
          )
        )}

        {weatherMessage && <div className={styles.weatherMessage} role="status">{weatherMessage}</div>}
        <p className={styles.weatherNote}>
          Forecast-guided suggestions favor pit entries during wetter hours when the schedule remains legal; all stints stay editable.
          Forecasts can change and are advisory. Source: <a href="https://open-meteo.com/" target="_blank" rel="noreferrer">Open-Meteo</a>.
        </p>
      </section>
      )}

      {view === 'strategy' && (
      <>
      <div className={styles.rosterGrid}>
        <section className={styles.rosterCard} aria-labelledby="drivers-heading">
          <div className={styles.cardHeading}>
            <div>
              <div className={styles.sectionKicker}>02 / LINEUP</div>
              <h2 id="drivers-heading">Drivers <span>{manualSetup ? plan.drivers.length : `${plan.drivers.length}/${rules.maxDrivers} max`}</span></h2>
            </div>
            <button
              className={styles.smallButton}
              type="button"
              onClick={() => updatePlan('drivers', [...plan.drivers, { id: createId('driver'), name: '' }])}
              disabled={!manualSetup && plan.drivers.length >= rules.maxDrivers}
            >
              + Add driver
            </button>
          </div>
          {plan.drivers.length === 0 ? (
            <div className={styles.emptyRoster}>Add your team drivers to build a balanced rotation.</div>
          ) : (
            <div className={styles.rosterList}>
              {plan.drivers.map((driver, index) => {
                const assignedMinutes = validation.driverTotals.get(driver.id) ?? 0
                return (
                  <div className={styles.rosterRow} key={driver.id}>
                    <span className={styles.rosterIndex}>{String(index + 1).padStart(2, '0')}</span>
                    <input
                      aria-label={`Driver ${index + 1} name`}
                      value={driver.name}
                      placeholder={`Driver ${index + 1}`}
                      onChange={event => updateDriver(driver.id, 'name', event.target.value)}
                    />
                    <span className={styles.driverTotal}>{assignedMinutes.toFixed(0)}m</span>
                    <button className={styles.removeButton} type="button" aria-label={`Remove driver ${index + 1}`} onClick={() => removeDriver(driver.id)}>×</button>
                  </div>
                )
              })}
            </div>
          )}
          <p className={styles.helperText}>
            {manualSetup
              ? 'No championship driver rotation or total-time limits are loaded for this manual setup.'
              : <>
                  {driverLimits.minimum > 0 && `Minimum ${driverLimits.minimum} min each. `}
                  {driverLimits.maximum > 0 && `Maximum ${driverLimits.maximum} min each. `}
                  PRO/GOLD allow two consecutive stints; SILVER changes driver every stop.
                </>}
          </p>
        </section>

      </div>

      <section className={styles.strategyCard} aria-labelledby="strategy-heading">
        <div className={styles.cardHeading}>
          <div>
            <div className={styles.sectionKicker}>04 / RACE PLAN</div>
            <h2 id="strategy-heading">Stint schedule <span>{plan.stints.length} stints · {totalStopCount} stops ({completedStopCount} completed)</span></h2>
          </div>
          <div className={styles.actions}>
            <label className={styles.field}>
              <input
                type="checkbox"
                checked={!manualSetup && plan.autoRegenerate !== false}
                onChange={event => updatePlan('autoRegenerate', event.target.checked)}
                disabled={manualSetup}
              />
              <span>Regenerate automatically at every pit in</span>
            </label>
            <button className={styles.secondaryButton} type="button" onClick={resetStints} disabled={plan.stints.length === 0}>
              Clear plan
            </button>
            <button
              className={styles.secondaryButton}
              type="button"
              onClick={addStint}
            >
              + Add stint
            </button>
            <button className={styles.generateButton} type="button" onClick={createStrategy} disabled={manualSetup}>
              Generate strategy
            </button>
          </div>
        </div>

        <div className={styles.strategyHint}>
          {manualSetup
            ? 'Automatic scheduling is disabled because no verified championship rules are available. Add and edit stints manually; weather suggestions can still adjust your schedule.'
            : <>
                <strong>Greedy strategy:</strong> maximize early legal stints, then schedule the remaining mandatory stops before the finish.
                Every stop still has to meet the circuit minimum and closed-pit rules.
              </>}
          {plan.raceProgress && (
            <span> Generated from {formatClock(plan.raceProgress.elapsedMinutes)} elapsed with {plan.raceProgress.pitStopsCompleted} stops counted.</span>
          )}
        </div>

        {generationError && <div className={styles.validationError} role="alert">{generationError}</div>}
        {validationError && <div className={styles.validationError} role="alert">Strategy validation unavailable: {validationError}</div>}
        {validationPending && <div className={styles.weatherStatus} role="status">Checking strategy rules…</div>}
        {planNeedsRefresh && (
          <div className={styles.notice} role="status">
            Race setup changed since this plan was generated. Generate again, or keep editing the current stints.
          </div>
        )}
        {(planOutdated || !plan.autoRegenerate && plan.regenerationBasis) && (
          <div className={styles.notice} role="status">
            Plan is outdated from the latest pit history.
            <button className={styles.secondaryButton} type="button" onClick={createStrategy}>
              Regenerate
            </button>
          </div>
        )}
        {regenerationSummary && (
          <div className={styles.notice} role="status">
            {regenerationSummary}
            {undoSnapshot && (
              <button
                className={styles.secondaryButton}
                type="button"
                onClick={() => {
                  setPlan(undoSnapshot)
                  setUndoSnapshot(null)
                  setRegenerationSummary('Previous strategy restored.')
                }}
              >
                Undo
              </button>
            )}
          </div>
        )}

        <div className={styles.summaryGrid}>
          <Summary label="Planned elapsed" value={formatClock(validation.scheduledMinutes)} />
          <Summary label="Race target" value={formatClock(validation.raceMinutes)} />
          <Summary label="Time on track" value={formatClock(totalTrackMinutes)} />
          <Summary label="Upcoming pit time" value={formatClock(futureStopCount * validation.pitMinutes)} />
        </div>

        {plan.stints.length > 0 && (validation.errors.length > 0 || validation.warnings.length > 0) && (
          <div className={styles.validationList}>
            {validation.errors.map(error => <div className={styles.validationError} key={error}>{error}</div>)}
            {validation.warnings.map(warning => <div className={styles.validationWarning} key={warning}>{warning}</div>)}
          </div>
        )}

        {plan.stints.length === 0 ? (
          <div className={styles.emptyPlan}>
            <span className={styles.emptyMark}>↗</span>
            <strong>Build your race plan</strong>
            <span>Add the driver roster, then generate a rules-aware starting schedule.</span>
          </div>
        ) : (
          <div className={styles.tableScroll}>
            <table className={styles.stintTable}>
              <thead>
                <tr>
                  <th>Stint</th>
                  <th>Driver</th>
                  <th>Start</th>
                  <th>End</th>
                  <th>Drive</th>
                  <th>Predicted laps</th>
                  <th>Pit / weather</th>
                  <th>Track total</th>
                  <th aria-label="Actions" />
                </tr>
              </thead>
              <tbody>
                {validation.rows.map((row, index) => (
                  <tr key={row.id}>
                    <td className={styles.stintNumber}>{String(index + 1).padStart(2, '0')}</td>
                    <td>
                      <select
                        aria-label={`Driver for stint ${index + 1}`}
                        value={row.driverId}
                        onChange={event => updateStint(row.id, 'driverId', event.target.value)}
                      >
                        <option value="">Select driver</option>
                        {plan.drivers.map(driver => <option key={driver.id} value={driver.id}>{driver.name || 'Unnamed driver'}</option>)}
                      </select>
                    </td>
                    <td className={styles.timeCell}>{formatClock(row.startMinutes)}</td>
                    <td className={styles.timeCell}>{formatClock(row.endMinutes)}</td>
                    <td>
                      <label className={styles.durationInput}>
                        <input
                          aria-label={`Duration of stint ${index + 1} in minutes`}
                          type="number"
                          min="0.1"
                          step="0.1"
                          value={plan.stints[index].durationMinutes}
                          onChange={event => updateStint(row.id, 'durationMinutes', event.target.value)}
                        />
                        <span>min</span>
                      </label>
                    </td>
                    <td className={styles.timeCell}>
                      {estimateStintLaps(row.durationMinutes, averageLapMs) ?? '—'}
                    </td>
                    <td className={styles.pitCell}>
                      {index < plan.stints.length - 1 ? (
                        <>
                          <div>{formatClock(validation.pitMinutes)}</div>
                          {raceStartTimestamp !== null && (
                            <small>{pitWeatherLabel(
                              weatherState,
                              raceStartTimestamp + row.pitEntryMinutes * 60_000,
                              forecastLocationKey,
                              forecastLocation.timeZone
                            )}</small>
                          )}
                        </>
                      ) : 'FINISH'}
                    </td>
                    <td className={styles.timeCell}>{formatClock(row.trackMinutes)}</td>
                    <td>
                      <button className={styles.removeButton} type="button" aria-label={`Remove stint ${index + 1}`} onClick={() => removeStint(row.id)}>×</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <footer className={styles.footerNote}>
          Editable strategy only — race control bulletins and the live situation take priority. Plans regenerate on pit-in and are saved locally in this browser, not shared across devices.
        </footer>
      </section>
      </>
      )}
    </main>
  )
}

function RuleTile({ label, value }) {
  return (
    <div className={styles.ruleTile}>
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  )
}

function Summary({ label, value }) {
  return (
    <div className={styles.summary}>
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  )
}

function pitWeatherLabel(weatherState, timestamp, locationKey, timeZone) {
  const time = formatVenueTime(timestamp, timeZone, { day: 'numeric', month: 'short' })
  if (weatherState.locationKey !== locationKey) return `${time} · forecast loading`
  if (weatherState.status === 'loading') return `${time} · forecast loading`
  if (weatherState.status === 'error') return `${time} · forecast unavailable`

  const weather = getWeatherAt(weatherState.forecast, timestamp)
  if (!weather) return `${time} · no forecast data`
  return weather.rainScore >= 0.35
    ? `${time} · rain risk · ${weather.probability ?? '—'}%`
    : `${time} · mostly dry · ${weather.probability ?? '—'}%`
}

function getWeatherAdjustmentMessage(result, forecastReady, raceStartTimestamp, raceForecastHours) {
  if (result.adjustments.length > 0) {
    return `Shifted ${result.adjustments.length} pit ${result.adjustments.length === 1 ? 'window' : 'windows'} toward wetter forecast hours.`
  }
  if (!forecastReady || raceStartTimestamp === null || !raceForecastHours.some(item => item.weather)) {
    return 'Forecast unavailable for this race window; the legal non-weather strategy was kept unchanged.'
  }
  return 'No legal pit-window shift to a wetter forecast hour was available.'
}
