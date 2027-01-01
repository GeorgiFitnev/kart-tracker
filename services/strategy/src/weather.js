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
  return Object.fromEntries(parts
    .filter(part => part.type !== 'literal')
    .map(part => [part.type, Number(part.value)]))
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

export function getWeatherAt(forecast, timestamp) {
  const hourMs = 60 * 60 * 1000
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
  return nearest && nearest.rainScore !== null && nearestDistance <= hourMs / 2
    ? nearest
    : null
}
