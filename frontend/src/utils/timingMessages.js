import { formatVenueDateTimeLocal, parseVenueLocalDateTime } from './weather.js'

function localDateForTimestamp(timestamp, timeZone, dayOffset) {
  const localDate = formatVenueDateTimeLocal(timestamp, timeZone).slice(0, 10)
  const date = new Date(`${localDate}T12:00:00.000Z`)
  date.setUTCDate(date.getUTCDate() + dayOffset)
  return date.toISOString().slice(0, 10)
}

function nearestProviderTimestamp(providerTime, referenceTimestamp, timeZone) {
  const timeMatch = /^(\d{1,2}):(\d{2})(?::\d{2})?$/.exec(providerTime ?? '')
  if (!timeMatch || !Number.isFinite(referenceTimestamp)) return null
  const time = `${timeMatch[1].padStart(2, '0')}:${timeMatch[2]}`
  const candidates = [-1, 0, 1]
    .map(dayOffset => parseVenueLocalDateTime(
      `${localDateForTimestamp(referenceTimestamp, timeZone, dayOffset)}T${time}`,
      timeZone
    ))
    .filter(Number.isFinite)
  if (candidates.length === 0) return null
  return candidates.reduce((nearest, candidate) =>
    Math.abs(candidate - referenceTimestamp) < Math.abs(nearest - referenceTimestamp)
      ? candidate
      : nearest
  )
}

export function getEffectiveRaceStartTimestamp(session, timeZone) {
  const trackerStart = session?.startedAt ? new Date(session.startedAt).getTime() : null
  if (!Number.isFinite(trackerStart) || !session?.officialStartTime) return trackerStart
  return nearestProviderTimestamp(session.officialStartTime, trackerStart, timeZone) ?? trackerStart
}

export function isTimingMessageHistorical(message, session, timeZone) {
  const trackerStart = session?.startedAt ? new Date(session.startedAt).getTime() : null
  if (!Number.isFinite(trackerStart)) return false
  const messageTime = nearestProviderTimestamp(message?.providerTime, trackerStart, timeZone)
  return messageTime != null && messageTime < trackerStart
}

export function getLapPenaltyCount(messages) {
  return (messages ?? []).reduce((total, message) => {
    return total + (message?.type === 'PENALTY' ? Math.max(0, Number(message.lapPenaltyCount) || 0) : 0)
  }, 0)
}

export function getPendingTimePenaltySeconds(messages) {
  return (messages ?? []).reduce((total, message) => {
    return total + (message?.type === 'PENALTY' && !message.timePenaltyServed
      ? Math.max(0, Number(message.timePenaltySeconds) || 0)
      : 0)
  }, 0)
}
