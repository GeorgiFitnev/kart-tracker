export const OPEN_METEO_URL = 'https://api.open-meteo.com/v1/forecast'

const RAIN_WEATHER_CODES = new Set([51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99])
const HOUR_MS = 60 * 60 * 1000

function parseLocalDateTime(value) {
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})$/.exec(value ?? '')
  if (!match) return null

  const [, year, month, day, hour, minute] = match.map(Number)
  const date = new Date(Date.UTC(year, month - 1, day, hour, minute))
  if (
    date.getUTCFullYear() !== year
    || date.getUTCMonth() !== month - 1
    || date.getUTCDate() !== day
    || date.getUTCHours() !== hour
    || date.getUTCMinutes() !== minute
  ) return null

  return date
}

function getZonedParts(date, timeZone) {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(date)
  return Object.fromEntries(parts.filter(part => part.type !== 'literal').map(part => [part.type, Number(part.value)]))
}

export function parseVenueLocalDateTime(value, timeZone) {
  const localDate = parseLocalDateTime(value)
  if (!localDate) return null

  const expected = localDate.getTime()
  let timestamp = expected
  for (let attempt = 0; attempt < 4; attempt += 1) {
    const parts = getZonedParts(new Date(timestamp), timeZone)
    const represented = Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute)
    const difference = expected - represented
    if (difference === 0) break
    timestamp += difference
  }

  const resolved = getZonedParts(new Date(timestamp), timeZone)
  const resolvedLocal = Date.UTC(
    resolved.year,
    resolved.month - 1,
    resolved.day,
    resolved.hour,
    resolved.minute
  )
  return resolvedLocal === expected ? timestamp : null
}

export function formatVenueDateTimeLocal(timestamp, timeZone) {
  const parts = getZonedParts(new Date(timestamp), timeZone)
  return `${String(parts.year).padStart(4, '0')}-${String(parts.month).padStart(2, '0')}-${String(parts.day).padStart(2, '0')}T${String(parts.hour).padStart(2, '0')}:${String(parts.minute).padStart(2, '0')}`
}

export function formatVenueTime(timestamp, timeZone, options = {}) {
  return new Intl.DateTimeFormat(undefined, {
    timeZone,
    hour: '2-digit',
    minute: '2-digit',
    ...options,
  }).format(new Date(timestamp))
}

export function getDefaultRaceStart(timeZone) {
  const nextHour = Math.ceil(Date.now() / HOUR_MS) * HOUR_MS
  return formatVenueDateTimeLocal(nextHour, timeZone)
}

function numberAt(values, index) {
  const value = values?.[index]
  return value !== null && value !== undefined && Number.isFinite(Number(value))
    ? Number(value)
    : null
}

export function getWeatherCondition(weatherCode) {
  if (weatherCode === null || weatherCode === undefined) return 'unknown'
  if (weatherCode === 0) return 'sunny'
  if (weatherCode === 1 || weatherCode === 2) return 'partly-cloudy'
  if (weatherCode === 3) return 'cloudy'
  if (weatherCode === 45 || weatherCode === 48) return 'fog'
  if ([51, 53, 55, 56, 57].includes(weatherCode)) return 'drizzle'
  if ([61, 63, 65, 66, 67, 80, 81, 82].includes(weatherCode)) return 'rain'
  if ([71, 73, 75, 77, 85, 86].includes(weatherCode)) return 'snow'
  if ([95, 96, 99].includes(weatherCode)) return 'thunderstorm'
  return 'unknown'
}

export function getWeatherConditionLabel(weatherCode) {
  const labels = {
    sunny: 'Clear',
    'partly-cloudy': 'Partly cloudy',
    cloudy: 'Cloudy',
    fog: 'Fog',
    drizzle: 'Drizzle',
    rain: 'Rain',
    snow: 'Snow',
    thunderstorm: 'Thunderstorm',
    unknown: 'Weather unavailable',
  }
  return labels[getWeatherCondition(weatherCode)]
}

function scoreRain({ probability, precipitation, weatherCode }) {
  if (probability === null && precipitation === null && weatherCode === null) return null
  const probabilityScore = probability === null ? 0 : Math.max(0, Math.min(1, probability / 100))
  const precipitationScore = precipitation === null ? 0 : Math.max(0, Math.min(1, precipitation / 0.8))
  const weatherCodeScore = weatherCode !== null && RAIN_WEATHER_CODES.has(weatherCode) ? 0.7 : 0
  return Math.max(probabilityScore, precipitationScore, weatherCodeScore)
}

export function normalizeWeatherForecast(data) {
  const hourly = data?.hourly
  if (!Array.isArray(hourly?.time) || hourly.time.length === 0) {
    throw new Error('The forecast response did not contain hourly data.')
  }

  const hasWeatherValues = [
    hourly.precipitation_probability,
    hourly.precipitation,
    hourly.rain,
    hourly.weather_code,
  ].some(Array.isArray)
  if (!hasWeatherValues) {
    throw new Error('The forecast response did not contain precipitation or weather-code data.')
  }

  const timeZone = typeof data.timezone === 'string' && data.timezone
    ? data.timezone
    : 'UTC'
  const hours = hourly.time.map((time, index) => {
    const timestamp = typeof time === 'number'
      ? time * 1000
      : typeof time === 'string'
        ? time.endsWith('Z')
          ? Date.parse(time)
          : parseVenueLocalDateTime(time.slice(0, 16), timeZone)
        : NaN
    if (!Number.isFinite(timestamp)) {
      throw new Error('The forecast response contained an invalid hourly timestamp.')
    }

    const probability = numberAt(hourly.precipitation_probability, index)
    const precipitation = numberAt(hourly.rain, index)
      ?? numberAt(hourly.precipitation, index)
    const weatherCode = numberAt(hourly.weather_code, index)
    return {
      timestamp,
      probability,
      precipitation,
      weatherCode,
      rainScore: scoreRain({ probability, precipitation, weatherCode }),
    }
  })

  return { hours, timeZone }
}

export function getWeatherAt(forecast, timestamp) {
  if (!Array.isArray(forecast?.hours) || !Number.isFinite(timestamp)) return null

  let nearest = null
  let nearestDistance = Number.POSITIVE_INFINITY
  for (const hour of forecast.hours) {
    const distance = Math.abs(hour.timestamp - timestamp)
    if (distance < nearestDistance) {
      nearest = hour
      nearestDistance = distance
    }
  }

  return nearest && nearest.rainScore !== null && nearestDistance <= HOUR_MS / 2 ? nearest : null
}

export function getRaceForecastHours(forecast, startTimestamp, durationHours) {
  if (!Number.isFinite(startTimestamp)) return []

  return Array.from({ length: Math.ceil(durationHours) }, (_, index) => {
    const timestamp = startTimestamp + index * HOUR_MS
    return {
      timestamp,
      weather: getWeatherAt(forecast, timestamp),
    }
  })
}
