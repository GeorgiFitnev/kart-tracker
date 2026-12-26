export function selectChartLaps(laps, limit) {
  if (!Array.isArray(laps) || laps.length === 0) return []
  if (limit === 'all') return laps
  const count = Number(limit)
  return Number.isFinite(count) ? laps.slice(-count) : laps
}

export function buildLapChartData(laps) {
  return (laps || []).map(lap => ({
    lap: lap.lapNumber,
    time: lap.pitLap ? null : lap.lapTimeMs,
    pit: lap.pitLap ? lap.lapTimeMs : null,
  }))
}
