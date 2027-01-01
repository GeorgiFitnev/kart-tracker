export function getLapReferenceMs(mode, averageLapMs, bestLapMs, customLapSeconds) {
  if (mode === 'average') return isPositive(averageLapMs) ? Number(averageLapMs) : null
  if (mode === 'best') return isPositive(bestLapMs) ? Number(bestLapMs) : null
  if (mode === 'custom') {
    const seconds = Number(customLapSeconds)
    return Number.isFinite(seconds) && seconds > 0 ? seconds * 1000 : null
  }
  return null
}

export function findLapByKartAndNumber(laps, kartNumber, lapNumber) {
  if (kartNumber == null || lapNumber == null) return null
  return [...(laps ?? [])].reverse().find(lap =>
    String(lap.kartNumber) === String(kartNumber)
    && Number(lap.lapNumber) === Number(lapNumber)) ?? null
}

export function getLapDeltaMs(lap, referenceLapMs) {
  if (lap?.pitLap || !isPositive(lap?.lapTimeMs) || !isPositive(referenceLapMs)) return null
  return Number(lap.lapTimeMs) - Number(referenceLapMs)
}

function isPositive(value) {
  return Number.isFinite(Number(value)) && Number(value) > 0
}
